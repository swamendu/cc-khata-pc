package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A week in the shop, end to end.
 *
 * Every other test here checks one rule in isolation. This one walks the app the way a shop does:
 * two outlets, stock arriving, a sale, a phone returned, a month filed, a backup taken, the books
 * restored into a fresh machine, and the figures checked at every step against what they should be.
 *
 * It exists because features added separately can each be right and still not add up together.
 */
class ShopWeekTest {

    private val file: File = File.createTempFile("cckhata-week", ".db")
    private val root: File = File.createTempFile("cckhata-week-root", "").also { it.delete(); it.mkdirs() }

    @AfterTest fun cleanUp() {
        file.delete()
        File(file.absolutePath + "-wal").delete()
        File(file.absolutePath + "-shm").delete()
        root.deleteRecursively()
    }

    private fun open(name: String = file.absolutePath): Db {
        val db = Db.open(name)
        Schema.create(db)
        Schema.migrateToPaise(db)
        return db
    }

    private fun ms(y: Int, m: Int, d: Int): Long = java.util.Calendar.getInstance().apply {
        clear(); set(y, m - 1, d, 12, 0, 0)
    }.timeInMillis

    @Test fun aWeekInTheShopAddsUp() {
        val db = open()
        val now = ms(2026, 12, 10)
        try {
            // ---- Monday: the shop is set up, and a second counter opens
            Branches.save(db, Branch(code = "S01", name = "Mobile Mania", state = "21",
                gstin = "21ABCDE1234F1Z5", series = "S01", nextSerial = 1))
            Branches.add(db, "S02", "Mobile Mania - Link Road", gstin = "21ABCDE1234F2Z4", state = "21")
            assertEquals(2, Branches.list(db).size, "two counters")

            Master.addModel(db, "SAMSUNG", "mobile", "GALAXY A57", hsn = "85171300")
            Master.addModel(db, "SAMSUNG", "accessories", "SCREEN GUARD", hsn = "3926")

            // ---- stock arrives at both counters
            Purchase.receive(db, GrnDraft(distributor = "Mobiworld", invoiceNo = "GRN-1", branch = "S01",
                lines = listOf(GrnLine(model = "GALAXY A57", qty = 3.0, costRupees = 10000.0,
                    hsn = "85171300",
                    serials = "350600000000301\n350600000000302\n350600000000303"))))
            Purchase.receive(db, GrnDraft(distributor = "Mobiworld", invoiceNo = "GRN-2", branch = "S02",
                lines = listOf(GrnLine(model = "GALAXY A57", qty = 1.0, costRupees = 10000.0,
                    hsn = "85171300", serials = "350600000000401"))))
            Purchase.receive(db, GrnDraft(distributor = "Mobiworld", invoiceNo = "GRN-3", branch = "S01",
                lines = listOf(GrnLine(model = "SCREEN GUARD", qty = 10.0, costRupees = 50.0,
                    hsn = "3926", category = "accessories"))))

            val atOpening = StockReport.summary(db).units
            assertTrue(atOpening >= 4, "at least the four phones are on the shelf, got " + atOpening)

            // the shop owes the distributor for all of it
            val owed = Payables.outstanding(db).first { it.distributor == "Mobiworld" }
            assertEquals(4_050_000L, owed.billedPaise, "4 x 10,000 + 10 x 50, in paise")
            assertEquals(owed.billedPaise, owed.balancePaise, "nothing paid yet")

            // ---- Tuesday: a sale at the first counter
            val sale = Billing.saveBill(db, "S01", NewBill(
                buyerName = "Ramesh", buyerPhone = "9820000001", buyerState = "21",
                buyerAddr1 = "College Square", cash = 11800.0,
                lines = listOf(NewBillLine(model = "GALAXY A57", qty = 1.0, rate = 11800.0, cost = 10000.0,
                    serial = "350600000000301", brand = "SAMSUNG", hsn = "85171300"))), now)
            assertTrue(sale.inv.startsWith("S01/2627/"), sale.inv)
            assertEquals(1_180_000L, sale.totals.grand.value, "the bill's total")

            // a guard goes with it, from counted stock
            val sale2 = Billing.saveBill(db, "S01", NewBill(
                buyerName = "Ramesh", buyerPhone = "9820000001", buyerState = "21",
                buyerAddr1 = "College Square", cash = 236.0,
                lines = listOf(NewBillLine(model = "SCREEN GUARD", qty = 2.0, rate = 118.0, cost = 50.0,
                    category = "accessories", brand = "SAMSUNG", hsn = "3926"))), now + 1000)
            assertTrue(sale2.inv.startsWith("S01/2627/"), sale2.inv)

            // ---- Wednesday: the phone comes back
            val beforeReturn = StockReport.summary(db).units
            val cn = CreditNotes.issue(db, sale.inv, "customer changed their mind",
                who = "owner", now = now + 86_400_000L, nature = "RETURN")
            assertTrue(cn.startsWith("C01/2627/"), cn)
            assertEquals(beforeReturn + 1, StockReport.summary(db).units,
                "the phone is back on the shelf")

            // and a discount on the guard bill, which moves no goods
            val beforeDiscount = StockReport.summary(db).units
            val cn2 = CreditNotes.issue(db, sale2.inv, "goodwill discount",
                who = "owner", now = now + 86_400_000L, nature = "DISCOUNT")
            assertTrue(cn2.startsWith("C01/2627/"), cn2)
            assertEquals(beforeDiscount, StockReport.summary(db).units,
                "a discount brings nothing back")

            // ---- Thursday: a phone goes back to the distributor
            DebitNotes.issue(db, distributor = "Mobiworld", model = "GALAXY A57",
                imei = "350600000000302", taxableRupees = 10000.0, gstRupees = 1800.0,
                reason = "dead on arrival", now = now)
            val afterReturn = Payables.outstanding(db).first { it.distributor == "Mobiworld" }
            assertTrue(afterReturn.returnedPaise > 0, "the return is on the payable")
            assertEquals(afterReturn.billedPaise - afterReturn.returnedPaise, afterReturn.balancePaise,
                "and the balance is billed less returned")

            // ---- Friday: the margin, read through the month
            val m = marginTotals(db, Period.thisMonth(now).first, Period.thisMonth(now).second)
            assertEquals(2, m.creditNotes, "both notes are in this month")
            assertTrue(m.credited > 0, "something was credited back")
            assertTrue(m.returnedCost > 0, "and the returned phone's cost came back with it")
            assertEquals(m.net - (m.credited - m.returnedCost), m.netAfterCredit, 0.01,
                "the margin follows Tally's rule")

            // ---- Saturday: the return is filed
            val filed = Filed.markMonth(db, now)
            assertTrue(filed > 0, "the month's bills are marked")
            var refused = ""
            try { db.update("UPDATE bills SET total = 1 WHERE inv = ?", sale.inv) }
            catch (e: Exception) { refused = e.message ?: "" }
            assertTrue(refused.contains("filed return"), "a filed bill cannot be moved: " + refused)

            // ---- Sunday: a backup, and a new machine
            val shelfAtBackup = StockReport.summary(db).units
            val backup = File(root, "week.pkh")
            Backup.writeFile(db, backup, null)
            val peek = Backup.peek(backup)
            assertTrue(peek.ok, peek.note)
            assertEquals(2, peek.bills, "two bills in the file")

            val fresh = open(File(root, "fresh.db").absolutePath)
            try {
                Backup.readFile(fresh, backup, null)

                // everything the shop cannot re-enter by hand is there
                assertEquals(2, (fresh.query("SELECT COUNT(*) AS n FROM bills").first()["n"] as Number).toInt())
                val shelfAfter = StockReport.summary(fresh).units
                if (shelfAtBackup != shelfAfter) {
                    java.io.File("build/data-failures.txt").appendText(
                        "shelf: before=" + shelfAtBackup + " after=" + shelfAfter +
                        " unitsBefore=" + (db.query("SELECT COUNT(*) AS n FROM units").first()["n"]) +
                        " unitsAfter=" + (fresh.query("SELECT COUNT(*) AS n FROM units").first()["n"]) + "\n")
                }
                assertEquals(shelfAtBackup, shelfAfter,
                    "the shelf, exactly as it stood when the copy was taken")
                assertEquals(2, (fresh.query("SELECT COUNT(*) AS n FROM credit_notes").first()["n"] as Number).toInt(),
                    "both credit notes - the return and the discount")
                assertEquals(1, (fresh.query("SELECT COUNT(*) AS n FROM debit_notes").first()["n"] as Number).toInt(),
                    "the debit note")
                assertEquals(1, (fresh.query("SELECT COUNT(*) AS n FROM filed_months").first()["n"] as Number).toInt(),
                    "which month is filed - a restore that lost this would re-open it")
                assertEquals(2, Branches.list(fresh).size, "both outlets")

                // and the books still add up on the new machine
                val report = HealthCheck.run(fresh, File(root, "fresh.db").absolutePath, "1.0.0", "PP14")
                assertEquals(0, report.failed, "the restored book passes every check: " +
                    report.checks.filter { !it.ok && !it.warnOnly }.joinToString { it.name + " - " + it.detail })

                // the payable is the same on both machines
                val before = Payables.outstanding(db).first { it.distributor == "Mobiworld" }
                val after = Payables.outstanding(fresh).first { it.distributor == "Mobiworld" }
                assertEquals(before.balancePaise, after.balancePaise, "what is owed does not change in transit")

                // the workbook opens and agrees
                val sheets = Workbook.build(fresh)
                val bills = sheets.first { it.first == "Bills" }.second
                assertEquals(3, bills.size, "a header and two bills")
            } finally { fresh.close() }
        } finally { db.close() }
    }
}
