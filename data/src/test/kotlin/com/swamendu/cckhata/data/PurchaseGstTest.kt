package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A challan carries its GST.
 *
 * The cost a shop types on a challan is what it paid the distributor - tax included. Until now the
 * whole of it was stored as "taxable" and the tax column was a hard zero, so the book held no input
 * credit and the annual return's section 10 was empty. This holds the split.
 */
class PurchaseGstTest {

    private val file: File = File.createTempFile("cckhata-pgst", ".db")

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
        Master.addModel(db, "SAMSUNG", "mobile", "GALAXY", hsn = "85171300")
        return db
    }

    private fun receive(db: Db, cost: Double, rate: Double, qty: Double = 1.0) {
        val serials = (1..qty.toInt()).joinToString("\n") { "35060000000" + (100 + it) }
        Purchase.receive(db, GrnDraft(distributor = "Mobiworld", invoiceNo = "G1", branch = "S01",
            lines = listOf(GrnLine(model = "GALAXY", qty = qty, costRupees = cost,
                gstRate = rate, hsn = "85171300", serials = serials))))
    }

    private fun row(db: Db) = db.query("SELECT taxable, gst, total FROM grn").first()

    @Test fun aTaxInclusiveCostIsSplitIntoGoodsAndTax() {
        val db = open()
        try {
            receive(db, cost = 11800.0, rate = 18.0)
            val r = row(db)
            assertEquals(1_180_000L, (r["total"] as Number).toLong())
            assertEquals(1_000_000L, (r["taxable"] as Number).toLong(), "10,000 of goods")
            assertEquals(180_000L, (r["gst"] as Number).toLong(), "1,800 of tax")
        } finally { db.close() }
    }

    @Test fun theTwoHalvesAlwaysAddUpToTheTotal() {
        val db = open()
        try {
            receive(db, cost = 999.0, rate = 12.0)
            val r = row(db)
            val taxable = (r["taxable"] as Number).toLong()
            val gst = (r["gst"] as Number).toLong()
            assertEquals((r["total"] as Number).toLong(), taxable + gst, "not a paisa lost in the split")
        } finally { db.close() }
    }

    @Test fun aRateOfZeroIsAllGoods() {
        val db = open()
        try {
            receive(db, cost = 5000.0, rate = 0.0)
            val r = row(db)
            assertEquals(500_000L, (r["taxable"] as Number).toLong())
            assertEquals(0L, (r["gst"] as Number).toLong())
        } finally { db.close() }
    }

    @Test fun eachLineIsSplitAtItsOwnRate() {
        val db = open()
        try {
            Purchase.receive(db, GrnDraft(distributor = "Mobiworld", invoiceNo = "G2", branch = "S01",
                lines = listOf(
                    GrnLine(model = "GALAXY", qty = 1.0, costRupees = 11800.0, gstRate = 18.0,
                        hsn = "85171300", serials = "350600000000301"),
                    GrnLine(model = "GALAXY", qty = 1.0, costRupees = 10500.0, gstRate = 5.0,
                        hsn = "85171300", serials = "350600000000302")
                )))
            val r = row(db)
            val taxable = (r["taxable"] as Number).toLong()
            val gst = (r["gst"] as Number).toLong()
            assertEquals((r["total"] as Number).toLong(), taxable + gst)
            // 10,000 + 10,000 of goods, 1,800 + 500 of tax
            assertEquals(2_000_000L, taxable)
            assertEquals(230_000L, gst)
        } finally { db.close() }
    }

    @Test fun thePayableIsStillTheWholeChallan() {
        val db = open()
        try {
            receive(db, cost = 11800.0, rate = 18.0)
            val owed = Payables.outstanding(db).first { it.distributor == "Mobiworld" }
            assertEquals(1_180_000L, owed.billedPaise, "the shop owes what it was invoiced, tax included")
        } finally { db.close() }
    }
}
