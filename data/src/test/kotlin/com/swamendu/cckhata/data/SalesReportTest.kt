package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SalesReportTest {

    private val file: File = File.createTempFile("cckhata-sales", ".db")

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
        Purchase.receive(db, GrnDraft(distributor = "D", invoiceNo = "1", branch = "S01",
            lines = listOf(GrnLine(model = "PHONE", qty = 3.0, costRupees = 10000.0,
                serials = "350600000000301\n350600000000302\n350600000000303"))))
        return db
    }

    private fun sell(db: Db, serial: String, rate: Double, cash: Double, upi: Double, dayOffset: Long = 0L): String {
        val now = System.currentTimeMillis() + dayOffset * 86_400_000L
        return Billing.saveBill(db, "S01", NewBill(
            buyerName = "X", cash = cash, upi = upi,
            lines = listOf(NewBillLine(model = "PHONE", qty = 1.0, rate = rate, cost = 10000.0,
                serial = serial, brand = "B"))
        ), now).inv
    }

    @Test fun theReportAddsUpTheBills() {
        val db = open()
        try {
            sell(db, "350600000000301", 11800.0, 11800.0, 0.0)
            sell(db, "350600000000302", 11800.0, 0.0, 11800.0)
            val s = SalesReport.summary(db, 0L, System.currentTimeMillis() + 86_400_000L)
            assertEquals(2, s.bills)
            assertEquals(2360000L, s.salesPaise)
            assertEquals(2000000L, s.taxablePaise, "11,800 inclusive at 18% is 10,000 taxable")
            assertEquals(360000L, s.taxPaise)
            assertEquals(1180000L, s.cashPaise)
            assertEquals(1180000L, s.upiPaise)
            assertEquals(0L, s.cardPaise)
            assertEquals(1180000L, s.averagePaise)
        } finally { db.close() }
    }

    @Test fun aCancelledBillIsNotASale() {
        val db = open()
        try {
            sell(db, "350600000000301", 11800.0, 11800.0, 0.0)
            db.update("UPDATE bills SET cancelled = 1")
            val s = SalesReport.summary(db, 0L, System.currentTimeMillis() + 86_400_000L)
            assertEquals(0, s.bills, "a cancelled bill never happened")
            assertEquals(0L, s.salesPaise)
        } finally { db.close() }
    }

    @Test fun theDaysAreSeparated() {
        val db = open()
        try {
            sell(db, "350600000000301", 11800.0, 11800.0, 0.0)
            sell(db, "350600000000302", 5900.0, 5900.0, 0.0, dayOffset = 1L)
            val days = SalesReport.byDay(db, 0L, System.currentTimeMillis() + 3L * 86_400_000L)
            assertEquals(2, days.size, "two different days")
            assertEquals(1180000L, days.first().salesPaise)
            assertEquals(590000L, days.last().salesPaise)
            assertTrue(days.first().day.length == 10, "a readable dd/MM/yyyy day")
        } finally { db.close() }
    }

    @Test fun anEmptyPeriodIsZeroNotAnError() {
        val db = open()
        try {
            val s = SalesReport.summary(db, 0L, 1L)
            assertEquals(0, s.bills)
            assertEquals(0L, s.salesPaise)
            assertEquals(0L, s.averagePaise, "no bills means no average, not a divide by zero")
            assertTrue(SalesReport.byDay(db, 0L, 1L).isEmpty())
        } finally { db.close() }
    }

    @Test fun thePaymentMixCoversTheDrawer() {
        val db = open()
        try {
            sell(db, "350600000000301", 11800.0, 5000.0, 6800.0)
            val s = SalesReport.summary(db, 0L, System.currentTimeMillis() + 86_400_000L)
            val mix = SalesReport.paymentMix(s)
            assertEquals(500000L, mix.first { it.first == "Cash" }.second)
            assertEquals(680000L, mix.first { it.first == "UPI" }.second)
            assertEquals(s.salesPaise, mix.sumOf { it.second }, "the mix must add up to the sales")
        } finally { db.close() }
    }
}
