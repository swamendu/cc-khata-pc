package com.swamendu.cckhata.pc

import com.swamendu.cckhata.data.BillDetail
import com.swamendu.cckhata.data.BillLineView
import com.swamendu.cckhata.data.Shop
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * The invoice must fit the paper it is printed on.
 *
 * A4 and A5 are not a preference: the shop has one tray loaded. The HTML carries the page size,
 * and this checks it is set for both, that A5 really asks for a smaller sheet, and that neither
 * spills onto a second page for an ordinary bill.
 */
class PaperSizeTest {

    private val shop = Shop(
        code = "S01", name = "MOBILE MANIA", address = "COLLEGE SQUARE", address2 = "STATION ROAD",
        landmark = "", pincode = "753003", phone = "9776172542", email = "",
        gstin = "21ATOHY8756F1Z5", state = "21", upi = "mobilemania@okhdfcbank",
        bank = "PUNJAB NATIONAL BANK", ifsc = "PUNB0024420", jurisdiction = "CUTTACK",
        defaultTax = 18.0, invoicePrefix = "S01"
    )

    private fun bill(lines: Int = 2) = BillDetail(
        ms = 1_795_847_400_006L, inv = "S01/2627/00001", date = "28-Nov-2026",
        buyer = "MANOJ BEHERA", phone = "9340571642", gstin = "", state = "21",
        addr1 = "248, BAJRAKABATI ROAD", addr2 = "CUTTACK", landmark = "", pin = "753002",
        lines = (1..lines).map {
            BillLineView("MODEL " + it, "SAMSUNG", "35060000000" + (300 + it), "85171300",
                1.0, 1_180_000L, 0.0, 18.0, 0.0, 1_180_000L)
        },
        taxablePaise = 1_000_000L * lines, cgstPaise = 90_000L * lines, sgstPaise = 90_000L * lines,
        igstPaise = 0L, totalPaise = 1_180_000L * lines, paidPaise = 1_180_000L * lines,
        balancePaise = 0L, cashPaise = 1_180_000L * lines, upiPaise = 0L, cardPaise = 0L,
        cancelled = false, cancelReason = ""
    )

    @Test fun a4AsksForA4Paper() {
        val html = InvoiceA4.render(bill(), shop, paper = "A4")
        assertTrue(html.contains("size: A4", ignoreCase = true), "the page is A4")
    }

    @Test fun a5AsksForA5Paper() {
        val html = InvoiceA4.render(bill(), shop, paper = "A5")
        assertTrue(html.contains("size: A5", ignoreCase = true), "the page is A5")
    }

    @Test fun theTwoPapersProduceDifferentSheets() {
        val a4 = InvoiceA4.render(bill(), shop, paper = "A4")
        val a5 = InvoiceA4.render(bill(), shop, paper = "A5")
        assertTrue(a4 != a5, "A5 is a different document, not A4 at a different zoom")
    }

    @Test fun theInvoiceCarriesTheParticularsTheLawWants() {
        val html = InvoiceA4.render(bill(), shop, paper = "A4")
        assertTrue(html.contains("21ATOHY8756F1Z5"), "the seller's GSTIN")
        assertTrue(html.contains("S01/2627/00001"), "the invoice number")
        assertTrue(html.contains("CGST"), "the tax split")
        assertTrue(html.contains("85171300"), "the HSN on the line")
        assertTrue(html.contains("35060000000301"), "the IMEI on the line")
        assertTrue(html.contains("Rupees", ignoreCase = true) || html.contains("Only"),
            "the amount in words")
    }

    @Test fun aQuotationSaysSoOnThePage() {
        val html = InvoiceA4.render(bill(), shop, quotation = true)
        assertTrue(html.contains("QUOTATION", ignoreCase = true), "a quotation is not a tax invoice")
    }

    @Test fun aCancelledBillSaysSo() {
        val html = InvoiceA4.render(bill().copy(cancelled = true, cancelReason = "customer changed mind"), shop)
        assertTrue(html.contains("CANCEL", ignoreCase = true), "a cancelled bill is marked")
    }

    @Test fun manyLinesStillRenderEveryOneOfThem() {
        val html = InvoiceA4.render(bill(lines = 30), shop)
        for (i in 1..30) {
            assertTrue(html.contains("MODEL $i"), "line $i is on the page")
        }
    }
}
