package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PurchasesTest {

    private val file: File = File.createTempFile("cckhata-purchases", ".db")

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

    @Test fun aPurchaseWithoutAChallanPutsStockOnTheShelf() {
        val db = open()
        try {
            Purchases.save(db, PurchaseDraft(distributor = "Om Traders", invoiceNo = "OT/11", branch = "S01",
                lines = listOf(PurchaseLineDraft(model = "REDMI NOTE 15", brand = "REDMI",
                    category = "mobile", hsn = "85171300", qty = 1, costRupees = 11800.0,
                    serials = "350600000000401"))))
            assertEquals(1, StockReport.summary(db).units)
            assertEquals(1180000L, StockReport.summary(db).costPaise)
        } finally { db.close() }
    }

    @Test fun theCostIsSplitIntoValueAndTax() {
        val db = open()
        try {
            val ms = Purchases.save(db, PurchaseDraft(distributor = "Om Traders", branch = "S01",
                lines = listOf(PurchaseLineDraft(model = "X", qty = 1, costRupees = 11800.0,
                    serials = "350600000000401"))))
            val p = Purchases.recent(db).first()
            assertEquals(ms, p.ms)
            assertEquals(1000000L, p.taxablePaise, "11,800 paid including 18% is 10,000 of value")
            assertEquals(180000L, p.gstPaise)
            assertEquals(1180000L, p.totalPaise)
        } finally { db.close() }
    }

    @Test fun aCountedLinePostsItsQuantity() {
        val db = open()
        try {
            Purchases.save(db, PurchaseDraft(distributor = "Om Traders", branch = "S01",
                lines = listOf(PurchaseLineDraft(model = "SCREEN GUARD", category = "accessories",
                    qty = 10, costRupees = 60.0, serials = ""))))
            assertEquals(10, StockReport.summary(db).units, "ten guards, not one row")
        } finally { db.close() }
    }

    @Test fun aSerialisedLineNeedsASerialForEveryUnit() {
        val db = open()
        try {
            var threw = false
            try {
                Purchases.save(db, PurchaseDraft(distributor = "Om Traders", branch = "S01",
                    lines = listOf(PurchaseLineDraft(model = "PHONE", qty = 2, costRupees = 100.0,
                        serials = "350600000000401"))))
            } catch (e: Exception) { threw = true }
            assertTrue(threw, "two units need two serials")
        } finally { db.close() }
    }

    @Test fun theSameSerialCannotBeBoughtTwice() {
        val db = open()
        try {
            Purchases.save(db, PurchaseDraft(distributor = "Om Traders", branch = "S01",
                lines = listOf(PurchaseLineDraft(model = "PHONE", qty = 1, costRupees = 100.0,
                    serials = "350600000000401"))))
            var threw = false
            try {
                Purchases.save(db, PurchaseDraft(distributor = "Other", branch = "S01",
                    lines = listOf(PurchaseLineDraft(model = "PHONE", qty = 1, costRupees = 100.0,
                        serials = "350600000000401"))))
            } catch (e: Exception) { threw = true }
            assertTrue(threw, "a serial already in stock cannot arrive again")
        } finally { db.close() }
    }

    @Test fun theLinesComeBackWithThePurchase() {
        val db = open()
        try {
            val ms = Purchases.save(db, PurchaseDraft(distributor = "Om Traders", branch = "S01",
                lines = listOf(
                    PurchaseLineDraft(model = "PHONE", qty = 1, costRupees = 100.0, serials = "350600000000401"),
                    PurchaseLineDraft(model = "GUARD", category = "accessories", qty = 3, costRupees = 60.0)
                )))
            val lines = Purchases.lines(db, ms)
            assertEquals(2, lines.size)
            assertEquals("PHONE", lines[0].model)
            assertEquals(3, lines[1].qty)
            assertEquals(60.0, lines[1].costRupees)
        } finally { db.close() }
    }

    @Test fun aPurchaseNeedsADistributorAndALine() {
        val db = open()
        try {
            var threw = false
            try { Purchases.save(db, PurchaseDraft(distributor = "  ")) } catch (e: Exception) { threw = true }
            assertTrue(threw)
            threw = false
            try { Purchases.save(db, PurchaseDraft(distributor = "X", lines = emptyList())) } catch (e: Exception) { threw = true }
            assertTrue(threw)
        } finally { db.close() }
    }
}
