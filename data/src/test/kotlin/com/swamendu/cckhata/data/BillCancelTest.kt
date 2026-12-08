package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BillCancelTest {

    private val file: File = File.createTempFile("cckhata-cancel", ".db")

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
            lines = listOf(GrnLine(model = "PHONE", qty = 1.0, costRupees = 10000.0, serials = "350600000000301"))))
        return db
    }

    private fun sell(db: Db): String = Billing.saveBill(db, "S01", NewBill(
        buyerName = "Ramesh", buyerPhone = "9820000001", cash = 11800.0,
        lines = listOf(NewBillLine(model = "PHONE", qty = 1.0, rate = 11800.0,
            cost = 10000.0, serial = "350600000000301", brand = "B"))
    )).inv

    @Test fun aBillReadsBackExactlyAsSaved() {
        val db = open()
        try {
            val inv = sell(db)
            val d = BillView.byInv(db, inv)
            assertEquals("Ramesh", d?.buyer)
            assertEquals("9820000001", d?.phone)
            assertEquals(1180000L, d?.totalPaise)
            assertEquals(1, d?.lines?.size)
            assertEquals("350600000000301", d?.lines?.first()?.serial, "the serial comes back with the line")
            assertEquals(1180000L, d?.lines?.first()?.ratePaise)
            assertEquals(false, d?.cancelled)
        } finally { db.close() }
    }

    @Test fun cancellingReturnsTheStockAndRecordsTheReason() {
        val db = open()
        try {
            val inv = sell(db)
            assertEquals("SOLD", Serials.find(db, "350600000000301")?.status)
            Billing.cancel(db, inv, "customer changed mind")
            val d = BillView.byInv(db, inv)
            assertEquals(true, d?.cancelled)
            assertEquals("customer changed mind", d?.cancelReason)
            assertEquals("IN_STOCK", Serials.find(db, "350600000000301")?.status,
                "the handset goes back on the shelf")
            assertEquals(0L, Serials.find(db, "350600000000301")?.billMs)
        } finally { db.close() }
    }

    @Test fun aCancelledBillIsNotASale() {
        val db = open()
        try {
            val inv = sell(db)
            Billing.cancel(db, inv, "wrong item")
            assertEquals(0, SalesReport.summary(db, 0L, System.currentTimeMillis() + 86_400_000L).bills)
        } finally { db.close() }
    }

    @Test fun theNumberStaysSpentAndIsNeverReused() {
        val db = open()
        try {
            val inv = sell(db)
            Billing.cancel(db, inv, "wrong item")
            Purchase.receive(db, GrnDraft(distributor = "D", invoiceNo = "2", branch = "S01",
                lines = listOf(GrnLine(model = "PHONE", qty = 1.0, costRupees = 10000.0, serials = "350600000000302"))))
            val next = Billing.saveBill(db, "S01", NewBill(cash = 11800.0,
                lines = listOf(NewBillLine(model = "PHONE", qty = 1.0, rate = 11800.0,
                    cost = 10000.0, serial = "350600000000302", brand = "B")))).inv
            assertTrue(next != inv, "a voided number is never reissued")
            assertEquals("S01/2627/00002", next)
        } finally { db.close() }
    }

    @Test fun cancellingTwiceIsRefused() {
        val db = open()
        try {
            val inv = sell(db)
            Billing.cancel(db, inv, "first")
            var threw = false
            try { Billing.cancel(db, inv, "second") } catch (e: Exception) { threw = true }
            assertTrue(threw, "a cancelled bill cannot be cancelled again")
        } finally { db.close() }
    }

    @Test fun aCancellationNeedsAReason() {
        val db = open()
        try {
            val inv = sell(db)
            var threw = false
            try { Billing.cancel(db, inv, "   ") } catch (e: Exception) { threw = true }
            assertTrue(threw, "the reason is the record")
            assertEquals(false, BillView.byInv(db, inv)?.cancelled)
        } finally { db.close() }
    }

    @Test fun anUnknownInvoiceIsNothing() {
        val db = open()
        try {
            assertNull(BillView.byInv(db, "S01/2627/99999"))
            var threw = false
            try { Billing.cancel(db, "S01/2627/99999", "x") } catch (e: Exception) { threw = true }
            assertTrue(threw)
        } finally { db.close() }
    }
}
