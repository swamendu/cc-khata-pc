package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StockAdjustTest {

    private val file: File = File.createTempFile("cckhata-adjust", ".db")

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
        Master.addModel(db, "BOAT", "accessories", "SCREEN GUARD", hsn = "39269099")
        Purchase.receive(db, GrnDraft(distributor = "D", invoiceNo = "1", branch = "S01",
            lines = listOf(
                GrnLine(model = "GALAXY A57", qty = 2.0, costRupees = 11800.0, serials = "350600000000301\n350600000000302"),
                GrnLine(model = "SCREEN GUARD", qty = 5.0, costRupees = 60.0,
                    category = "accessories", hsn = "39269099", serials = "")
            )))
        return db
    }

    @Test fun aReasonIsMandatory() {
        val db = open()
        try {
            var threw = false
            try { StockAdjust.apply(db, "GALAXY A57", -1, "  ") } catch (e: Exception) { threw = true }
            assertTrue(threw, "a silent correction is how a stock file rots")
            assertEquals(7, StockReport.summary(db).units, "two handsets and five counted accessories")
        } finally { db.close() }
    }

    @Test fun aCountCannotGoBelowZero() {
        val db = open()
        try {
            var threw = false
            try { StockAdjust.apply(db, "GALAXY A57", -5, "Damage") } catch (e: Exception) { threw = true }
            assertTrue(threw, "only two are in stock")
        } finally { db.close() }
    }

    @Test fun takingOneAwayKeepsTheSerialHistory() {
        val db = open()
        try {
            StockAdjust.apply(db, "GALAXY A57", -1, "Damage", who = "Ramesh")
            val s = StockReport.summary(db)
            assertEquals(6, s.units, "one of seven left the shelf")
            // the handset is not erased: its serial still exists, marked out
            val row = db.query("SELECT status FROM units WHERE serial1 = '350600000000302'").firstOrNull()
            assertEquals("ADJUSTED", row?.get("status"), "a serialised unit is marked, never deleted")
        } finally { db.close() }
    }

    @Test fun anAccessoryRowIsRemoved() {
        val db = open()
        try {
            StockAdjust.apply(db, "SCREEN GUARD", -2, "Count error")
            val left = db.query("SELECT IFNULL(SUM(qty),0) AS n FROM units WHERE UPPER(sku)='SCREEN GUARD' AND status='IN_STOCK'")
                .firstOrNull()?.get("n") as? Number
            assertEquals(3, left?.toInt(), "five counted, two taken away")
        } finally { db.close() }
    }

    @Test fun addingAUnitIsRecordedAndCounted() {
        val db = open()
        try {
            StockAdjust.apply(db, "GALAXY A57", 1, "Sample / demo", who = "Ramesh")
            assertEquals(8, StockReport.summary(db).units)
            val h = StockAdjust.history(db).first()
            assertEquals(1, h.delta)
            assertEquals("Sample / demo", h.reason)
            assertEquals("Ramesh", h.by, "who did it is part of the record")
        } finally { db.close() }
    }

    @Test fun anAdjustedUnitLeavesTheShelfValue() {
        val db = open()
        try {
            val before = StockReport.summary(db).costPaise
            StockAdjust.apply(db, "GALAXY A57", -1, "Damage")
            val after = StockReport.summary(db).costPaise
            assertEquals(before - 1180000L, after, "the value falls by the cost of the unit")
        } finally { db.close() }
    }

    @Test fun theReasonListIsTheOneTheShopUses() {
        assertEquals(listOf("Damage", "Count error", "Returned to distributor", "Sample / demo", "Other"),
            StockAdjust.REASONS)
    }
}
