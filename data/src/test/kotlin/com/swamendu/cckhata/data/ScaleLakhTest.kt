package com.swamendu.cckhata.data

import java.io.File
import java.sql.PreparedStatement
import java.util.Calendar
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Lakhs of bills, and what the app does when the shop has been trading for twenty-seven years.
 *
 * The smaller scale test walks the real bill path one sale at a time, which is how a shop actually
 * writes - and which cannot produce millions of bills in any reasonable time. This one bulk-loads
 * the same shape of rows straight into the database, so the **reading** side - reports, GSTR-1, the
 * margin, the workbook, the backup, the restore, the repair tools - is measured at a size no
 * hand-written test can reach.
 *
 * Size comes from `SCALE_BILLS`, so the same test can be run at five lakh and at fifty.
 * Every step is timed and every step is guarded: a step that fails is recorded and the run carries
 * on, because a report that stops at the first wall tells you about one wall.
 */
class ScaleLakhTest {

    private val root: File = File.createTempFile("cckhata-lakh", "").also { it.delete(); it.mkdirs() }
    private val dbFile = File(root, "lakh.db")

    private val target: Int = (System.getenv("SCALE_BILLS") ?: "500000").toInt()

    private val report = StringBuilder()

    private fun say(s: String) {
        report.append(s).append("\n")
        try {
            val out = File("build/scale-lakh-report.md")
            out.parentFile?.mkdirs()
            out.writeText(report.toString())
        } catch (e: Exception) { }
    }

    /** Runs a step, records its time and verdict, and never lets a failure stop the report. */
    private fun step(label: String, body: () -> String) {
        val t0 = System.nanoTime()
        val verdict = try { body() } catch (e: Throwable) {
            "**FAILED** - " + (e.message ?: e.javaClass.simpleName).take(160)
        }
        val ms = (System.nanoTime() - t0) / 1_000_000
        say("| " + label + " | " + ms + " ms | " + verdict + " |")
    }

    private fun mb(bytes: Long): String = String.format(Locale.ENGLISH, "%.1f MB", bytes / 1_048_576.0)

    @Test fun lakhsOfBills() {
        val db = Db.open(dbFile.absolutePath)
        Schema.create(db)
        Schema.migrateToPaise(db)

        say("# Scale report - " + String.format(Locale.ENGLISH, "%,d", target) + " bills")
        say("")
        say("Bulk-loaded into the real schema, then read back through the app's own code.")
        say("")

        try {
            // two outlets: one outlet can only issue 99,999 numbers a year, and 27 years of that
            // is 26.9 lakh - not enough for fifty.
            for (n in 1..8) {
                db.update("INSERT INTO branches(code,name,state,series,nextSerial,gstin) VALUES(?,'Outlet ' || ?, '21', ?, 1, '21ABCDE1234F1Z5')",
                    "S0" + n, n.toString(), "S0" + n)
            }
            Master.addModel(db, "SAMSUNG", "mobile", "GALAXY", hsn = "85171300")

            val t0 = System.nanoTime()
            val made = load(db)
            val loadMs = (System.nanoTime() - t0) / 1_000_000

            say("## What was loaded")
            say("")
            say("| | |")
            say("|---|---|")
            say("| Bills | " + String.format(Locale.ENGLISH, "%,d", made) + " |")
            say("| Units | " + String.format(Locale.ENGLISH, "%,d", count(db, "units")) + " |")
            say("| Database file | " + mb(dbFile.length()) + " |")
            say("| Loading took | " + loadMs + " ms |")
            say("")

            say("## What the app does with them")
            say("")
            say("| Operation | Time | Verdict |")
            say("|---|---|---|")

            step("Count the bills") { String.format(Locale.ENGLISH, "%,d", count(db, "bills")) + " bills" }

            step("Rebuild customers from the bills") { Repair.customers(db).note }

            step("GSTR-1 for one month") {
                val ms = 1_600_000_000_000L
                val csv = Gstr1Table.exportCsv(db, ms, ms + 31L * 86_400_000L)
                String.format(Locale.ENGLISH, "%,d rows", csv.lines().size)
            }

            step("Margin for one financial year") {
                val t = marginTotals(db, FiscalYear.start("2021"), FiscalYear.end("2021"))
                com.swamendu.cckhata.domain.Paise(Math.round(t.net * 100)).format()
            }

            step("The nine customer segments") {
                val segs = CrmSegments.segments(db)
                segs.first().label + " " + segs.first().count
            }

            step("Repair: rebuild the daily totals") { Repair.salesDay(db).note }

            step("Build the whole-book workbook") {
                val sheets = Workbook.build(db)
                String.format(Locale.ENGLISH, "%,d rows across %d sheets", sheets.sumOf { it.second.size }, sheets.size)
            }

            step("Write a backup") {
                val f = File(root, "lakh.pkh")
                Backup.writeFile(db, f, null)
                mb(f.length())
            }

            step("Look at the backup without restoring") {
                val p = Backup.peek(File(root, "lakh.pkh"))
                if (!p.ok) throw IllegalStateException(p.note)
                String.format(Locale.ENGLISH, "%,d bills in the file", p.bills)
            }

            step("Restore into a fresh database") {
                val fresh = Db.open(File(root, "fresh.db").absolutePath)
                try {
                    Schema.create(fresh); Schema.migrateToPaise(fresh)
                    Backup.readFile(fresh, File(root, "lakh.pkh"), null)
                    String.format(Locale.ENGLISH, "%,d bills restored", count(fresh, "bills"))
                } finally { fresh.close() }
            }

            step("Run the health checks on the restored book") {
                val fresh = Db.open(File(root, "fresh.db").absolutePath)
                try {
                    val h = HealthCheck.run(fresh, File(root, "fresh.db").absolutePath, "1.0.0", "scale")
                    h.passed.toString() + " passed, " + h.failed + " failed"
                } finally { fresh.close() }
            }

            say("")
            say("_Memory available to this run: " +
                (Runtime.getRuntime().maxMemory() / 1_048_576) + " MB._")

            assertTrue(made > 0, "nothing was loaded")
        } finally {
            db.close()
        }
    }

