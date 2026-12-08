package com.swamendu.cckhata.data

import java.io.File
import java.util.Calendar
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** PP-3.2: a distributor invoice arrives as one document and many units. */
class PurchaseTest {

    private val file: File = File.createTempFile("cckhata-grn", ".db")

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

    private fun twoHandsets() = GrnDraft(
        distributor = "Sri Mobiles", invoiceNo = "SM/2026/0912", branch = "S01",
        lines = listOf(GrnLine(
            model = "REDMI NOTE 15", qty = 2.0, costRupees = 12000.0, gstRate = 18.0,
            category = "mobile", serials = "350600000000310\n350600000000311"
        ))
    )

    @Test fun aDistributorInvoiceBecomesTwoUnits() {
        val db = seeded()
        try {
            val r = Purchase.receive(db, twoHandsets())
            assertEquals(2, r.units)
            assertEquals(2400000L, r.totalPaise, "two handsets at 12,000 is 24,000 rupees in paise")

            val units = Stock.units(db)
            assertEquals(2, units.size)
            assertTrue(units.all { it.status == "IN_STOCK" })
            assertEquals(listOf("350600000000310", "350600000000311"), units.map { it.serial }.sorted())
        } finally { db.close() }
    }

    @Test fun whatWasReceivedCanThenBeBilled() {
        val db = seeded()
        try {
            Purchase.receive(db, twoHandsets())
            val saved = Billing.saveBill(db, "S01", NewBill(
                lines = listOf(NewBillLine(model = "REDMI NOTE 15", qty = 1.0, rate = 15999.0,
                    serial = "350600000000310"))
            ), at(2026, 12, 8))
            assertEquals("S01/2627/00001", saved.inv)

            val sold = Stock.units(db).first { it.serial == "350600000000310" }
            assertEquals("SOLD", sold.status)
            val stillHere = Stock.units(db).first { it.serial == "350600000000311" }
            assertEquals("IN_STOCK", stillHere.status, "the other handset is untouched")
        } finally { db.close() }
    }

    @Test fun aSerialCountThatDoesNotMatchTheQuantityIsRefused() {
        val db = seeded()
        try {
            val bad = twoHandsets().copy(lines = listOf(
                GrnLine(model = "REDMI NOTE 15", qty = 3.0, costRupees = 12000.0,
                    serials = "350600000000310\n350600000000311")
            ))
            var threw = false
            try { Purchase.receive(db, bad) } catch (e: Exception) { threw = true }
            assertTrue(threw, "three units with two serials is not a receipt")
            assertEquals(0, Stock.units(db).size, "and nothing is written")
        } finally { db.close() }
    }

    @Test fun theSameDistributorInvoiceCannotBeReceivedTwice() {
        val db = seeded()
        try {
            Purchase.receive(db, twoHandsets())
            var threw = false
            try { Purchase.receive(db, twoHandsets()) } catch (e: Exception) { threw = true }
            assertTrue(threw, "the same invoice number from the same distributor is a duplicate")
            assertEquals(2, Stock.units(db).size, "and the first receipt stands")
        } finally { db.close() }
    }

    @Test fun aDuplicateSerialInsideOneReceiptIsRefused() {
        val db = seeded()
        try {
            val bad = twoHandsets().copy(lines = listOf(
                GrnLine(model = "REDMI NOTE 15", qty = 2.0, costRupees = 12000.0,
                    serials = "350600000000310 350600000000310")
            ))
            var threw = false
            try { Purchase.receive(db, bad) } catch (e: Exception) { threw = true }
            assertTrue(threw, "the same IMEI twice in one receipt is a data entry error")
        } finally { db.close() }
    }

    @Test fun anAccessoryLineNeedsNoSerials() {
        val db = seeded()
        try {
            val r = Purchase.receive(db, GrnDraft(
                distributor = "Sri Mobiles", invoiceNo = "SM/2026/0913", branch = "S01",
                lines = listOf(GrnLine(model = "SCREEN GUARD", qty = 10.0, costRupees = 50.0, category = "accessories"))
            ))
            assertEquals(10, r.units)
            assertEquals(50000L, r.totalPaise, "ten at fifty rupees is 500 rupees in paise")
        } finally { db.close() }
    }

    @Test fun aReceiptWithNoLinesIsRefused() {
        val db = seeded()
        try {
            var threw = false
            try { Purchase.receive(db, GrnDraft(distributor = "X", invoiceNo = "1", branch = "S01")) }
            catch (e: Exception) { threw = true }
            assertTrue(threw)
        } finally { db.close() }
    }
}
