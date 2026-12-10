package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The shelf must always tell the truth: a unit is in hand, sold, sent for warranty, adjusted away
 * or returned - never two of those, and never counted when it should not be.
 */
class StockInvariantTest {

    private val file: File = File.createTempFile("cckhata-inv", ".db")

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
            lines = listOf(GrnLine(model = "GALAXY A57", qty = 4.0, costRupees = 11800.0,
                hsn = "85171300",
                serials = "350600000000301\n350600000000302\n350600000000303\n350600000000304"))))
        return db
    }

    private fun inHand(db: Db) = StockReport.summary(db).units
    private fun status(db: Db, serial: String) =
        db.query("SELECT status FROM units WHERE serial1 = ?", serial).firstOrNull()?.get("status") as? String

    @Test fun everyWayAUnitCanLeaveTheShelfIsCountedOnce() {
        val db = open()
        try {
            assertEquals(4, inHand(db))

            // sold
            Billing.saveBill(db, "S01", NewBill(
                buyerName = "R", buyerState = "21", buyerAddr1 = "A", cash = 11800.0,
                lines = listOf(NewBillLine(model = "GALAXY A57", qty = 1.0, rate = 11800.0, cost = 10000.0,
                    serial = "350600000000301", brand = "SAMSUNG", hsn = "85171300"))))
            assertEquals(3, inHand(db), "a sale takes one")

            // warranty
            Warranty.claim(db, outSerial = "350600000000302", outModel = "GALAXY A57")
            assertEquals(2, inHand(db), "a warranty unit is not stock")

            // returned to the distributor
            DebitNotes.issue(db, "D", "GALAXY A57", "350600000000303",
                qty = 1, taxableRupees = 10000.0, gstRupees = 1800.0, reason = "dead")
            assertEquals(1, inHand(db), "a returned unit is not stock")

            // adjusted away
            StockAdjust.apply(db, "GALAXY A57", -1, "Damage")
            assertEquals(0, inHand(db), "an adjusted unit is not stock")

            // and none of them was erased
            assertEquals("SOLD", status(db, "350600000000301"))
            assertEquals("WARRANTY", status(db, "350600000000302"))
            assertEquals("RETURNED", status(db, "350600000000303"))
            assertEquals(4, (db.query("SELECT COUNT(*) AS n FROM units").first()["n"] as Number).toInt(),
                "every unit still has its row")
        } finally { db.close() }
    }

    @Test fun aSoldUnitCannotBeSoldAgain() {
        val db = open()
        try {
            val bill = NewBill(
                buyerName = "R", buyerState = "21", buyerAddr1 = "A", cash = 11800.0,
                lines = listOf(NewBillLine(model = "GALAXY A57", qty = 1.0, rate = 11800.0, cost = 10000.0,
                    serial = "350600000000301", brand = "SAMSUNG", hsn = "85171300")))
            Billing.saveBill(db, "S01", bill)
            var threw = false
            try { Billing.saveBill(db, "S01", bill) } catch (e: Exception) { threw = true }
            assertTrue(threw, "the same serial cannot go out twice")
            assertEquals(3, inHand(db))
        } finally { db.close() }
    }

    @Test fun theStockValueNeverCountsAUnitThatHasLeft() {
        val db = open()
        try {
            val before = StockReport.summary(db).costPaise
            Billing.saveBill(db, "S01", NewBill(
                buyerName = "R", buyerState = "21", buyerAddr1 = "A", cash = 11800.0,
                lines = listOf(NewBillLine(model = "GALAXY A57", qty = 1.0, rate = 11800.0, cost = 11800.0,
                    serial = "350600000000301", brand = "SAMSUNG", hsn = "85171300"))))
            val after = StockReport.summary(db).costPaise
            assertEquals(before - 1_180_000L, after, "one unit's cost left with it")
        } finally { db.close() }
    }

    @Test fun aCountedLineNeverGoesNegative() {
        val db = open()
        try {
            Master.addModel(db, "BOAT", "accessories", "SCREEN GUARD", hsn = "39269099")
            Purchase.receive(db, GrnDraft(distributor = "D", invoiceNo = "2", branch = "S01",
                lines = listOf(GrnLine(model = "SCREEN GUARD", qty = 10.0, costRupees = 60.0,
                    category = "accessories", hsn = "39269099", serials = ""))))
            val units = inHand(db)
            assertTrue(units >= 10, "ten guards arrived")
            // selling more than there are must be refused, not silently allowed
            var threw = false
            try {
                Billing.saveBill(db, "S01", NewBill(
                    buyerName = "R", buyerState = "21", buyerAddr1 = "A", cash = 100.0,
                    lines = listOf(NewBillLine(model = "SCREEN GUARD", qty = 99.0, rate = 10.0, cost = 6.0,
                        brand = "BOAT", hsn = "39269099", category = "accessories"))))
            } catch (e: Exception) { threw = true }
            assertTrue(threw, "there are not 99 guards on the shelf")
            assertEquals(units, inHand(db), "and nothing left the shelf")
        } finally { db.close() }
    }
}
