package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WarrantyTest {

    private val file: File = File.createTempFile("cckhata-warranty", ".db")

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
            lines = listOf(GrnLine(model = "GALAXY A57", qty = 2.0, costRupees = 11800.0,
                serials = "350600000000301\n350600000000302"))))
        return db
    }

    @Test fun aDefectiveUnitLeavesTheShelfButKeepsItsRecord() {
        val db = open()
        try {
            assertEquals(2, StockReport.summary(db).units)
            Warranty.claim(db, outSerial = "350600000000301", outModel = "GALAXY A57",
                brand = "SAMSUNG", customerName = "Ramesh", claimNo = "WN-1")
            assertEquals(1, StockReport.summary(db).units, "the defective unit is off the shelf")
            val row = db.query("SELECT status FROM units WHERE serial1 = '350600000000301'").firstOrNull()
            assertEquals("WARRANTY", row?.get("status"), "but it is never erased")
            assertEquals(1, Warranty.returnedCount(db))
        } finally { db.close() }
    }

    @Test fun theReplacementJoinsTheShelfWithNoBill() {
        val db = open()
        try {
            Warranty.claim(db, outSerial = "350600000000301", outModel = "GALAXY A57",
                inSerial = "350600000000999", claimNo = "WN-1")
            assertEquals(2, StockReport.summary(db).units, "one out, one in")
            val rep = db.query("SELECT status, cost FROM units WHERE serial1 = '350600000000999'").firstOrNull()
            assertEquals("IN_STOCK", rep?.get("status"))
            assertEquals(1180000L, (rep?.get("cost") as? Number)?.toLong(), "carried at the same cost")
            assertEquals(0, (db.query("SELECT COUNT(*) AS n FROM bills").firstOrNull()?.get("n") as? Number)?.toInt(),
                "a replacement raises no bill - no revenue, no tax")
        } finally { db.close() }
    }

    @Test fun theClaimIsRecordedInFull() {
        val db = open()
        try {
            Warranty.claim(db, outSerial = "350600000000301", outModel = "GALAXY A57",
                inSerial = "350600000000999", inModel = "GALAXY A57", brand = "SAMSUNG",
                customerName = "Ramesh", customerPhone = "9820000001", claimNo = "WN-1", note = "no display")
            val c = Warranty.list(db).first()
            assertEquals("350600000000301", c.outSerial)
            assertEquals("350600000000999", c.inSerial)
            assertEquals("Ramesh", c.customerName)
            assertEquals("WN-1", c.claimNo)
            assertTrue(c.replenished)
        } finally { db.close() }
    }

    @Test fun aClaimWithoutAReplacementIsStillAClaim() {
        val db = open()
        try {
            Warranty.claim(db, outSerial = "350600000000301", claimNo = "WN-2")
            val c = Warranty.list(db).first()
            assertFalse(c.replenished, "the unit went back, nothing came yet")
            assertEquals(1, StockReport.summary(db).units)
        } finally { db.close() }
    }

    @Test fun theReplacementCannotBeTheDefectiveUnit() {
        val db = open()
        try {
            var threw = false
            try {
                Warranty.claim(db, outSerial = "350600000000301", inSerial = "350600000000301")
            } catch (e: Exception) { threw = true }
            assertTrue(threw, "a unit cannot replace itself")
        } finally { db.close() }
    }

    @Test fun aReplacementSerialAlreadyInStockIsRefused() {
        val db = open()
        try {
            var threw = false
            try {
                Warranty.claim(db, outSerial = "350600000000301", inSerial = "350600000000302")
            } catch (e: Exception) { threw = true }
            assertTrue(threw, "that serial is already on the shelf")
        } finally { db.close() }
    }

    @Test fun aClaimNeedsTheDefectiveSerial() {
        val db = open()
        try {
            var threw = false
            try { Warranty.claim(db, outSerial = "  ") } catch (e: Exception) { threw = true }
            assertTrue(threw)
        } finally { db.close() }
    }
}
