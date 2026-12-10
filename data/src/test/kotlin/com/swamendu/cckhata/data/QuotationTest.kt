package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class QuotationTest {

    private val file: File = File.createTempFile("cckhata-quote", ".db")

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
            lines = listOf(GrnLine(model = "GALAXY A57", qty = 1.0, costRupees = 10000.0,
                hsn = "85171300", serials = "350600000000301"))))
        return db
    }

    private fun quote(db: Db, q: Boolean) = Billing.saveBill(db, "S01", NewBill(
        quote = q, buyerName = "Ramesh", cash = 11800.0,
        lines = listOf(NewBillLine(model = "GALAXY A57", qty = 1.0, rate = 11800.0, cost = 10000.0,
            serial = "350600000000301", brand = "SAMSUNG", hsn = "85171300"))))

    @Test fun aQuotationIsStoredButNeverCounted() {
        val db = open()
        try {
            quote(db, q = true)
            val now = System.currentTimeMillis()
            val s = SalesReport.summary(db, 0L, now + 86_400_000L)
            assertEquals(0, s.bills, "a quotation is not a sale")
            assertEquals(0L, s.salesPaise)
        } finally { db.close() }
    }

    @Test fun aQuotationKeepsTheGoodsOnTheShelf() {
        val db = open()
        try {
            quote(db, q = true)
            assertEquals(1, StockReport.summary(db).units, "nothing was sold, so nothing left")
            val st = db.query("SELECT status FROM units WHERE serial1 = '350600000000301'").firstOrNull()
            assertEquals("IN_STOCK", st?.get("status"))
        } finally { db.close() }
    }

    @Test fun aRealBillDoesMoveTheStock() {
        val db = open()
        try {
            quote(db, q = false)
            assertEquals(0, StockReport.summary(db).units)
        } finally { db.close() }
    }

    @Test fun theRowCarriesTheFlag() {
        val db = open()
        try {
            quote(db, q = true)
            val q = db.query("SELECT IFNULL(quote,0) AS q FROM bills").firstOrNull()
            assertEquals(1, (q?.get("q") as? Number)?.toInt())
        } finally { db.close() }
    }

    @Test fun aQuotationIsStillNumbered() {
        val db = open()
        try {
            val a = quote(db, q = true)
            val b = quote(db, q = false)
            assertEquals("S01/2627/00001", a.inv)
            assertEquals("S01/2627/00002", b.inv, "a quotation spends a number, it does not borrow one")
        } finally { db.close() }
    }

    @Test fun aQuotationClaimsNoScheme() {
        val db = open()
        try {
            quote(db, q = true)
            val n = (db.query("SELECT COUNT(*) AS n FROM scheme_claims").firstOrNull()?.get("n") as? Number)?.toInt()
            assertEquals(0, n, "nothing was sold, so nothing is owed by the brand")
        } finally { db.close() }
    }
}
