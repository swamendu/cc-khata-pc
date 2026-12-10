package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CreditNoteNettingTest {

    private val file: File = File.createTempFile("cckhata-cnnet", ".db")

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

    @Test fun theMonthReportNetsTheNotesItIssued() {
        val db = open()
        try {
            val now = System.currentTimeMillis()
            val bill = sell(db, now)
            val before = Reports.month(db, now - 86_400_000L, now + 86_400_000L)
            CreditNotes.issue(db, bill.inv, "customer returned the phone", "", "S01", now)
            val after = Reports.month(db, now - 86_400_000L, now + 86_400_000L)

            assertEquals(1, after.creditNoteCount)
            assertEquals(before.taxablePaise, after.creditNoteTaxablePaise, "the whole bill is reversed")
            assertEquals(before.taxablePaise - after.creditNoteTaxablePaise, after.netTaxablePaise)
            assertEquals(0L, after.netTaxablePaise, "one bill, one note, nothing left to declare")
            assertEquals(0L, after.netTaxPaise)
        } finally { db.close() }
    }

    @Test fun aMonthWithNoNotesIsUnchanged() {
        val db = open()
        try {
            val now = System.currentTimeMillis()
            sell(db, now)
            val r = Reports.month(db, now - 86_400_000L, now + 86_400_000L)
            assertEquals(0, r.creditNoteCount)
            assertEquals(r.taxablePaise, r.netTaxablePaise)
            assertEquals(r.taxPaise, r.netTaxPaise)
        } finally { db.close() }
    }

    @Test fun theCsvCarriesTheNoteAndTheNetLine() {
        val db = open()
        try {
            val now = System.currentTimeMillis()
            val bill = sell(db, now)
            CreditNotes.issue(db, bill.inv, "returned", "", "S01", now)
            val csv = Gstr1Table.exportCsv(db, now - 86_400_000L, now + 86_400_000L)
            assertTrue(csv.contains("Credit note"), "the note is a row of its own: " + csv)
            assertTrue(csv.contains("NET"), "and there is a net line")
            assertTrue(csv.contains("-15254.24") || csv.contains("-15254.2"), "the note is negative")
        } finally { db.close() }
    }

    @Test fun aCancelledBillDoesNotReduceTheTotalsTwice() {
        val db = open()
        try {
            val now = System.currentTimeMillis()
            val a = sell(db, now)
            Billing.cancel(db, a.inv, "wrong entry")
            val r = Reports.month(db, now - 86_400_000L, now + 86_400_000L)
            assertEquals(0L, r.taxablePaise, "a cancelled bill is already out of the month")
            assertEquals(0L, r.netTaxablePaise)
        } finally { db.close() }
    }
}
