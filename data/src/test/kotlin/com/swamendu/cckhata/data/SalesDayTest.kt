package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SalesDayTest {

    private val file: File = File.createTempFile("cckhata-salesday", ".db")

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
                GrnLine(model = "GALAXY A57", qty = 1.0, costRupees = 10000.0,
                    hsn = "85171300", serials = "350600000000301"),
                GrnLine(model = "SCREEN GUARD", qty = 10.0, costRupees = 60.0,
                    category = "accessories", hsn = "39269099", serials = "")
            )))
        return db
    }

    @Test fun salesAreAggregatedPerDayAndBrand() {
        val db = open()
        try {
            Billing.saveBill(db, "S01", NewBill(cash = 13000.0, lines = listOf(
                NewBillLine(model = "GALAXY A57", qty = 1.0, rate = 11800.0, cost = 10000.0,
                    serial = "350600000000301", brand = "SAMSUNG", hsn = "85171300"),
                NewBillLine(model = "SCREEN GUARD", qty = 2.0, rate = 600.0, cost = 60.0,
                    brand = "BOAT", hsn = "39269099", category = "accessories"))))
            assertEquals(2, SalesDay.rebuild(db), "one day, two brands")
            val rows = SalesDay.between(db, "01/01/2020", "31/12/2030")
            assertEquals(2, rows.size)
            val samsung = rows.first { it.brand == "SAMSUNG" }
            assertEquals(1.0, samsung.units)
            assertEquals(1180000L, samsung.valuePaise)
        } finally { db.close() }
    }

    @Test fun theCostIsSharedAcrossTheBrandsOnTheBill() {
        val db = open()
        try {
            Billing.saveBill(db, "S01", NewBill(cash = 13000.0, lines = listOf(
                NewBillLine(model = "GALAXY A57", qty = 1.0, rate = 11800.0, cost = 10000.0,
                    serial = "350600000000301", brand = "SAMSUNG", hsn = "85171300"),
                NewBillLine(model = "SCREEN GUARD", qty = 2.0, rate = 600.0, cost = 60.0,
                    brand = "BOAT", hsn = "39269099", category = "accessories"))))
            SalesDay.rebuild(db)
            val cogs = db.query("SELECT brand, cogs FROM sales_day ORDER BY brand")
            val samsung = (cogs.first { (it["brand"] as? String) == "SAMSUNG" }["cogs"] as? Number)?.toLong() ?: 0L
            val boat = (cogs.first { (it["brand"] as? String) == "BOAT" }["cogs"] as? Number)?.toLong() ?: 0L
            assertTrue(samsung > boat, "the phone carries most of the cost")
            assertEquals(1000000L + 12000L, samsung + boat, "and between them they carry all of it")
        } finally { db.close() }
    }

    @Test fun aCancelledBillIsNotASale() {
        val db = open()
        try {
            val saved = Billing.saveBill(db, "S01", NewBill(cash = 11800.0, lines = listOf(
                NewBillLine(model = "GALAXY A57", qty = 1.0, rate = 11800.0, cost = 10000.0,
                    serial = "350600000000301", brand = "SAMSUNG", hsn = "85171300"))))
            assertEquals(1, SalesDay.rebuild(db))
            Billing.cancel(db, saved.inv, "customer changed mind")
            assertEquals(0, SalesDay.rebuild(db), "a cancelled bill never happened")
        } finally { db.close() }
    }

    @Test fun rebuildingReplacesRatherThanAdds() {
        val db = open()
        try {
            Billing.saveBill(db, "S01", NewBill(cash = 11800.0, lines = listOf(
                NewBillLine(model = "GALAXY A57", qty = 1.0, rate = 11800.0, cost = 10000.0,
                    serial = "350600000000301", brand = "SAMSUNG", hsn = "85171300"))))
            SalesDay.rebuild(db)
            SalesDay.rebuild(db)
            assertEquals(1, SalesDay.between(db, "01/01/2020", "31/12/2030").size, "the table is rebuilt, not appended to")
        } finally { db.close() }
    }

    @Test fun theTableStartsEmptyAndSaysSo() {
        val db = open()
        try {
            assertTrue(SalesDay.isEmpty(db))
            Billing.saveBill(db, "S01", NewBill(cash = 11800.0, lines = listOf(
                NewBillLine(model = "GALAXY A57", qty = 1.0, rate = 11800.0, cost = 10000.0,
                    serial = "350600000000301", brand = "SAMSUNG", hsn = "85171300"))))
            SalesDay.rebuild(db)
            assertTrue(!SalesDay.isEmpty(db))
        } finally { db.close() }
    }

    @Test fun brandTotalsAreHeaviestFirst() {
        val db = open()
        try {
            Billing.saveBill(db, "S01", NewBill(cash = 13000.0, lines = listOf(
                NewBillLine(model = "GALAXY A57", qty = 1.0, rate = 11800.0, cost = 10000.0,
                    serial = "350600000000301", brand = "SAMSUNG", hsn = "85171300"),
                NewBillLine(model = "SCREEN GUARD", qty = 2.0, rate = 600.0, cost = 60.0,
                    brand = "BOAT", hsn = "39269099", category = "accessories"))))
            SalesDay.rebuild(db)
            val now = System.currentTimeMillis()
            val brands = SalesDay.byBrand(db, now - 86_400_000L, now + 86_400_000L)
            assertEquals("SAMSUNG", brands.first().first, "the phone is the bigger brand")
        } finally { db.close() }
    }

    @Test fun aDistributorKnowsItsBrands() {
        val db = open()
        try {
            DistBrands.set(db, "Sri Mobiles", "samsung")
            DistBrands.set(db, "Sri Mobiles", "BOAT", "accessories")
            DistBrands.set(db, "Om Traders", "SAMSUNG")
            assertEquals(listOf("BOAT", "SAMSUNG"), DistBrands.brandsOf(db, "Sri Mobiles").map { it.first })
            assertEquals(listOf("Om Traders", "Sri Mobiles"), DistBrands.distributorsFor(db, "samsung"))
            DistBrands.remove(db, "Om Traders", "SAMSUNG")
            assertEquals(listOf("Sri Mobiles"), DistBrands.distributorsFor(db, "samsung"))
            assertEquals(2, DistBrands.all(db).size)
        } finally { db.close() }
    }

    @Test fun aDistributorEntryNeedsBothSides() {
        val db = open()
        try {
            var threw = false
            try { DistBrands.set(db, "  ", "SAMSUNG") } catch (e: Exception) { threw = true }
            assertTrue(threw)
            threw = false
            try { DistBrands.set(db, "Sri", "  ") } catch (e: Exception) { threw = true }
            assertTrue(threw)
        } finally { db.close() }
    }
}
