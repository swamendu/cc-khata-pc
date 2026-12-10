package com.swamendu.cckhata.pc

import com.swamendu.cckhata.data.BillDetail
import com.swamendu.cckhata.data.BillLineView
import com.swamendu.cckhata.data.Shop
import kotlin.test.Test
import kotlin.test.assertTrue

class FinanceStripRenderTest {

    private val shop = Shop(
        code = "S01", name = "MOBILE MANIA", address = "COLLEGE SQUARE", address2 = "STATION ROAD",
        landmark = "", pincode = "753003", phone = "9776172542", email = "m@example.com",
        gstin = "21ATOHY8756F1Z5", state = "21", upi = "", bank = "PNB", ifsc = "PUNB0024420",
        jurisdiction = "CUTTACK", defaultTax = 18.0, invoicePrefix = "S01"
    )

    private val bill = BillDetail(
        ms = 1_795_847_400_006L, inv = "S01/2627/00001", date = "28-Nov-2026",
        buyer = "MANOJ BEHERA", phone = "9340571642", gstin = "", state = "21",
        finance = "FINANCE|HDB Financial|9|1400.0|5000|LN-9911",
        buybackPaise = 300_000L,
        addr1 = "248, BAJRAKABATI ROAD", addr2 = "CUTTACK", landmark = "", pin = "753002",
        lines = listOf(BillLineView("GALAXY A57", "SAMSUNG", "350600000000301", "85171300",
            1.0, 1_180_000L, 0.0, 18.0, 3_000.0, 1_180_000L)),
        taxablePaise = 745_763L, cgstPaise = 67_118L, sgstPaise = 67_119L, igstPaise = 0L,
        totalPaise = 880_000L, paidPaise = 380_000L, balancePaise = 500_000L,
        cashPaise = 380_000L, upiPaise = 0L, cardPaise = 0L,
        cancelled = false, cancelReason = ""
    )

    @Test fun theA4InvoiceNamesTheLenderTheTenureAndTheLoan() {
        val html = InvoiceA4.render(bill, shop)
        assertTrue(html.contains("HDB Financial"), "the lender is named")
        assertTrue(html.contains("9 months"), "the tenure is printed")
        assertTrue(html.contains("LN-9911"), "the loan id is printed")
        assertTrue(html.contains("Disbursement"), "the disbursement is printed")
    }

    @Test fun theA4InvoiceShowsTheBuybackAsNotTaxable() {
        val html = InvoiceA4.render(bill, shop)
        assertTrue(html.contains("Less buyback (not taxable)"))
        assertTrue(html.contains("3000.00"), "the amount is the buyback, in rupees")
    }

    @Test fun aBillWithNoFinanceSaysNothing() {
        val html = InvoiceA4.render(bill.copy(finance = "", buybackPaise = 0L), shop)
        assertTrue(!html.contains("Finance:"), "an ordinary bill carries no finance strip")
        assertTrue(!html.contains("Less buyback"))
    }
}
