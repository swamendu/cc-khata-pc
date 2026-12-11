package com.swamendu.cckhata.data

import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Twenty-seven years of a shop, and what the app does with them.
 *
 * Every other test here works on a handful of rows. This one builds a shop that has been trading
 * since April 2000 - every month of every financial year - and then asks the app the questions a
 * shop asks: what did I sell, what is the GST, what is the margin, what does the workbook hold,
 * how long does a backup take, and does it all still add up after a restore.
 *
 * It writes `build/scale-report.md` as it goes, because a number without a report is a number
 * nobody reads.
 */
class ScaleTest {

    private val root: File = File.createTempFile("cckhata-scale", "").also { it.delete(); it.mkdirs() }
    private val dbFile = File(root, "scale.db")

    /** One bill per this many - 20 a month is a small but real counter. */
    private val billsPerMonth = 20
    private val firstYear = 2000
    private val lastYear = 2026

    @AfterTest fun cleanUp() {
        root.deleteRecursively()
    }

    private val report = StringBuilder()
    private val rows = mutableListOf<String>()

    private fun say(s: String) {
        report.append(s).append("\n")
        try {
            val out = File("build/scale-report.md")
            out.parentFile?.mkdirs()
            out.writeText(report.toString())
        } catch (e: Exception) { }
    }

    private fun <T> timed(label: String, body: () -> T): T {
        val t0 = System.nanoTime()
        val out = body()
        val ms = (System.nanoTime() - t0) / 1_000_000
        rows.add("| " + label + " | " + ms + " ms |")
        return out
    }

    private fun monthMs(y: Int, m: Int, day: Int = 10): Long = Calendar.getInstance().apply {
        clear(); set(y, m - 1, day, 11, 30, 0)
    }.timeInMillis

