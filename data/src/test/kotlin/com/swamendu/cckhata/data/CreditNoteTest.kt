package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CreditNoteTest {

    private val file: File = File.createTempFile("cckhata-cn", ".db")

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
            lines = listOf(GrnLine(model = "GALAXY A57", qty = 1.0, costRupees = 10000.0,
                hsn = "85171300", serials = "350600000000301"))))
        return db
    }

    private fun sell(db: Db, now: Long) = Billing.saveBill(db, "S01", NewBill(
        buyerName = "Ramesh", buyerState = "21", buyerAddr1 = "College Square", cash = 18000.0,
        lines = listOf(NewBillLine(model = "GALAXY A57", qty = 1.0, rate = 18000.0, cost = 10000.0,
            serial = "350600000000301", brand = "SAMSUNG", hsn = "85171300"))), now)

    @Test fun aCreditNoteReversesTheBillsOwnTaxExactly() {
        val db = open()
        try {
            val now = System.currentTimeMillis()
            val bill = sell(db, now)
            val cnNo = CreditNotes.issue(db, bill.inv, "customer returned the phone", "Ramesh (owner)", "S01", now)
            assertTrue(cnNo.startsWith("C01/2627/"), cnNo)
            val cn = CreditNotes.list(db, now - 86_400_000L, now + 86_400_000L).first()
            val b = BillView.byInv(db, bill.inv)!!
            assertEquals(b.taxablePaise, cn.taxablePaise, "the taxable value is copied, not recomputed")
            assertEquals(b.cgstPaise, cn.cgstPaise)
            assertEquals(b.sgstPaise, cn.sgstPaise)
            assertEquals(b.totalPaise, cn.totalPaise)
            assertEquals(b.taxPaise(), cn.taxPaise, "and the tax reverses exactly")
        } finally { db.close() }
    }

    @Test fun theNumberCarriesAHyphenSoItCannotCollideWithABill() {
        val db = open()
        try {
            val now = System.currentTimeMillis()
            val bill = sell(db, now)
            val cnNo = CreditNotes.issue(db, bill.inv, "returned", "", "S01", now)
            assertTrue(cnNo.startsWith("C01/2627/"), "a credit note has its own series: " + cnNo)
            assertEquals(14, cnNo.length, "fourteen characters, like a bill: " + cnNo)
            assertTrue(cnNo.length <= 16, "inside the sixteen Rule 53 allows")
            assertTrue(cnNo != bill.inv)
        } finally { db.close() }
    }

    @Test fun aSecondNoteOnTheSameBillIsRefused() {
        val db = open()
        try {
            val now = System.currentTimeMillis()
            val bill = sell(db, now)
            CreditNotes.issue(db, bill.inv, "returned", "", "S01", now)
            val second = CreditNotes.issue(db, bill.inv, "returned again", "", "S01", now)
            assertTrue(second.contains("already issued"), second)
        } finally { db.close() }
    }

    @Test fun aCreditNoteNeedsAReason() {
        val db = open()
        try {
            val now = System.currentTimeMillis()
            val bill = sell(db, now)
            assertTrue(CreditNotes.issue(db, bill.inv, "  ", "", "S01", now).contains("reason"))
        } finally { db.close() }
    }

    @Test fun theNoteIsCountedInTheMonthItWasIssued() {
        val db = open()
        try {
            val now = System.currentTimeMillis()
            val bill = sell(db, now)
            CreditNotes.issue(db, bill.inv, "returned", "", "S01", now)
            // the same note is not in a period a year earlier
            assertEquals(0L, CreditNotes.taxablePaise(db, now - 400L * 86_400_000L, now - 300L * 86_400_000L))
            assertTrue(CreditNotes.taxablePaise(db, now - 86_400_000L, now + 86_400_000L) > 0)
        } finally { db.close() }
    }

    @Test fun theDeadlineIsTheThirtiethOfNovemberAfterTheFinancialYear() {
        val march2027 = java.util.Calendar.getInstance().apply { clear(); set(2027, 2, 15, 12, 0, 0) }.timeInMillis
        val d = java.util.Calendar.getInstance().apply { timeInMillis = CreditNotes.deadline(march2027) }
        assertEquals(2027, d.get(java.util.Calendar.YEAR))
        assertEquals(java.util.Calendar.NOVEMBER, d.get(java.util.Calendar.MONTH))
        assertEquals(30, d.get(java.util.Calendar.DAY_OF_MONTH))
    }

    @Test fun anUnknownBillIsRefused() {
        val db = open()
        try {
            assertTrue(CreditNotes.issue(db, "S01/2627/99999", "returned", "", "S01").contains("could not be read"))
        } finally { db.close() }
    }
}
