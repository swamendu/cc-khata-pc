package com.swamendu.cckhata.data

import java.io.File
import java.util.Calendar
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** PP-2.2: the invoice series and the bill that writes money. */
class BillingTest {

    private val file: File = File.createTempFile("cckhata-bill", ".db")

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

    @Test fun invoiceNumbersAreSequential() {
        val db = seeded()
        try {
            assertEquals("S01/2627/00001", Billing.allocateInvoiceNo(db, "S01", at(2026, 12, 8)))
            assertEquals("S01/2627/00002", Billing.allocateInvoiceNo(db, "S01", at(2026, 12, 8)))
            assertEquals("S01/2627/00003", Billing.allocateInvoiceNo(db, "S01", at(2026, 12, 9)))
        } finally { db.close() }
    }

    @Test fun aNewFinancialYearRestartsAtOne() {
        val db = seeded()
        try {
            assertEquals("S01/2627/00001", Billing.allocateInvoiceNo(db, "S01", at(2026, 12, 8)))
            assertEquals("S01/2627/00002", Billing.allocateInvoiceNo(db, "S01", at(2027, 3, 31)))
            assertEquals("S01/2728/00001", Billing.allocateInvoiceNo(db, "S01", at(2027, 4, 1)),
                "1 April starts a new series at one")
        } finally { db.close() }
    }

    @Test fun aBillIsSavedInPaise() {
        val db = seeded()
        try {
            Stock.receive(db, "Samsung A57", "350600000000310", 71000.0, 79999.0, "S01")
            val bill = NewBill(
                // Rule 46(e): above Rs 50,000 of taxable value an unregistered buyer must be
                // named, addressed and in a State - so the test buyer is
                buyerName = "Ramesh", buyerState = "21", buyerAddr1 = "College Square",
                lines = listOf(NewBillLine(model = "Samsung A57", qty = 1.0, rate = 79999.0, gstRate = 18.0,
                    cost = 71000.0, serial = "350600000000310")),
                cash = 79999.0
            )
            val saved = Billing.saveBill(db, "S01", bill, at(2026, 12, 8))
            assertEquals("S01/2627/00001", saved.inv)
            assertEquals(7999900L, saved.totals.grand.value, "the total is paise")

            val row = db.query("SELECT inv, total, taxable, cgst, sgst, tax, cogs, series, gstin, branch FROM bills").first()
            assertEquals("S01/2627/00001", row["inv"])
            assertEquals(7999900L, (row["total"] as Number).toLong(), "stored in paise, not rupees")
            val tax = (row["tax"] as Number).toLong()
            assertEquals(tax, (row["cgst"] as Number).toLong() + (row["sgst"] as Number).toLong(),
                "the two halves add to the tax exactly")
            assertEquals(7100000L, (row["cogs"] as Number).toLong())
            assertEquals("S01/2627", row["series"], "the series is what Table 13 groups on")
            assertEquals("21ABCDE1234F1Z5", row["gstin"])
        } finally { db.close() }
    }

    @Test fun aDuplicateInvoiceNumberIsRejected() {
        val db = seeded()
        try {
            db.update("INSERT INTO bills(ms, quote, inv, date, total) VALUES(1,0,'S01/2627/00001','08/12/2026',100)")
            Stock.receive(db, "Nokia 105", "350600000000777", 900.0, 1200.0, "S01")
            var threw = false
            try {
                Billing.saveBill(db, "S01",
                    NewBill(lines = listOf(NewBillLine(model = "Nokia 105", qty = 1.0, rate = 1200.0,
                        serial = "350600000000777"))), at(2026, 12, 8))
            } catch (e: Exception) {
                threw = true
            }
            assertTrue(threw, "the unique index refuses a second bill with the same number")
        } finally { db.close() }
    }

    @Test fun anInterStateBillSplitsIgst() {
        val db = seeded()
        try {
            Stock.receive(db, "Vivo Y28", "350600000000888", 9000.0, 11800.0, "S01")
            val bill = NewBill(
                buyerState = "19",
                lines = listOf(NewBillLine(model = "Vivo Y28", qty = 1.0, rate = 11800.0, gstRate = 18.0,
                    serial = "350600000000888"))
            )
            val saved = Billing.saveBill(db, "S01", bill, at(2026, 12, 8))
            assertTrue(saved.totals.interState, "delivery in Bengal is inter-state")
            assertEquals(0L, saved.totals.cgst.value, "no cgst on an inter-state bill")
            assertEquals(saved.totals.tax.value, saved.totals.igst.value, "the whole tax is igst")
        } finally { db.close() }
    }

    @Test fun aSerialThatWasNeverReceivedCannotBeBilled() {
        val db = seeded()
        try {
            var threw = false
            try {
                Billing.saveBill(db, "S01", NewBill(
                    lines = listOf(NewBillLine(model = "Samsung A57", qty = 1.0, rate = 100.0, serial = "350600000000999"))
                ), at(2026, 12, 8))
            } catch (e: Exception) { threw = true }
            assertTrue(threw, "an invoice for goods the shop never received must be impossible")
            assertEquals(0L, (db.query("SELECT COUNT(*) AS n FROM bills").first()["n"] as Number).toLong(),
                "and no bill row is left behind")
        } finally { db.close() }
    }

    @Test fun sellingASerialMarksItSoldAndItCannotBeSoldTwice() {
        val db = seeded()
        try {
            Stock.receive(db, "Samsung A57", "350600000000310", 71000.0, 79999.0, "S01")
            Billing.saveBill(db, "S01", NewBill(
                buyerName = "Ramesh", buyerState = "21", buyerAddr1 = "College Square",
                lines = listOf(NewBillLine(model = "Samsung A57", qty = 1.0, rate = 79999.0, serial = "350600000000310"))
            ), at(2026, 12, 8))

            val u = Stock.units(db).first { it.serial == "350600000000310" }
            assertEquals("SOLD", u.status, "the unit is marked sold in the same transaction as the bill")

            var threw = false
            try {
                Billing.saveBill(db, "S01", NewBill(
                    lines = listOf(NewBillLine(model = "Samsung A57", qty = 1.0, rate = 79999.0, serial = "350600000000310"))
                ), at(2026, 12, 8))
            } catch (e: Exception) { threw = true }
            assertTrue(threw, "the same handset cannot be sold twice")
        } finally { db.close() }
    }
}