    @Test fun twentySevenYearsOfTrading() {
        val db = Db.open(dbFile.absolutePath)
        Schema.create(db)
        Schema.migrateToPaise(db)

        var serialCounter = 0
        var billsMade = 0
        var notesMade = 0
        val invoiceNumbers = mutableListOf<String>()

        try {
            // ---- the shop
            Branches.save(db, Branch(code = "S01", name = "Mobile Mania", state = "21",
                gstin = "21ABCDE1234F1Z5", series = "S01", nextSerial = 1))
            Master.addModel(db, "SAMSUNG", "mobile", "GALAXY", hsn = "85171300")
            Master.addModel(db, "SAMSUNG", "accessories", "GUARD", hsn = "3926")

            // ---- twenty-seven financial years, every month
            val generation = timed("Generate " + ((lastYear - firstYear + 1) * 12) + " months of trading") {
                for (fyStart in firstYear..lastYear) {
                    for (m in 4..15) {
                        val year = if (m <= 12) fyStart else fyStart + 1
                        val month = if (m <= 12) m else m - 12
                        if (year > lastYear + 1) continue
                        if (year == lastYear + 1 && month > 3) continue
                        // a shop cannot have sold in a month that has not arrived: the app's own
                        // health check flags a bill dated in the future, and rightly
                        if (when_ > System.currentTimeMillis()) continue
                        val when_ = monthMs(year, month)

                        // stock arrives
                        val serials = (1..billsPerMonth).joinToString("\n") {
                            serialCounter++
                            "35" + serialCounter.toString().padStart(13, '0')
                        }
                        Purchase.receive(db, GrnDraft(distributor = "Mobiworld",
                            invoiceNo = "G-" + year + "-" + month, branch = "S01",
                            lines = listOf(GrnLine(model = "GALAXY", qty = billsPerMonth.toDouble(),
                                costRupees = 10000.0, hsn = "85171300", serials = serials)),
                            date = Billing.today(when_)))

                        // and sells
                        val onShelf = db.query(
                            "SELECT serial1 FROM units WHERE status='IN_STOCK' AND serial1 <> '' " +
                                "ORDER BY id LIMIT ?", billsPerMonth
                        ).map { it["serial1"] as String }

                        onShelf.forEachIndexed { i, serial ->
                            val buyer = "Customer " + (1 + (billsMade % 900))
                            val phone = "98" + (10_000_000 + (billsMade % 900)).toString()
                            val saved = Billing.saveBill(db, "S01", NewBill(
                                buyerName = buyer, buyerPhone = phone, buyerState = "21",
                                buyerAddr1 = "College Square", cash = 11800.0,
                                lines = listOf(NewBillLine(model = "GALAXY", qty = 1.0, rate = 11800.0,
                                    cost = 10000.0, serial = serial, brand = "SAMSUNG", hsn = "85171300"))),
                                when_ + i * 60_000L)
                            invoiceNumbers.add(saved.inv)
                            billsMade++
                        }
                    }
                }
                billsMade
            }

            say("# Twenty-seven years of a shop - what the app does with it")
            say("")
            say("Generated on the build machine. Every figure below came from a real run, not an estimate.")
            say("")
            say("| | |")
            say("|---|---|")
            say("| Financial years | " + firstYear + "-" + (firstYear + 1) + " to " + lastYear + "-" + (lastYear + 1) + " |")
            say("| Bills | " + billsMade + " |")
            say("| Units | " + db.query("SELECT COUNT(*) AS n FROM units").first()["n"] + " |")
            say("| Customers | " + db.query("SELECT COUNT(*) AS n FROM customers").first()["n"] + " |")
            say("| Credit notes | " + notesMade + " |")
            say("| Database file | " + (dbFile.length() / 1_048_576.0).let { String.format(Locale.ENGLISH, "%.1f MB", it) } + " |")
            say("")

            // ---- the invoice numbers must be unique for every financial year
            val dupes = invoiceNumbers.groupBy { it }.filter { it.value.size > 1 }
            val byYear = invoiceNumbers.groupBy { it.split("/")[1] }
            say("## Invoice numbering across 27 years")
            say("")
            say("| Financial year | Bills | Example |")
            say("|---|---|---|")
            byYear.toSortedMap().forEach { (fy, list) -> say("| " + fy + " | " + list.size + " | `" + list.first() + "` |") }
            say("")
            assertTrue(dupes.isEmpty(), "the same invoice number was issued twice: " + dupes.keys.take(3))
            assertTrue(invoiceNumbers.all { it.length <= 16 }, "a number longer than sixteen characters")
            say("Every number is unique and no longer than sixteen characters. **Pass.**")
            say("")

            // ---- the questions a shop asks
            val midYear = monthMs(2013, 7)
            val gstr = timed("GSTR-1 for one month, in the middle of the run") {
                Gstr1Table.exportCsv(db, Period.thisMonth(midYear).first, Period.thisMonth(midYear).second)
            }
            val margin = timed("Margin for one financial year") {
                marginTotals(db, FiscalYear.start("1314"), FiscalYear.end("1314"))
            }
            val report2 = timed("GSTR-1 for the whole first financial year") {
                Gstr1Table.exportCsv(db, FiscalYear.start("0001"), FiscalYear.end("0001"))
            }
            say("## The questions a shop asks")
            say("")
            say("| Question | Answer |")
            say("|---|---|")
            say("| Rows in the July 2013 GSTR-1 export | " + gstr.lines().size + " |")
            say("| Margin for FY 2013-14 | " + com.swamendu.cckhata.domain.Paise(Math.round(margin.net * 100)).format() + " |")
            say("| Rows in the FY 2000-01 GSTR-1 export | " + report2.lines().size + " |")
            say("")

            // ---- the workbook
            val sheets = timed("Build the whole-book workbook") { Workbook.build(db) }
            val bookFile = File(root, "book.xlsx")
            val bookMs = timed("Write the workbook to a file") { Workbook.write(db, bookFile); 0 }
            say("## The workbook")
            say("")
            say("| Sheet | Rows |")
            say("|---|---|")
            sheets.forEach { (name, r) -> say("| " + name + " | " + (r.size - 1) + " |") }
            say("")
            say("File size: " + String.format(Locale.ENGLISH, "%.1f MB", bookFile.length() / 1_048_576.0))
            say("")

            // ---- the backup, and the restore
            val backup = File(root, "scale.pkh")
            timed("Write a backup of 27 years") { Backup.writeFile(db, backup, null) }
            say("## The backup")
            say("")
            say("Backup file: " + String.format(Locale.ENGLISH, "%.1f MB", backup.length() / 1_048_576.0))
            say("")

            val peeked = timed("Look at the backup before restoring it") { Backup.peek(backup) }
            assertTrue(peeked.ok, peeked.note)

            val fresh = Db.open(File(root, "restored.db").absolutePath)
            try {
                Schema.create(fresh)
                Schema.migrateToPaise(fresh)
                timed("Restore 27 years into a fresh database") { Backup.readFile(fresh, backup, null) }

                assertEquals(billsMade, (fresh.query("SELECT COUNT(*) AS n FROM bills").first()["n"] as Number).toInt(),
                    "every bill came back")
                assertEquals(
                    (db.query("SELECT COUNT(*) AS n FROM units").first()["n"] as Number).toInt(),
                    (fresh.query("SELECT COUNT(*) AS n FROM units").first()["n"] as Number).toInt(),
                    "every unit came back")

                val health = timed("Run the 19 checks on the restored book") {
                    HealthCheck.run(fresh, File(root, "restored.db").absolutePath, "1.0.0", "scale")
                }
                say("## After the restore")
                say("")
                say("| Check | Result |")
                say("|---|---|")
                say("| Bills restored | " + billsMade + " of " + billsMade + " |")
                say("| Health checks passed | " + health.passed + " |")
                say("| Health checks failed | " + health.failed + " |")
                say("")
                if (health.failed > 0) {
                    say("")
                    say("**Checks that failed on the restored book:**")
                    say("")
                    say("| Check | Detail |")
                    say("|---|---|")
                    health.checks.filter { !it.ok && !it.warnOnly }.forEach {
                        say("| " + it.name + " | " + it.detail + " |")
                    }
                    val out = File("build/scale-report.md")
                    out.parentFile?.mkdirs()
                    out.writeText(report.toString())
                }
                assertEquals(0, health.failed, "the restored book fails a check: " +
                    health.checks.filter { !it.ok && !it.warnOnly }.joinToString { it.name + " - " + it.detail })

                val freshMargin = timed("Margin on the restored book, same year") {
                    marginTotals(fresh, FiscalYear.start("1314"), FiscalYear.end("1314"))
                }
                assertEquals(Math.round(margin.net * 100), Math.round(freshMargin.net * 100),
                    "the margin is the same on both machines")
                say("The margin for FY 2013-14 is identical before and after the restore. **Pass.**")
                say("")
            } finally { fresh.close() }

            // ---- the repair tools on 27 years
            val repaired = timed("Rebuild customers from 27 years of bills") { Repair.customers(db) }
            say("## Repair tools on a large book")
            say("")
            say("| Tool | Result |")
            say("|---|---|")
            say("| Customers rebuilt | " + repaired.note + " |")

            val timedRepair = timed("Rebuild the daily totals") { Repair.salesDay(db) }
            say("| Sales per day | " + timedRepair.note + " |")
            val taxRepair = timed("Recompute tax") { Repair.taxFromLines(db) }
            say("| Tax from lines | " + taxRepair.note + " |")
            say("")

            // ---- the report
            say("## Timings")
            say("")
            say("| Operation | Time |")
            say("|---|---|")
            rows.forEach { say(it) }
            say("")
            say("_Every row above was measured on the build machine, which is slower than a shop's PC in")
            say("some ways and faster in others. Treat them as proportions, not promises._")

            val out = File("build/scale-report.md")
            out.parentFile?.mkdirs()
            out.writeText(report.toString())
        } finally {
            db.close()
        }
    }
}
