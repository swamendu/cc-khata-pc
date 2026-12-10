package com.swamendu.cckhata.pc

import com.swamendu.cckhata.data.BillDetail
import com.swamendu.cckhata.data.BillLineView
import com.swamendu.cckhata.data.Shop
import kotlin.test.Test
import kotlin.test.assertTrue

class InvoiceA4Test {

    companion object {
    fun sampleShop(upi: String = "") = Shop(
        code = "S01", name = "MOBILE MANIA", address = "COLLEGE SQUARE", address2 = "STATION ROAD CUTTACK",
        landmark = "INFRONT OF RAVENSHAW UNIVERSITY", pincode = "753003", phone = "9776172542",
        email = "mobilemaniashop11@gmail.com", gstin = "21ATOHY8756F1Z5", state = "21",
        upi = upi, bank = "PUNJAB NATIONAL BANK", ifsc = "PUNB0024420", jurisdiction = "CUTTACK",
        defaultTax = 18.0, invoicePrefix = "S01"
    )

    fun sampleBill() = BillDetail(
        ms = 1_795_847_400_006L, inv = "S01/2627/00001", date = "28-Nov-2026",
        buyer = "MANOJ BEHERA", phone = "9340571642", gstin = "", state = "21",
        addr1 = "248, BAJRAKABATI ROAD", addr2 = "CUTTACK", landmark = "", pin = "753002",
        lines = listOf(BillLineView("OPPO RENO 15", "OPPO", "354445381157604", "85171300",
            1.0, 4_849_800L, 0.0, 18.0, 0.0, 4_849_800L)),
        taxablePaise = 4_110_000L, cgstPaise = 369_900L, sgstPaise = 369_900L, igstPaise = 0L,
        totalPaise = 4_849_800L, paidPaise = 4_849_800L, balancePaise = 0L,
        cashPaise = 0L, upiPaise = 0L, cardPaise = 4_849_800L,
        cancelled = false, cancelReason = ""
    )
    }

    private fun bill(lines: List<BillLineView>) = BillDetail(
        ms = 1_795_847_400_006L, inv = "S01/2627/00001", date = "28-Nov-2026",
        buyer = "MANOJ BEHERA", phone = "9340571642", gstin = "", state = "21",
        addr1 = "248, BAJRAKABATI ROAD", addr2 = "CUTTACK", landmark = "", pin = "753002",
        lines = lines,
        taxablePaise = 4_110_000L, cgstPaise = 369_900L, sgstPaise = 369_900L, igstPaise = 0L,
        totalPaise = 4_849_800L, paidPaise = 4_849_800L, balancePaise = 0L,
        cashPaise = 0L, upiPaise = 0L, cardPaise = 4_849_800L,
        cancelled = false, cancelReason = ""
    )

    private val line = BillLineView(
        model = "OPPO RENO 15 5G 8/256", brand = "OPPO", serial = "354445381157604",
        hsn = "85171300", qty = 1.0, ratePaise = 4_599_900L, discount = 0.0, gstRate = 18.0,
        amountPaise = 4_599_900L
    )

    @Test fun theHsnAndTheImeiAreOnTheInvoice() {
        val html = InvoiceA4.render(bill(listOf(line)), sampleShop())
        assertTrue(html.contains("85171300"), "the HSN must be printed")
        assertTrue(html.contains("354445381157604"), "the IMEI must be printed")
    }

    @Test fun theInvoiceCarriesItsLegalFurniture() {
        val html = InvoiceA4.render(bill(listOf(line)), sampleShop())
        assertTrue(html.contains("TAX INVOICE"))
        assertTrue(html.contains("Place of Supply: 21 - Odisha"))
        assertTrue(html.contains("Amount: Forty Eight Thousand Four Hundred Ninety Eight Rupees Only"))
        assertTrue(html.contains("Correction deadline: 30-Nov-2027"))
        assertTrue(html.contains("PUNJAB NATIONAL BANK | PUNB0024420"))
        assertTrue(html.contains("Subject to CUTTACK Jurisdiction"))
        assertTrue(html.contains("Authorised Signatory"))
    }

    @Test fun aQuotationSaysSo() {
        val html = InvoiceA4.render(bill(listOf(line)), sampleShop(), quotation = true)
        assertTrue(html.contains("QUOTATION"))
        assertTrue(!html.contains("TAX INVOICE"), "a quotation must not claim to be a tax invoice")
    }

    @Test fun thePagesAreNumberedAndTheHeaderRepeats() {
        val html = InvoiceA4.render(bill(listOf(line)), sampleShop())
        assertTrue(html.contains("counter(pages)"), "page N of M")
        assertTrue(html.contains("<thead>"), "the column head repeats on a continuation page")
        assertTrue(html.contains("break-inside: avoid"), "the totals block must never be split")
    }

    @Test fun theSameBillCanGoOnA5() {
        val a4 = InvoiceA4.render(bill(listOf(line)), sampleShop())
        val a5 = InvoiceA4.render(bill(listOf(line)), sampleShop(), paper = "A5")
        assertTrue(a4.contains("size: A4"), "A4 is the default")
        assertTrue(a5.contains("size: A5"), "A5 is asked for explicitly")
        assertTrue(a5.contains("136mm"), "the sheet narrows to A5 width")
        assertTrue(a5.contains("85171300") && a5.contains("354445381157604"),
            "the HSN and the IMEI survive the smaller paper")
    }

    @Test fun anInterStateSaleShowsIgstAndNoCgst() {
        val html = InvoiceA4.render(bill(listOf(line)).copy(
            state = "19", igstPaise = 739_800L, cgstPaise = 0L, sgstPaise = 0L), sampleShop())
        assertTrue(html.contains("IGST"))
        assertTrue(!html.contains("CGST"), "an inter-state bill carries IGST only")
    }
}
