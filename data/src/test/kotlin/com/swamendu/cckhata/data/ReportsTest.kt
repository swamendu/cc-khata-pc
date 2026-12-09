package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ReportsTest {

    private val file: File = File.createTempFile("cckhata-reports", ".db")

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
            lines = listOf(
                GrnLine(model = "PHONE", qty = 2.0, costRupees = 10000.0, serials = "350600000000301\n350600000000302"),
                GrnLine(model = "SPLIT", qty = 1.0, costRupees = 10000.0, serials = "350600000000303")
            )))
        return db
    }

    private fun sell(db: Db, serial: String, model: String, rate: Double, gstin: String = "", gst: Double = 18.0): String =
        Billing.saveBill(db, "S01", NewBill(
            buyerName = "X", buyerGst = gstin, cash = rate,
            lines = listOf(NewBillLine(model = model, qty = 1.0, rate = rate, cost = 10000.0,
                serial = serial, brand = "B", gstRate = gst))
        )).inv

    @Test fun theMonthAddsUpTheBills() {
        val db = open()
        try {
            sell(db, "350600000000301", "PHONE", 11800.0)
            sell(db, "350600000000302", "PHONE", 11800.0)
            val now = System.currentTimeMillis()
            val r = Reports.month(db, Reports.monthStart(now), Reports.monthEnd(now))
            assertEquals(2, r.bills)
            assertEquals(2360000L, r.salesPaise)
            assertEquals(2000000L, r.taxablePaise)
            assertEquals(360000L, r.taxPaise)
            assertEquals(r.salesPaise - r.taxablePaise, r.taxPaise, "tax is the gap between sales and taxable")
        } finally { db.close() }
    }

    @Test fun b2bAndB2cAreSplitByTheBuyersGstin() {
        val db = open()
        try {
            sell(db, "350600000000301", "PHONE", 11800.0, gstin = "21ABCDE1234F1Z5")
            sell(db, "350600000000302", "PHONE", 5900.0)
            val now = System.currentTimeMillis()
            val r = Reports.month(db, Reports.monthStart(now), Reports.monthEnd(now))
            assertEquals(1, r.b2bCount)
            assertEquals(1180000L, r.b2bPaise)
            assertEquals(1, r.b2cCount)
            assertEquals(590000L, r.b2cPaise)
        } finally { db.close() }
    }

    @Test fun theRateBucketsSplitAMixedBill() {
        val db = open()
        try {
            Billing.saveBill(db, "S01", NewBill(
                buyerName = "X", cash = 2360.0,
                lines = listOf(
                    NewBillLine(model = "PHONE", qty = 1.0, rate = 1180.0, cost = 1000.0, serial = "350600000000301", gstRate = 18.0),
                    NewBillLine(model = "SPLIT", qty = 1.0, rate = 1180.0, cost = 1000.0, serial = "350600000000303", gstRate = 28.0)
                )
            ))
            val now = System.currentTimeMillis()
            val r = Reports.month(db, Reports.monthStart(now), Reports.monthEnd(now))
            assertEquals(2, r.rates.size, "a bill with two rates lands in two buckets")
            assertEquals(18.0, r.rates[0].rate)
            assertEquals(28.0, r.rates[1].rate)
            assertEquals(100000L, r.rates[0].taxablePaise, "1180 at 18% is 1000 taxable")
            assertEquals(18000L, r.rates[0].taxPaise)
        } finally { db.close() }
    }

    @Test fun anExpenseReducesTheNet() {
        val db = open()
        try {
            sell(db, "350600000000301", "PHONE", 11800.0)
            val now = System.currentTimeMillis()
            Reports.addExpense(db, "shop rent", 5000.0)
            val r = Reports.month(db, Reports.monthStart(now), Reports.monthEnd(now))
            assertEquals(500000L, r.expensePaise)
            assertEquals(r.profitPaise - 500000L, r.netPaise)
        } finally { db.close() }
    }

    @Test fun aCancelledBillIsNotInTheMonth() {
        val db = open()
        try {
            sell(db, "350600000000301", "PHONE", 11800.0)
            val inv = sell(db, "350600000000302", "PHONE", 5900.0)
            Billing.cancel(db, inv, "returned")
            val now = System.currentTimeMillis()
            val r = Reports.month(db, Reports.monthStart(now), Reports.monthEnd(now))
            assertEquals(1, r.bills)
            assertEquals(1180000L, r.salesPaise)
        } finally { db.close() }
    }

    @Test fun theTrendCoversSixMonthsOldestFirst() {
        val db = open()
        try {
            sell(db, "350600000000301", "PHONE", 11800.0)
            val t = Reports.trend(db, 6)
            assertEquals(6, t.size)
            assertEquals(1180000L, t.last().second, "this month is the last column")
            assertEquals(0L, t.first().second, "five months ago is empty")
        } finally { db.close() }
    }

    @Test fun theCsvHasAHeaderAndOneRowPerBill() {
        val db = open()
        try {
            sell(db, "350600000000301", "PHONE", 11800.0)
            val now = System.currentTimeMillis()
            val csv = Reports.csv(db, Reports.monthStart(now), Reports.monthEnd(now))
            val lines = csv.trim().lines()
            assertEquals(2, lines.size, "header plus one bill")
            assertTrue(lines[0].startsWith("Invoice,Date,Buyer"))
            assertTrue(lines[1].contains("11800.00"), "the total is in rupees: " + lines[1])
        } finally { db.close() }
    }

    @Test fun anExpenseNeedsANoteAndAnAmount() {
        val db = open()
        try {
            var threw = false
            try { Reports.addExpense(db, "", 100.0) } catch (e: Exception) { threw = true }
            assertTrue(threw)
            threw = false
            try { Reports.addExpense(db, "rent", 0.0) } catch (e: Exception) { threw = true }
            assertTrue(threw)
        } finally { db.close() }
    }
}
