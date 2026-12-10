package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class Gstr1TableTest {

    private val file: File = File.createTempFile("cckhata-gstr", ".db")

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
        Master.addModel(db, "REDMI", "mobile", "NOTE 15", hsn = "8517", gstRate = 18.0)
        Purchase.receive(db, GrnDraft(distributor = "D", invoiceNo = "1", branch = "S01",
            lines = listOf(
                GrnLine(model = "NOTE 15", qty = 2.0, costRupees = 12000.0, serials = "350600000000301\n350600000000302"),
                GrnLine(model = "UNLISTED", qty = 1.0, costRupees = 5000.0, serials = "350600000000303")
            )))
        return db
    }

    @Test fun table12GroupsByHsn() {
        val db = open()
        try {
            Billing.saveBill(db, "S01", NewBill(cash = 2360.0, lines = listOf(
                NewBillLine(model = "NOTE 15", qty = 1.0, rate = 1180.0, serial = "350600000000301", hsn = "8517"),
                NewBillLine(model = "NOTE 15", qty = 1.0, rate = 1180.0, serial = "350600000000302", hsn = "8517")
            )))
            val now = System.currentTimeMillis()
            val rows = Gstr1Table.table12(db, 0L, now + 86_400_000L)
            assertEquals(1, rows.size, "both lines carry the same HSN")
            assertEquals("8517", rows[0].hsn)
            assertEquals(2.0, rows[0].qty)
            assertEquals(200000L, rows[0].taxablePaise, "two lines of 1,000 taxable")
            assertEquals(36000L, rows[0].taxPaise)
        } finally { db.close() }
    }

    @Test fun aLineWithNoHsnFallsBackToTheCatalogue() {
        val db = open()
        try {
            Billing.saveBill(db, "S01", NewBill(cash = 1180.0, lines = listOf(
                NewBillLine(model = "NOTE 15", qty = 1.0, rate = 1180.0, serial = "350600000000301")
            )))
            val rows = Gstr1Table.table12(db, 0L, System.currentTimeMillis() + 86_400_000L)
            assertEquals("8517", rows.first().hsn, "the catalogue knows this model's HSN")
        } finally { db.close() }
    }

    @Test fun anUnknownModelIsFiledUnderZeroesNotGuessed() {
        val db = open()
        try {
            Billing.saveBill(db, "S01", NewBill(cash = 1180.0, lines = listOf(
                NewBillLine(model = "UNLISTED", qty = 1.0, rate = 1180.0, serial = "350600000000303")
            )))
            val rows = Gstr1Table.table12(db, 0L, System.currentTimeMillis() + 86_400_000L)
            assertEquals("0000", rows.first().hsn, "no HSN anywhere means 0000, never a guess")
        } finally { db.close() }
    }

    @Test fun aCancelledBillIsCountedButNotFiled() {
        val db = open()
        try {
            val inv = Billing.saveBill(db, "S01", NewBill(cash = 1180.0, lines = listOf(
                NewBillLine(model = "NOTE 15", qty = 1.0, rate = 1180.0, serial = "350600000000301", hsn = "8517")
            ))).inv
            Billing.cancel(db, inv, "returned")
            val now = System.currentTimeMillis() + 86_400_000L
            assertTrue(Gstr1Table.table12(db, 0L, now).isEmpty(), "a cancelled bill has no taxable value")
            assertEquals(1, Gstr1Table.cancelledCount(db, 0L, now), "but Table 13 must still count it")
        } finally { db.close() }
    }

    @Test fun theExportClassifiesEachBill() {
        val db = open()
        try {
            Billing.saveBill(db, "S01", NewBill(buyerGst = "21ABCDE1234F1Z5", cash = 1180.0, lines = listOf(
                NewBillLine(model = "NOTE 15", qty = 1.0, rate = 1180.0, serial = "350600000000301", hsn = "8517")
            )))
            Billing.saveBill(db, "S01", NewBill(cash = 590.0, lines = listOf(
                NewBillLine(model = "NOTE 15", qty = 1.0, rate = 590.0, serial = "350600000000302", hsn = "8517")
            )))
            val csv = Gstr1Table.exportCsv(db, 0L, System.currentTimeMillis() + 86_400_000L)
            val lines = csv.trim().lines()
            assertEquals(3, lines.size, "header plus two bills")
            assertTrue(lines[0].startsWith("GSTIN,Invoice,Date"))
            assertTrue(lines[1].contains("B2B"), "a bill with a GSTIN is B2B: " + lines[1])
            assertTrue(lines[2].contains("B2C"), "one without is B2C: " + lines[2])
        } finally { db.close() }
    }

    @Test fun anInterStateSaleOverTwoAndAHalfLakhIsB2cLarge() {
        val db = open()
        try {
            Billing.saveBill(db, "S01", NewBill(buyerState = "19", buyerName = "Ramesh",
                buyerAddr1 = "College Square", buyerPan = "ABCDE1234F", cash = 295000.0, lines = listOf(
                NewBillLine(model = "NOTE 15", qty = 1.0, rate = 295000.0, serial = "350600000000301", hsn = "8517")
            )))
            val csv = Gstr1Table.exportCsv(db, 0L, System.currentTimeMillis() + 86_400_000L)
            assertTrue(csv.contains("B2C large"), "over 2.5 lakh and inter-state is B2C large: " + csv.lines()[1])
        } finally { db.close() }
    }
}
