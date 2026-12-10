package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class InputCreditTest {

    private val file: File = File.createTempFile("cckhata-itc", ".db")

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
            lines = listOf(GrnLine(model = "GALAXY A57", qty = 1.0, costRupees = 11800.0,
                hsn = "85171300", serials = "350600000000301"))))
        return db
    }

    /** Buys at 11,800 including 18% and sells at 18,000 including 18%. */
    private fun trade(db: Db, now: Long) = Billing.saveBill(db, "S01", NewBill(
        buyerName = "Ramesh", buyerState = "21", buyerAddr1 = "College Square", cash = 18000.0,
        lines = listOf(NewBillLine(model = "GALAXY A57", qty = 1.0, rate = 18000.0, cost = 11800.0,
            serial = "350600000000301", brand = "SAMSUNG", hsn = "85171300"))), now)

    @Test fun theCostHasTheDistributorsGstTakenOut() {
        val db = open()
        try {
            val now = System.currentTimeMillis()
            trade(db, now)
            val m = marginTotals(db, now - 86_400_000L, now + 86_400_000L)
            assertEquals(10_000.0, m.cogs, 0.02,
                "11,800 paid including 18% is 10,000 of goods - the 1,800 is a credit")
        } finally { db.close() }
    }

    @Test fun theMarginIsMeasuredOnGoodsNotOnTax() {
        val db = open()
        try {
            val now = System.currentTimeMillis()
            trade(db, now)
            val m = marginTotals(db, now - 86_400_000L, now + 86_400_000L)
            // 15,254.24 of goods sold against 10,000 of goods cost
            assertEquals(5_254.24, m.gross, 0.05)
        } finally { db.close() }
    }

    @Test fun theMonthSaysWhatIsOwedToTheGovernment() {
        val db = open()
        try {
            val now = System.currentTimeMillis()
            trade(db, now)
            val m = marginTotals(db, now - 86_400_000L, now + 86_400_000L)
            assertEquals(2_745.76, m.outTax, 0.02, "GST collected from the customer")
            assertEquals(1_800.0, m.inTax, 0.02, "GST paid to the distributor, claimed back")
            assertEquals(945.76, m.netGst, 0.02, "what is left to pay")
        } finally { db.close() }
    }

    @Test fun aSaleAtCostStillOwesTheGovernment() {
        val db = open()
        try {
            val now = System.currentTimeMillis()
            // bought at 11,800 and sold at 11,800: no margin at all
            Billing.saveBill(db, "S01", NewBill(
                buyerName = "Ramesh", buyerState = "21", buyerAddr1 = "College Square", cash = 11800.0,
                lines = listOf(NewBillLine(model = "GALAXY A57", qty = 1.0, rate = 11800.0, cost = 11800.0,
                    serial = "350600000000301", brand = "SAMSUNG", hsn = "85171300"))), now)
            val m = marginTotals(db, now - 86_400_000L, now + 86_400_000L)
            assertEquals(0.0, m.gross, 0.02, "no margin on a phone sold at cost")
            assertEquals(0.0, m.netGst, 0.02, "and the tax collected is the tax paid")
        } finally { db.close() }
    }

    @Test fun aBillWithNoLinesFallsBackToItsOwnCost() {
        val db = open()
        try {
            val now = System.currentTimeMillis()
            db.update("""INSERT INTO bills(ms, quote, inv, date, total, taxable, cgst, sgst, igst, tax, cogs,
                paid, balance, cancelled, lines) VALUES(?,0,'X/1','01/12/2026',18000,15254,1373,1373,0,2746,11800,18000,0,0,'')""", now)
            val m = marginTotals(db, now - 86_400_000L, now + 86_400_000L)
            assertEquals(0.0, m.sales, 0.02, "nothing to read, nothing counted as sales")
            assertTrue(m.cogs > 0, "but the cost is still counted")
        } finally { db.close() }
    }
}
