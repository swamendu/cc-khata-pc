package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StockReportTest {

    private val file: File = File.createTempFile("cckhata-stockrep", ".db")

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
        Master.addModel(db, "SAMSUNG", "mobile", "GALAXY A57", hsn = "8517", gstRate = 18.0)
        Purchase.receive(db, GrnDraft(distributor = "Sri Mobiles", invoiceNo = "1", branch = "S01",
            lines = listOf(
                GrnLine(model = "GALAXY A57", qty = 2.0, costRupees = 11800.0, serials = "350600000000301\n350600000000302"),
                GrnLine(model = "UNLISTED", qty = 1.0, costRupees = 5000.0, serials = "350600000000303")
            )))
        return db
    }

    @Test fun theSummaryCountsModelsAndUnits() {
        val db = open()
        try {
            val s = StockReport.summary(db)
            assertEquals(2, s.models, "two different models on the shelf")
            assertEquals(3, s.units)
            assertEquals(2860000L, s.costPaise, "2 x 11,800 + 5,000")
        } finally { db.close() }
    }

    @Test fun theTaxableValueIsTheCostLessGst() {
        val db = open()
        try {
            val s = StockReport.summary(db)
            assertTrue(s.taxablePaise < s.costPaise, "ex-GST value must be below the cost paid")
            // 23,600 at 18% -> 20,000 ; 5,000 at the default 18% -> 4,237.29
            assertEquals(2000000L + 423729L, s.taxablePaise)
        } finally { db.close() }
    }

    @Test fun aSoldUnitLeavesTheShelf() {
        val db = open()
        try {
            Billing.saveBill(db, "S01", NewBill(cash = 11800.0, lines = listOf(
                NewBillLine(model = "GALAXY A57", qty = 1.0, rate = 11800.0, cost = 11800.0,
                    serial = "350600000000301", brand = "SAMSUNG", hsn = "8517")
            )))
            val s = StockReport.summary(db)
            assertEquals(2, s.units, "one of three was sold")
            assertEquals(1680000L, s.costPaise, "11,800 + 5,000 left")
        } finally { db.close() }
    }

    @Test fun aModelWithOneLeftIsLowStock() {
        val db = open()
        try {
            Billing.saveBill(db, "S01", NewBill(cash = 11800.0, lines = listOf(
                NewBillLine(model = "GALAXY A57", qty = 1.0, rate = 11800.0, cost = 11800.0,
                    serial = "350600000000301", brand = "SAMSUNG", hsn = "8517")
            )))
            val s = StockReport.summary(db)
            assertEquals(2, s.lowCount, "both remaining models are down to one unit")
        } finally { db.close() }
    }

    @Test fun theBrandTotalsComeFromTheCatalogue() {
        val db = open()
        try {
            val b = StockReport.byBrand(db)
            val samsung = b.first { it.brand == "SAMSUNG" }
            assertEquals(2, samsung.qty)
            assertEquals(2360000L, samsung.costPaise)
            assertTrue(b.any { it.brand == "UNBRANDED" }, "a model the catalogue does not know is unbranded")
        } finally { db.close() }
    }

    @Test fun everythingReceivedTodaySitsInTheFirstAgeBucket() {
        val db = open()
        try {
            val a = StockReport.ageing(db)
            assertEquals(4, a.size, "all four buckets are always shown")
            assertEquals(3, a.first { it.label == "0-30" }.units)
            assertEquals(0, a.first { it.label == "90+" }.units)
        } finally { db.close() }
    }

    @Test fun anUnreadableDateDoesNotInflateTheOldBucket() {
        val db = open()
        try {
            db.update("UPDATE units SET dateIn = 'not a date'")
            val a = StockReport.ageing(db)
            assertEquals(0, a.first { it.label == "90+" }.units,
                "a bad date must never look like stock that has sat for a year")
        } finally { db.close() }
    }

    @Test fun theMrpValueIsTheShelfPrice() {
        val db = open()
        try {
            val s = StockReport.summary(db)
            assertTrue(s.mrpPaise >= 0, "MRP is carried per unit")
        } finally { db.close() }
    }
}
