package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Putting the GST back on the challans written before it was ever stored.
 *
 * Every receipt before PP-16.3 was saved with `gst = 0` and its whole cost in `taxable`, so years of
 * purchases carried no input credit. This repair reads each old challan's own line rates and splits
 * it - and does nothing at all to a challan that already carries its tax.
 */
class ChallanGstRepairTest {

    private val root: File = File.createTempFile("cckhata-cgst", "").also { it.delete(); it.mkdirs() }

    @AfterTest fun cleanUp() { root.deleteRecursively() }

    private fun open(): Db {
        val db = Db.open(File(root, "shop.db").absolutePath)
        Schema.create(db)
        Schema.migrateToPaise(db)
        db.update("INSERT INTO branches(code,name,state,series,nextSerial,gstin) VALUES('S01','M','21','S01',1,'21X')")
        Master.addModel(db, "SAMSUNG", "mobile", "GALAXY", hsn = "85171300")
        return db
    }

    /** A challan in the old shape: the whole cost as taxable, no tax at all. */
    private fun oldChallan(db: Db, no: String, costRupees: Double, rate: Double) {
        val total = Math.round(costRupees * 100)
        db.update("INSERT INTO grn(no, distributor, date, docType, paperTotal, taxable, gst, total, status, branch) " +
            "VALUES(?, 'Mobiworld', '01/06/2026', 'INVOICE', ?, ?, 0, ?, 'OPEN', 'S01')",
            no, total, total, total)
        val id = (db.query("SELECT last_insert_rowid() AS id").first()["id"] as Number).toLong()
        db.update("INSERT INTO grn_lines(grnId, model, hsn, gstRate, units, price) VALUES(?, 'GALAXY', '85171300', ?, 1, ?)",
            id, rate, total)
    }

    @Test fun anOldChallanGetsItsTaxBack() {
        val db = open()
        try {
            oldChallan(db, "G1", 11800.0, 18.0)
            val before = db.query("SELECT taxable, gst FROM grn").first()
            assertEquals(1_180_000L, (before["taxable"] as Number).toLong(), "in the old shape, all taxable")
            assertEquals(0L, (before["gst"] as Number).toLong())

            val done = Repair.challanGst(db)
            assertEquals(1, done.changed)

            val after = db.query("SELECT taxable, gst, total FROM grn").first()
            val taxable = (after["taxable"] as Number).toLong()
            val gst = (after["gst"] as Number).toLong()
            assertEquals(1_000_000L, taxable)
            assertEquals(180_000L, gst)
            assertEquals((after["total"] as Number).toLong(), taxable + gst, "the two halves add back")
        } finally { db.close() }
    }

    @Test fun aChallanThatAlreadyCarriesTaxIsLeftAlone() {
        val db = open()
        try {
            Purchase.receive(db, GrnDraft(distributor = "Mobiworld", invoiceNo = "G9", branch = "S01",
                date = "01/06/2026",
                lines = listOf(GrnLine(model = "GALAXY", qty = 1.0, costRupees = 11800.0,
                    hsn = "85171300", serials = "350600000000301"))))
            val before = db.query("SELECT taxable, gst FROM grn").first()

            val done = Repair.challanGst(db)
            assertEquals(0, done.changed, "nothing to repair")

            val after = db.query("SELECT taxable, gst FROM grn").first()
            assertEquals((before["taxable"] as Number).toLong(), (after["taxable"] as Number).toLong())
            assertEquals((before["gst"] as Number).toLong(), (after["gst"] as Number).toLong())
        } finally { db.close() }
    }

    @Test fun runningItTwiceChangesNothingTheSecondTime() {
        val db = open()
        try {
            oldChallan(db, "G1", 11800.0, 18.0)
            oldChallan(db, "G2", 10500.0, 5.0)
            assertEquals(2, Repair.challanGst(db).changed)
            assertEquals(0, Repair.challanGst(db).changed, "the second run finds nothing to do")
        } finally { db.close() }
    }

    @Test fun eachChallanIsSplitAtItsOwnRate() {
        val db = open()
        try {
            oldChallan(db, "G1", 11800.0, 18.0)
            oldChallan(db, "G2", 10500.0, 5.0)
            Repair.challanGst(db)
            val rows = db.query("SELECT no, taxable, gst FROM grn ORDER BY no")
            assertEquals(1_000_000L, (rows[0]["taxable"] as Number).toLong())
            assertEquals(180_000L, (rows[0]["gst"] as Number).toLong())
            assertEquals(1_000_000L, (rows[1]["taxable"] as Number).toLong())
            assertEquals(50_000L, (rows[1]["gst"] as Number).toLong())
        } finally { db.close() }
    }

    @Test fun theRepairDoesNotMoveThePayable() {
        val db = open()
        try {
            oldChallan(db, "G1", 11800.0, 18.0)
            val before = Payables.outstanding(db).first { it.distributor == "Mobiworld" }.billedPaise
            Repair.challanGst(db)
            val after = Payables.outstanding(db).first { it.distributor == "Mobiworld" }.billedPaise
            assertEquals(before, after, "what the shop owes did not change, only how it is split")
            assertEquals(1_180_000L, after)
        } finally { db.close() }
    }
}
