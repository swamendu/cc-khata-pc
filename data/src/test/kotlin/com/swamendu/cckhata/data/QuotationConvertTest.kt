package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A quotation becoming a sale.
 *
 * The quotation keeps its own number and stays in the books; the bill gets a new number, because a
 * tax invoice may not reuse one that has already gone out. The goods leave the shelf at this
 * moment, not when the quotation was written.
 */
class QuotationConvertTest {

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
            lines = listOf(GrnLine(model = "GALAXY A57", qty = 2.0, costRupees = 10000.0,
                hsn = "85171300", serials = "350600000000301\n350600000000302"))))
        return db
    }

    private fun quote(db: Db, serial: String = "350600000000301") = Billing.saveBill(db, "S01", NewBill(
        quote = true, buyerName = "Ramesh", buyerPhone = "9820000001", buyerState = "21",
        buyerAddr1 = "College Square", cash = 0.0,
        lines = listOf(NewBillLine(model = "GALAXY A57", qty = 1.0, rate = 11800.0, cost = 10000.0,
            serial = serial, brand = "SAMSUNG", hsn = "85171300"))))

    @Test fun theQuotationBecomesABillWithItsOwnNumber() {
        val db = open()
        try {
            val q = quote(db)
            val inv = Quotations.convert(db, q.inv)
            assertTrue(inv.startsWith("S01/"), inv)
            assertTrue(inv != q.inv, "a bill may not reuse the quotation's number")

            val bill = BillView.byInv(db, inv)!!
            assertFalse(bill.quote, "and it is a real bill")
            assertEquals("Ramesh", bill.buyer)
            assertEquals(q.totals.grand.value, bill.totals.grand.value, "for the same money")
        } finally { db.close() }
    }

    @Test fun theGoodsLeaveTheShelfWhenItBecomesABill() {
        val db = open()
        try {
            assertEquals(2, StockReport.summary(db).units, "a quotation moves nothing")
            val q = quote(db)
            assertEquals(2, StockReport.summary(db).units, "still nothing")
            Quotations.convert(db, q.inv)
            assertEquals(1, StockReport.summary(db).units, "now the phone has gone")
        } finally { db.close() }
    }

    @Test fun theQuotationStaysInTheBooksAndRemembersWhatItBecame() {
        val db = open()
        try {
            val q = quote(db)
            val inv = Quotations.convert(db, q.inv)
            val still = BillView.byInv(db, q.inv)
            assertTrue(still != null, "the quotation is not deleted")
            assertTrue(still!!.quote)
            assertEquals(inv, still.convertedTo, "and it says what it became")
        } finally { db.close() }
    }

    @Test fun convertingTwiceIsRefused() {
        val db = open()
        try {
            val q = quote(db)
            Quotations.convert(db, q.inv)
            val second = Quotations.convert(db, q.inv)
            assertTrue(second.contains("already become"), second)
            assertEquals(1, (db.query("SELECT COUNT(*) AS n FROM bills WHERE IFNULL(quote,0)=0")
                .first()["n"] as Number).toInt(), "and no second bill was written")
        } finally { db.close() }
    }

    @Test fun aRealBillIsNotAQuotation() {
        val db = open()
        try {
            val b = Billing.saveBill(db, "S01", NewBill(
                buyerName = "Ramesh", buyerState = "21", buyerAddr1 = "College Square", cash = 11800.0,
                lines = listOf(NewBillLine(model = "GALAXY A57", qty = 1.0, rate = 11800.0, cost = 10000.0,
                    serial = "350600000000301", brand = "SAMSUNG", hsn = "85171300"))))
            val r = Quotations.convert(db, b.inv)
            assertTrue(r.contains("already a bill"), r)
        } finally { db.close() }
    }

    @Test fun aCancelledQuotationIsNotConverted() {
        val db = open()
        try {
            val q = quote(db)
            Billing.cancel(db, q.inv, "customer went elsewhere")
            val r = Quotations.convert(db, q.inv)
            assertTrue(r.contains("cancelled"), r)
        } finally { db.close() }
    }

    @Test fun anUnknownQuotationSaysSo() {
        val db = open()
        try {
            assertTrue(Quotations.convert(db, "S01/2627/99999").contains("no quotation"))
        } finally { db.close() }
    }

    @Test fun theOpenListShrinksAsQuotationsBecomeBills() {
        val db = open()
        try {
            val q = quote(db)
            assertEquals(1, Quotations.open(db).size)
            Quotations.convert(db, q.inv)
            assertEquals(0, Quotations.open(db).size, "a converted quotation is no longer waiting")
        } finally { db.close() }
    }

    private fun assertFalse(b: Boolean, m: String) = assertTrue(!b, m)
}
