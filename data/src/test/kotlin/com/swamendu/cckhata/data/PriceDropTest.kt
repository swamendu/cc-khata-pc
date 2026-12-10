package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PriceDropTest {

    private val file: File = File.createTempFile("cckhata-drop", ".db")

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
        return db
    }

    private fun stock(db: Db, n: Int) {
        for (i in 0 until n) {
            db.update("INSERT INTO units(sku,serial1,cost,dateIn,status,billMs,branch,mrp,qty) VALUES('A57',?,100,'01/12/2026','IN_STOCK',0,'S01',0,1)",
                "35060000000" + (300 + i))
        }
    }

    @Test fun theClaimIsOnTheUnitsStillHeld() {
        val db = open()
        try {
            stock(db, 4)
            PriceDrops.record(db, "A57", "GALAXY A57", oldDpRupees = 20000.0, newDpRupees = 19000.0,
                effectiveMs = 1_800_000_000_000L)
            val d = PriceDrops.list(db).first()
            assertEquals(4.0, d.heldUnits, "four on the shelf")
            assertEquals(400_000L, d.claimPaise, "a thousand rupees off, on four units")
            assertEquals(2000000L, d.oldDpPaise)
            assertEquals(1900000L, d.newDpPaise)
        } finally { db.close() }
    }

    @Test fun nothingHeldMeansNothingToClaim() {
        val db = open()
        try {
            PriceDrops.record(db, "A57", "GALAXY A57", 20000.0, 19000.0, 1_800_000_000_000L)
            assertEquals(0L, PriceDrops.list(db).first().claimPaise)
        } finally { db.close() }
    }

    @Test fun aRiseIsNotAClaim() {
        val db = open()
        try {
            stock(db, 3)
            PriceDrops.record(db, "A57", "GALAXY A57", 19000.0, 20000.0, 1_800_000_000_000L)
            assertEquals(0L, PriceDrops.list(db).first().claimPaise, "a price rise is simply a new price")
        } finally { db.close() }
    }

    @Test fun soldUnitsAreNotHeld() {
        val db = open()
        try {
            stock(db, 3)
            db.update("UPDATE units SET status = 'SOLD' WHERE serial1 = '35060000000300'")
            assertEquals(2.0, PriceDrops.heldUnits(db, "A57"), "a sold unit is not stock")
        } finally { db.close() }
    }

    @Test fun theTotalClaimAddsUp() {
        val db = open()
        try {
            stock(db, 2)
            PriceDrops.record(db, "A57", "GALAXY A57", 20000.0, 19000.0, 1_800_000_000_000L)
            PriceDrops.record(db, "A57", "GALAXY A57", 19000.0, 18500.0, 1_800_100_000_000L)
            assertEquals(200_000L + 100_000L, PriceDrops.totalClaimPaise(db))
        } finally { db.close() }
    }

    @Test fun aDropNeedsAModel() {
        val db = open()
        try {
            var threw = false
            try { PriceDrops.record(db, "  ", "X", 100.0, 90.0, 0L) } catch (e: Exception) { threw = true }
            assertTrue(threw)
        } finally { db.close() }
    }
}
