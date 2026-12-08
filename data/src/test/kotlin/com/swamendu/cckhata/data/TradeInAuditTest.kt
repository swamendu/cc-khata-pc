package com.swamendu.cckhata.data

import java.io.File
import java.util.Calendar
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** PP-3.4: a phone taken in trade, and a count that tells the truth about the shelf. */
class TradeInAuditTest {

    private val file: File = File.createTempFile("cckhata-tradein", ".db")

    @AfterTest fun cleanUp() {
        file.delete()
        File(file.absolutePath + "-wal").delete()
        File(file.absolutePath + "-shm").delete()
    }

    private fun seeded(): Db {
        val db = Db.open(file.absolutePath)
        Schema.create(db)
        Schema.migrateToPaise(db)
        db.update("INSERT INTO branches(code,name,state,series,nextSerial,gstin) VALUES('S01','Mobile Mania','21','S01',1,'21ABCDE1234F1Z5')")
        return db
    }

    private fun at(y: Int, m: Int, d: Int): Long =
        Calendar.getInstance().apply { clear(); set(y, m - 1, d, 12, 0, 0) }.timeInMillis

    @Test fun aTradeInEntersStockAsSecondHand() {
        val db = seeded()
        try {
            TradeIn.record(db, "GALAXY A32", "356789012345678", 8000.0, "Used",
                "Ramesh", "9820000001", "S01", at(2026, 12, 8))

            val u = Stock.units(db).first()
            assertEquals("356789012345678", u.serial, "the IMEI is carried, so the resale can be linked")
            assertEquals(800000L, u.costPaise, "its cost is the buyback, not a purchase price")
            assertEquals("IN_STOCK", u.status)
            assertEquals("Second-hand", db.query("SELECT cls FROM units").first()["cls"],
                "it must be marked second-hand, or it looks like a taxed purchase that never happened")
        } finally { db.close() }
    }

    @Test fun aTradeInCanThenBeSold() {
        val db = seeded()
        try {
            TradeIn.record(db, "GALAXY A32", "356789012345678", 8000.0, "Used", "Ramesh", "9820000001", "S01", at(2026, 12, 8))
            val saved = Billing.saveBill(db, "S01", NewBill(
                lines = listOf(NewBillLine(model = "GALAXY A32", qty = 1.0, rate = 9770.0,
                    cost = 8000.0, serial = "356789012345678"))
            ), at(2026, 12, 8))
            assertEquals("S01/2627/00001", saved.inv)
            assertEquals("SOLD", Stock.units(db).first().status)
        } finally { db.close() }
    }

    @Test fun aTradeInNeedsAnImei() {
        val db = seeded()
        try {
            var threw = false
            try { TradeIn.record(db, "GALAXY A32", "", 8000.0, "Used", "R", "9", "S01") }
            catch (e: Exception) { threw = true }
            assertTrue(threw, "a phone without an IMEI cannot be tracked or resold")
        } finally { db.close() }
    }

    @Test fun anAuditRecordsTheVariance() {
        val db = seeded()
        try {
            Purchase.receive(db, GrnDraft(distributor = "Sri", invoiceNo = "A1", branch = "S01",
                lines = listOf(GrnLine(model = "REDMI", qty = 3.0, costRupees = 10000.0,
                    serials = "350600000000301 350600000000302 350600000000303"))))

            val auditId = Audit.start(db, "S01", "Auditor", "month end", at(2026, 12, 8))
            Audit.addLine(db, auditId, "REDMI", 2.0, "S01")

            val line = Audit.lines(db, auditId).first()
            assertEquals(3.0, line.bookQty, "three on the shelf according to the books")
            assertEquals(2.0, line.countedQty, "two actually counted")
            assertEquals(-1.0, line.variance, "one is missing and the audit says so")
        } finally { db.close() }
    }

    @Test fun aSoldUnitIsNotCountedInTheBooks() {
        val db = seeded()
        try {
            Purchase.receive(db, GrnDraft(distributor = "Sri", invoiceNo = "A2", branch = "S01",
                lines = listOf(GrnLine(model = "REDMI", qty = 2.0, costRupees = 10000.0,
                    serials = "350600000000401 350600000000402"))))
            Billing.saveBill(db, "S01", NewBill(lines = listOf(
                NewBillLine(model = "REDMI", qty = 1.0, rate = 12000.0, serial = "350600000000401")
            )), at(2026, 12, 8))

            val auditId = Audit.start(db, "S01", "Auditor", "", at(2026, 12, 8))
            Audit.addLine(db, auditId, "REDMI", 1.0, "S01")
            assertEquals(1.0, Audit.lines(db, auditId).first().bookQty,
                "the sold handset is no longer on the shelf")
        } finally { db.close() }
    }
}