    private fun count(db: Db, table: String): Int =
        (db.query("SELECT COUNT(*) AS n FROM " + table).firstOrNull()?.get("n") as? Number)?.toInt() ?: 0

    /**
     * Loads [target] bills, spread across the two outlets and across twenty-seven financial years,
     * with a unit on the shelf for each one. Batched and inside one transaction: a row-at-a-time
     * loop through the ordinary save path would take hours and prove nothing new.
     */
    private fun load(db: Db): Int {
        val bills = db.conn.prepareStatement(
            """INSERT INTO bills(ms, quote, inv, date, buyer, bphone, bstate, baddr1,
               taxable, cgst, sgst, igst, tax, total, paid, balance, cash, upi, card,
               lines, cancelled, reported, branch, interState)
               VALUES(?,0,?,?,?,?,'21','College Square',?,?,?,0,?,?,?,0,?,0,0,?,0,0,?,0)"""
        )
        val units = db.conn.prepareStatement(
            "INSERT INTO units(sku, serial1, cost, dateIn, status, billMs, branch, mrp, qty, cls) " +
                "VALUES('GALAXY', ?, 1000000, '01/01/2020', 'SOLD', ?, ?, 0, 1, 'mobile')"
        )
        var made = 0
        var serial = 0
        val startMs = Calendar.getInstance().apply { clear(); set(2018, Calendar.APRIL, 1, 10, 0, 0) }.timeInMillis
        // April 2018 to March 2027 - the GST years, and no earlier
        val endMs = Calendar.getInstance().apply { clear(); set(2027, Calendar.APRIL, 1, 0, 0, 0) }.timeInMillis
        val span = endMs - startMs

        try {
            db.conn.autoCommit = false
            var i = 0
            while (i < target) {
                // spread over 27 years, one bill every few hours
                // spread evenly across the nine years
                val ms = startMs + (i.toLong() * span / target)
                val fy = FiscalYear.of(ms)
                val outlet = "S0" + (1 + (i % 8))
                val perOutletYear = i / 2
                // one series per outlet per year: 99,999 numbers each
                val serialNo = ((i / 8) % 99_999) + 1
                val inv = outlet + "/" + fy + "/" + String.format(Locale.ENGLISH, "%05d", serialNo)
                val day = java.text.SimpleDateFormat("dd/MM/yyyy", Locale.ENGLISH).format(java.util.Date(ms))

                bills.setLong(1, ms)
                bills.setString(2, inv)
                bills.setString(3, day)
                bills.setString(4, "Customer " + (i % 4000))
                bills.setString(5, "98" + String.format(Locale.ENGLISH, "%08d", i % 4000))
                bills.setLong(6, 1_000_000L)
                bills.setLong(7, 90_000L)
                bills.setLong(8, 90_000L)
                bills.setLong(9, 180_000L)
                bills.setLong(10, 1_180_000L)
                bills.setLong(11, 1_180_000L)
                bills.setLong(12, 1_180_000L)
                bills.setString(13, "[{\"model\":\"GALAXY\",\"brand\":\"SAMSUNG\",\"serial\":\"35" +
                    String.format(Locale.ENGLISH, "%013d", serial + 1) +
                    "\",\"hsn\":\"85171300\",\"qty\":1,\"rate\":11800,\"discount\":0,\"gstRate\":18}]")
                bills.setString(14, outlet)
                bills.addBatch()

                serial++
                units.setString(1, "35" + String.format(Locale.ENGLISH, "%013d", serial))
                units.setLong(2, ms)
                units.setString(3, outlet)
                units.addBatch()

                i++
                if (i % 5000 == 0) {
                    bills.executeBatch()
                    units.executeBatch()
                    made = i
                }
            }
            bills.executeBatch()
            units.executeBatch()
            db.conn.commit()
            made = i
        } finally {
            bills.close()
            units.close()
            db.conn.autoCommit = true
        }
        return made
    }

    /** A counter that resets each financial year, so the serial looks like a shop's. */
    private fun perYearCounter(i: Int): Int = i / 12
}
