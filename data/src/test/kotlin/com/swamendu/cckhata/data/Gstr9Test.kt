package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The annual return, worked out from the same book the monthly one uses.
 *
 * GSTR-9 asks a shop to state its year: what it supplied, split by buyer and rate; what it credited
 * back; what input tax it claims; and what it owes. Every figure here is read from bills and
 * challans that already exist, so the annual return cannot disagree with the monthly ones.
 */
class Gstr9Test {

    private val root: File = File.createTempFile("cckhata-g9", "").also { it.delete(); it.mkdirs() }

    @AfterTest fun cleanUp() { root.deleteRecursively() }

    private fun open(): Db {
        val db = Db.open(File(root, "shop.db").absolutePath)
        Schema.create(db)
        Schema.migrateToPaise(db)
        db.update("INSERT INTO branches(code,name,state,series,nextSerial,gstin) VALUES('S01','M','21','S01',1,'21X')")
        Master.addModel(db, "SAMSUNG", "mobile", "GALAXY", hsn = "85171300")
        return db
    }

    private fun stock(db: Db, serials: String) = Purchase.receive(db, GrnDraft(
        distributor = "Mobiworld", invoiceNo = "1", branch = "S01",
        date = "01/06/2026",
        lines = listOf(GrnLine(model = "GALAXY", qty = serials.lines().size.toDouble(),
            costRupees = 10000.0, hsn = "85171300", serials = serials))))

    private fun sell(db: Db, serial: String, now: Long, gstin: String = "", state: String = "21") =
        Billing.saveBill(db, "S01", NewBill(
            buyerName = "Ramesh", buyerPhone = "9820000001", buyerGst = gstin, buyerState = state,
            buyerAddr1 = "College Square", cash = 11800.0,
            lines = listOf(NewBillLine(model = "GALAXY", qty = 1.0, rate = 11800.0, cost = 10000.0,
                serial = serial, brand = "SAMSUNG", hsn = "85171300"))), now)

    private fun fy(ms: Long): Pair<Long, Long> {
        val fy = FiscalYear.of(ms)
        return FiscalYear.start(fy) to FiscalYear.end(fy)
    }

    @Test fun aSaleIsClassifiedAndTaxedAtItsOwnRate() {
        val db = open()
        try {
            stock(db, "350600000000301")
            val now = 1_800_000_000_000L
            sell(db, "350600000000301", now, gstin = "21ABCDE1234F1Z5")
            val (from, to) = fy(now)
            val r = Gstr9.summary(db, from, to)

            assertEquals(1, r.b2b.size, "one rate slab in B2B")
            val row = r.b2b.first()
            assertEquals(18, row.rate, "18%, read off the bill")
            assertEquals(1_000_000L, row.taxablePaise, "ten thousand rupees")
            assertEquals(90_000L, row.cgstPaise)
            assertEquals(90_000L, row.sgstPaise)
        } finally { db.close() }
    }

    @Test fun aWalkInIsB2cSmallAndAnInterstateOneIsB2cLarge() {
        val db = open()
        try {
            stock(db, "350600000000301\n350600000000302")
            val now = 1_800_000_000_000L
            sell(db, "350600000000301", now, state = "21")
            // another state, and over the B2C large limit: that is what makes it "large"
            Billing.saveBill(db, "S01", NewBill(
                buyerName = "Suresh", buyerPhone = "9820000002", buyerState = "29",
                buyerAddr1 = "MG Road", cash = 120000.0,
                lines = listOf(NewBillLine(model = "GALAXY", qty = 1.0, rate = 120000.0,
                    cost = 100000.0, serial = "350600000000302", brand = "SAMSUNG",
                    hsn = "85171300"))), now + 1000)
            val (from, to) = fy(now)
            val r = Gstr9.summary(db, from, to)
            assertEquals(1, r.b2cSmall.sumOf { it.bills })
            assertEquals(1, r.b2cLarge.sumOf { it.bills })
        } finally { db.close() }
    }

    @Test fun aCreditNoteReducesTheYearsSupply() {
        val db = open()
        try {
            stock(db, "350600000000301")
            val now = 1_800_000_000_000L
            val b = sell(db, "350600000000301", now)
            val (from, to) = fy(now)
            val before = Gstr9.summary(db, from, to).outwardTaxable

            CreditNotes.issue(db, b.inv, "price came down", who = "owner", now = now + 1000)
            val after = Gstr9.summary(db, from, to)
            assertTrue(after.creditNotePaise > 0, "the note is counted")
            assertTrue(after.outwardTaxable < before, "and it brings the year's supply down")
        } finally { db.close() }
    }

