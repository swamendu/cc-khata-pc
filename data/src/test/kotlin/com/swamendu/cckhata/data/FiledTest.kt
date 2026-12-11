package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A month that has gone to the government stops moving. The freeze is in the database, not the
 * screen, so a repair or a merge cannot step around it either.
 */
class FiledTest {

    private val file: File = File.createTempFile("cckhata-filed", ".db")

    @AfterTest fun cleanUp() {
        file.delete()
        File(file.absolutePath + "-wal").delete()
        File(file.absolutePath + "-shm").delete()
    }

    private fun open(): Db {
        val db = Db.open(file.absolutePath)
        Schema.create(db)
        Schema.migrateToPaise(db)
        db.update("INSERT INTO branches(code,name,state,series,nextSerial,gstin) VALUES('S01','M','21','S01',1,'21X')")
        Master.addModel(db, "SAMSUNG", "mobile", "GALAXY A57", hsn = "85171300")
        Purchase.receive(db, GrnDraft(distributor = "D", invoiceNo = "1", branch = "S01",
            lines = listOf(GrnLine(model = "GALAXY A57", qty = 2.0, costRupees = 10000.0,
                hsn = "85171300", serials = "350600000000301\n350600000000302"))))
        return db
    }

    private fun sell(db: Db, serial: String, now: Long) = Billing.saveBill(db, "S01", NewBill(
        buyerName = "Ramesh", buyerState = "21", buyerAddr1 = "College Square", cash = 11800.0,
        lines = listOf(NewBillLine(model = "GALAXY A57", qty = 1.0, rate = 11800.0, cost = 10000.0,
            serial = serial, brand = "SAMSUNG", hsn = "85171300"))), now)

    @Test fun markingAMonthFilesItsBills() {
        val db = open()
        try {
            val june = 1_800_000_000_000L
            sell(db, "350600000000301", june)
            val n = Filed.markMonth(db, june)
            assertEquals(1, n, "one bill was in that month")
            assertEquals(1, Filed.reportedBills(db))
            assertTrue(Filed.isFiled(db, june))
        } finally { db.close() }
    }

    @Test fun aFiledBillCannotBeChanged() {
        val db = open()
        try {
            val june = 1_800_000_000_000L
            val b = sell(db, "350600000000301", june)
            Filed.markMonth(db, june)
            var message = ""
            try { db.update("UPDATE bills SET total = 1 WHERE inv = ?", b.inv) }
            catch (e: Exception) { message = e.message ?: "" }
            assertTrue(message.contains("filed return"), "the database refuses: " + message)
        } finally { db.close() }
    }

    @Test fun aFiledBillCannotBeDeleted() {
        val db = open()
        try {
            val june = 1_800_000_000_000L
            val b = sell(db, "350600000000301", june)
            Filed.markMonth(db, june)
            var message = ""
            try { db.update("DELETE FROM bills WHERE inv = ?", b.inv) }
            catch (e: Exception) { message = e.message ?: "" }
            assertTrue(message.contains("cannot be deleted"), message)
        } finally { db.close() }
    }

    @Test fun aBillInAnotherMonthIsStillFree() {
        val db = open()
        try {
            val june = 1_800_000_000_000L
            val july = june + 40L * 24 * 3600 * 1000
            sell(db, "350600000000301", june)
            val b2 = sell(db, "350600000000302", july)
            Filed.markMonth(db, june)
            db.update("UPDATE bills SET total = 2 WHERE inv = ?", b2.inv)
            assertTrue(true, "the July bill moved without complaint")
        } finally { db.close() }
    }

    @Test fun theFiledMonthsAreListed() {
        val db = open()
        try {
            val june = 1_800_000_000_000L
            sell(db, "350600000000301", june)
            Filed.markMonth(db, june)
            val months = Filed.filedMonths(db)
            assertEquals(1, months.size)
            assertTrue(months.first().second.isNotBlank(), "with a name a shop can read")
        } finally { db.close() }
    }

    @Test fun filingTheSameMonthTwiceChangesNothingNew() {
        val db = open()
        try {
            val june = 1_800_000_000_000L
            sell(db, "350600000000301", june)
            Filed.markMonth(db, june)
            assertEquals(0, Filed.markMonth(db, june), "nothing left to mark")
        } finally { db.close() }
    }

    @Test fun theFreezeIsInTheDatabase() {
        val db = open()
        try {
            assertTrue(!Filed.hasFreeze(db), "nothing installed yet")
            Filed.installFreeze(db)
            assertTrue(Filed.hasFreeze(db), "the triggers are there")
        } finally { db.close() }
    }

    @Test fun theFinancialYearRunsAprilToMarch() {
        val cal = java.util.Calendar.getInstance().apply {
            clear(); set(2027, java.util.Calendar.MARCH, 15, 12, 0, 0)
        }
        assertEquals("2627", FiscalYear.of(cal.timeInMillis), "15 March 2027 is still FY 2026-27")
        cal.set(2027, java.util.Calendar.APRIL, 2, 12, 0, 0)
        assertEquals("2728", FiscalYear.of(cal.timeInMillis), "2 April 2027 starts FY 2027-28")
    }

    @Test fun theYearWindowMatchesItsName() {
        val s = FiscalYear.start("2627")
        val e = FiscalYear.end("2627")
        assertEquals("2627", FiscalYear.of(s), "the first moment is in the year")
        assertEquals("2627", FiscalYear.of(e - 1), "and the last moment before the next")
        assertEquals("2728", FiscalYear.of(e), "the boundary belongs to the next year")
    }

    @Test fun theActiveYearCanBeChangedAndReadBack() {
        val db = open()
        try {
            FiscalYear.setActive(db, "2627")
            assertEquals("2627", FiscalYear.active(db))
            var threw = false
            try { FiscalYear.setActive(db, "26-27") } catch (e: Exception) { threw = true }
            assertTrue(threw, "a year is four digits, not five characters")
        } finally { db.close() }
    }

    @Test fun theYearsOnOfferComeFromTheBills() {
        val db = open()
        try {
            val june = 1_800_000_000_000L
            sell(db, "350600000000301", june)
            val years = FiscalYear.available(db, june)
            assertTrue(years.contains(FiscalYear.of(june)), years.toString())
        } finally { db.close() }
    }
}
