package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FinanceStripTest {

    private val file: File = File.createTempFile("cckhata-fin", ".db")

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

    @Test fun theStripIsStoredWithTheBillAndReadBack() {
        val db = open()
        try {
            val s = Billing.saveBill(db, "S01", NewBill(
                buyerName = "Ramesh", cash = 11800.0,
                finance = "FINANCE|HDB Financial|9|1400.0|5000|LN-9911",
                lines = listOf(NewBillLine(model = "GALAXY A57", qty = 1.0, rate = 11800.0, cost = 10000.0,
                    serial = "350600000000301", brand = "SAMSUNG", hsn = "85171300"))))
            val d = BillView.byInv(db, s.inv)
            assertEquals("FINANCE|HDB Financial|9|1400.0|5000|LN-9911", d?.finance)
            val parts = d!!.finance.split("|")
            assertEquals("HDB Financial", parts[1])
            assertEquals("9", parts[2])
            assertEquals("LN-9911", parts[5])
        } finally { db.close() }
    }

    @Test fun aBillWithoutFinanceCarriesAnEmptyStrip() {
        val db = open()
        try {
            val s = Billing.saveBill(db, "S01", NewBill(
                buyerName = "Ramesh", cash = 11800.0,
                lines = listOf(NewBillLine(model = "GALAXY A57", qty = 1.0, rate = 11800.0, cost = 10000.0,
                    serial = "350600000000301", brand = "SAMSUNG", hsn = "85171300"))))
            assertEquals("", BillView.byInv(db, s.inv)?.finance)
        } finally { db.close() }
    }

    @Test fun aTradeInIsRecordedOnTheLineAndTheBuybackIsReadBack() {
        val db = open()
        try {
            val s = Billing.saveBill(db, "S01", NewBill(
                buyerName = "Ramesh", buyerState = "21", buyerAddr1 = "College Square", cash = 11800.0,
                lines = listOf(NewBillLine(model = "GALAXY A57", qty = 1.0, rate = 11800.0, cost = 10000.0,
                    serial = "350600000000301", brand = "SAMSUNG", hsn = "85171300", marginCost = 3000.0))))
            val d = BillView.byInv(db, s.inv)!!
            assertEquals(300000L, d.buybackPaise, "the buyback is read back from the saved line")
            assertEquals(3000.0, d.lines.first().marginCost)
            // tax falls on the 8,800 margin, not the 11,800 list price
            assertEquals(745_763L, d.taxablePaise)
        } finally { db.close() }
    }

    @Test fun theInvoicePrintsTheStripAndTheBuyback() {
        val db = open()
        try {
            val s = Billing.saveBill(db, "S01", NewBill(
                buyerName = "Ramesh", buyerState = "21", buyerAddr1 = "College Square", cash = 11800.0,
                finance = "FINANCE|HDB Financial|9|1400.0|5000|LN-9911",
                lines = listOf(NewBillLine(model = "GALAXY A57", qty = 1.0, rate = 11800.0, cost = 10000.0,
                    serial = "350600000000301", brand = "SAMSUNG", hsn = "85171300", marginCost = 3000.0))))
            val d = BillView.byInv(db, s.inv)!!
            val shop = ShopSettings.load(db) ?: Shop(code = "S01", name = "M", address = "A", address2 = "",
                landmark = "", pincode = "753003", phone = "", email = "", gstin = "21ATOHY8756F1Z5",
                state = "21", upi = "", bank = "PNB", ifsc = "PUNB0024420", jurisdiction = "CUTTACK",
                defaultTax = 18.0, invoicePrefix = "S01")
            val html = com.swamendu.cckhata.pc.InvoiceA4.render(d, shop)
            assertTrue(html.contains("HDB Financial"), "the lender is named on the invoice")
            assertTrue(html.contains("9 months"), "the tenure is printed")
            assertTrue(html.contains("LN-9911"), "the loan id is printed")
            assertTrue(html.contains("Less buyback"), "the buyback is shown as not taxable")
        } finally { db.close() }
    }
}
