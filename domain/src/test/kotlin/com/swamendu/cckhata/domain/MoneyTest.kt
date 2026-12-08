package com.swamendu.cckhata.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The same assertions money_test.py makes, run against the ported Kotlin.
 * If the two disagree, this fails and no .exe is produced.
 */
class MoneyTest {

    @Test fun discountDividesAndRoundsUp() {
        assertEquals(76923.0, netAfterDiscount(79999.0, 4.0), 0.005, "79,999 at 4% must land on 76,923")
        assertEquals(10000.0, netAfterDiscount(10000.0, 0.0), 0.005, "0% leaves the price untouched")
        assertEquals(10000.0, netAfterDiscount(10400.0, 4.0), 0.005, "10,400 at 4% is exactly 10,000")
        assertEquals(9700.0, netAfterDiscount(10000.0, 3.0, divisor = false), 0.005, "multiplication path")
        assertTrue(netAfterDiscount(1000.0, 100.0) >= 0.0, "a 100% discount is never negative")
        assertTrue(netAfterDiscount(1000.0, 50.0) <= 1000.0, "a discount never raises the price")
    }

    @Test fun plainBillAddsUp() {
        val b = computeBill(listOf(BillItem(qty = 1.0, rate = 79999.0, taxRate = 18.0)))
        assertEquals(79999.0, b.grand, 0.005, "grand total of one line")
        assertEquals(79999.0 / 1.18, b.taxable, 0.01, "taxable is gross / 1.18")
        assertEquals((79999.0 - 79999.0 / 1.18) / 2, b.cgst, 0.01, "cgst is half the tax")
        assertTrue(kotlin.math.abs((b.taxable + b.tax) - b.grand) < 0.01, "taxable + tax equals the total")
    }

    @Test fun billDiscountKeepsRowsAddingUp() {
        val b = computeBill(listOf(BillItem(qty = 1.0, rate = 79999.0, taxRate = 18.0)), billDiscount = 5000.0)
        assertEquals(74999.0, b.grand, 0.005, "bill discount is honoured")
        assertTrue(kotlin.math.abs((b.taxable + b.cgst + b.sgst) - b.grand) < 0.01, "rows still add up")
    }

    @Test fun exchangeComesOffTheTotalNotTheTax() {
        val b = computeBill(listOf(BillItem(qty = 1.0, rate = 25000.0, taxRate = 18.0)), exchange = 8000.0)
        assertEquals(17000.0, b.grand, 0.005, "exchange comes off the grand total")
        assertEquals(25000.0 - 25000.0 / 1.18, b.tax, 0.01, "exchange does not change the tax")
    }

    @Test fun placeOfSupplyDecidesTheTax() {
        assertEquals("21", placeOfSupply("21", "21"), "delivery in Odisha is intra-state")
        assertEquals(false, isInterState("21", "21"))
        assertEquals(true, isInterState("19", "21"), "delivery in Bengal is inter-state")
        assertEquals("21", placeOfSupply("", "21"), "a blank buyer state falls back to the seller")
        assertEquals("19", placeOfSupply("19", "21"), "place of supply is the delivery address")
        assertEquals("07", placeOfSupply("07", "21"), "a two digit code is taken as given")
        assertEquals("21", placeOfSupply("abc", "21"), "junk is not mistaken for a state")
    }

    @Test fun invoiceNumberFitsSixteen() {
        val n = InvoiceNumber.format("S01", "2627", 1)
        assertEquals("S01/2627/00001", n)
        assertEquals(14, n.length)
        assertTrue(InvoiceNumber.isValid(n))
        assertTrue(InvoiceNumber.isValid(InvoiceNumber.format("A001", "2627", 99999)), "1000-outlet scheme")
        assertEquals(16, InvoiceNumber.format("S0001", "2627", 99999).length, "five character code is the ceiling")
        assertTrue(!InvoiceNumber.isValid("S01 2627 00001"), "spaces are not allowed")
        val sixteen = "S0001/2627/99999"
        assertEquals(16, sixteen.length)
        assertTrue(InvoiceNumber.isValid(sixteen), "exactly sixteen characters is legal")
        assertTrue(!InvoiceNumber.isValid("S0001/2627/000011"), "seventeen characters is illegal")
    }

    @Test fun financialYearFollowsTheDateNotTheClock() {
        assertEquals("2627", InvoiceNumber.financialYear(2026, 4), "1 April starts the new year")
        assertEquals("2526", InvoiceNumber.financialYear(2026, 3), "31 March is still the old year")
        assertEquals("2627", InvoiceNumber.financialYear(2027, 1), "January belongs to the year that began in April")
    }
}