    @Test fun aCancelledBillIsNotInTheYear() {
        val db = open()
        try {
            stock(db, "350600000000301")
            val now = 1_800_000_000_000L
            val b = sell(db, "350600000000301", now)
            Billing.cancel(db, b.inv, "customer changed their mind")
            val (from, to) = fy(now)
            val r = Gstr9.summary(db, from, to)
            assertEquals(0L, r.outwardTaxable, "a cancelled sale is not a supply")
            assertEquals(1, r.cancelledBills, "but it is counted, so the shop knows")
        } finally { db.close() }
    }

    @Test fun theInputCreditComesFromTheChallans() {
        val db = open()
        try {
            stock(db, "350600000000301")
            val now = 1_800_000_000_000L
            sell(db, "350600000000301", now)
            val (from, to) = fy(now)
            val r = Gstr9.summary(db, from, to)
            assertTrue(r.purchasesTaxablePaise > 0, "the challan's taxable is counted")
            assertEquals(r.itcCgstPaise + r.itcSgstPaise + r.itcIgstPaise, r.itcPaise)
        } finally { db.close() }
    }

    /**
     * The challan carries its own GST, so there is an input credit to claim.
     *
     * Before this, `Purchase.receive` wrote `gst = 0` and section 10 of the annual return was
     * always empty - the shop's net payable was overstated by the whole input credit.
     */
    @Test fun theChallanCarriesItsGstSoThereIsACreditToClaim() {
        val db = open()
        try {
            stock(db, "350600000000301")
            val now = 1_800_000_000_000L
            sell(db, "350600000000301", now)
            val (from, to) = fy(now)
            val r = Gstr9.summary(db, from, to)

            val row = db.query("SELECT taxable, gst, total FROM grn").first()
            val taxable = (row["taxable"] as Number).toLong()
            val gst = (row["gst"] as Number).toLong()
            val total = (row["total"] as Number).toLong()
            assertEquals(total, taxable + gst, "the challan splits into goods and tax")
            val expectedGst = Math.round(total * 18.0 / 118.0)
            assertTrue(Math.abs(expectedGst - gst) <= 2L,
                "18% taken out of a tax-inclusive cost: expected about " + expectedGst + ", got " + gst)
            assertTrue(r.itcPaise > 0, "so there is a credit to claim")
            assertEquals(gst, r.itcPaise, "and the annual return claims exactly it")
        } finally { db.close() }
    }

    @Test fun theTaxPayableIsOutwardLessCredit() {
        val db = open()
        try {
            stock(db, "350600000000301")
            val now = 1_800_000_000_000L
            sell(db, "350600000000301", now)
            val (from, to) = fy(now)
            val r = Gstr9.summary(db, from, to)
            assertEquals(r.outwardTax - r.itcPaise, r.payablePaise)
        } finally { db.close() }
    }

    @Test fun aRateIsSnappedToItsSlab() {
        assertEquals(18, Gstr9.slab(1_000_000L, 180_000L))
        assertEquals(5, Gstr9.slab(1_000_000L, 50_000L))
        assertEquals(28, Gstr9.slab(1_000_000L, 280_000L))
        assertEquals(18, Gstr9.slab(1_000_000L, 179_800L), "a rounded bill is still 18%")
        assertEquals(0, Gstr9.slab(0L, 0L))
    }

    @Test fun theCsvCarriesTheSectionsACaExpects() {
        val db = open()
        try {
            stock(db, "350600000000301")
            val now = 1_800_000_000_000L
            sell(db, "350600000000301", now, gstin = "21ABCDE1234F1Z5")
            val (from, to) = fy(now)
            val f = File(root, "gstr9.csv")
            Gstr9.writeCsv(db, f, from, to)
            val text = f.readText()
            assertTrue(text.startsWith("\uFEFF"), "a byte-order mark, so Excel reads it")
            assertTrue(text.contains("Section,Description,Bills,Taxable,CGST,SGST,IGST,Total"))
            for (section in listOf("4A", "9", "10", "15", "16")) {
                assertTrue(text.contains(section + ","), "section " + section + " is in the file")
            }
        } finally { db.close() }
    }
}
