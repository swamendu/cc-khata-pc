package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FinanceTest {

    private val file: File = File.createTempFile("cckhata-finance", ".db")

    @AfterTest fun cleanUp() {
        file.delete()
        File(file.absolutePath + "-wal").delete()
        File(file.absolutePath + "-shm").delete()
    }

    private fun open(): Db {
        val db = Db.open(file.absolutePath)
        Schema.create(db)
        Schema.migrateToPaise(db)
        return db
    }

    @Test fun aFinancedSaleIsRecorded() {
        val db = open()
        try {
            Finance.record(db, "S01/2627/00001", buyer = "Ramesh", lender = "Bajaj",
                tenure = 9, financedRupees = 19500.0, disbursedRupees = 19500.0)
            val f = Finance.list(db).first()
            assertEquals("Bajaj", f.lender)
            assertEquals(1950000L, f.financedPaise, "stored in paise")
            assertEquals("PENDING", f.status)
            assertEquals(false, f.settled)
        } finally { db.close() }
    }

    @Test fun settlingShortLeavesACost() {
        val db = open()
        try {
            Finance.record(db, "S01/2627/00001", financedRupees = 19500.0)
            val ms = Finance.list(db).first().ms
            Finance.settle(db, ms, 19000.0)
            val f = Finance.list(db).first()
            assertEquals("SETTLED", f.status)
            assertEquals(1900000L, f.receivedPaise)
            assertEquals(50000L, f.subsidyPaise, "500 rupees short is the shop's cost")
        } finally { db.close() }
    }

    @Test fun settlingInFullCostsNothing() {
        val db = open()
        try {
            Finance.record(db, "S01/2627/00001", financedRupees = 19500.0)
            val ms = Finance.list(db).first().ms
            Finance.settle(db, ms, 19500.0)
            assertEquals(0L, Finance.list(db).first().subsidyPaise)
        } finally { db.close() }
    }

    @Test fun anUnsettledLineHasNoSubsidyYet() {
        val db = open()
        try {
            Finance.record(db, "S01/2627/00001", financedRupees = 19500.0)
            assertEquals(0L, Finance.list(db).first().subsidyPaise,
                "until the lender pays, there is no shortfall to count")
        } finally { db.close() }
    }

    @Test fun theSummaryAddsUp() {
        val db = open()
        try {
            Finance.record(db, "A", financedRupees = 10000.0)
            Finance.record(db, "B", financedRupees = 20000.0)
            assertEquals(2, Finance.list(db).size, "two lines saved together must both survive")
            val first = Finance.list(db).first { it.inv == "A" }
            Finance.settle(db, first.ms, 9500.0)
            val s = Finance.summary(db)
            assertEquals(2, s.count)
            assertEquals(3000000L, s.financedPaise)
            assertEquals(950000L, s.receivedPaise)
            assertEquals(50000L, s.subsidyPaise)
            assertEquals(2000000L, s.pendingPaise, "only the unsettled line is pending")
        } finally { db.close() }
    }

    @Test fun aFinanceLineNeedsAnInvoiceAndAnAmount() {
        val db = open()
        try {
            var threw = false
            try { Finance.record(db, "", financedRupees = 100.0) } catch (e: Exception) { threw = true }
            assertTrue(threw, "no invoice, no finance line")

            threw = false
            try { Finance.record(db, "A", financedRupees = 0.0) } catch (e: Exception) { threw = true }
            assertTrue(threw, "a zero loan is not a loan")
        } finally { db.close() }
    }

    @Test fun theMarginReadsTheSubsidy() {
        val db = open()
        try {
            Finance.record(db, "A", financedRupees = 19500.0)
            val ms = Finance.list(db).first().ms
            Finance.settle(db, ms, 19000.0)
            val m = marginTotals(db, 0L, ms + 86_400_000L)
            assertEquals(500.0, m.subsidy, 0.01, "the margin screen subtracts the shortfall")
        } finally { db.close() }
    }
}
