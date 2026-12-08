package com.swamendu.cckhata.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** PP-2.1: money counted exactly, and the same answers as the rupee rules on the known cases. */
class PaiseTest {

    @Test fun conversionAndFormatting() {
        assertEquals(7999900L, Paise.of(79999.0).value, "79,999 rupees is 7,999,900 paise")
        assertEquals(7999900L, Paise.ofRupees(79999).value)
        assertEquals(0L, Paise.of(0.0).value)
        assertEquals(1L, Paise.of(0.01).value, "one paisa")
        assertEquals(12345600L, Paise.ofRupees(123456).value)
        assertEquals("1,23,456.00", Paise.ofRupees(123456).format(), "Indian grouping")
        assertEquals("79,999.00", Paise.ofRupees(79999).format())
        assertEquals("0.50", Paise.of(0.5).format())
        assertEquals("-1,000.00", Paise.ofRupees(-1000).format())
    }

    @Test fun theDriftThatStartedAllThis() {
        var rupees = 0.0
        repeat(10) { rupees += 0.1 }
        assertTrue(rupees != 1.0, "ten times ten paise is not one rupee in floating point")

        var paise = Paise.ZERO
        repeat(10) { paise += Paise.of(0.1) }
        assertEquals(Paise.of(1.0), paise, "in paise it is exactly one rupee")
    }

    @Test fun discountRoundsUpToTheRupeeInPaise() {
        assertEquals(Paise.ofRupees(76923), netAfterDiscountPaise(Paise.ofRupees(79999), 4.0),
            "79,999 at 4% must land on 76,923, never 76,922")
        assertEquals(Paise.ofRupees(10000), netAfterDiscountPaise(Paise.ofRupees(10000), 0.0))
        assertEquals(Paise.ofRupees(10000), netAfterDiscountPaise(Paise.ofRupees(10400), 4.0))
        assertEquals(Paise.ofRupees(9700), netAfterDiscountPaise(Paise.ofRupees(10000), 3.0, divisor = false))
    }

    @Test fun billTotalsAreExact() {
        val b = computeBillPaise(listOf(BillItem(qty = 1.0, rate = 79999.0, taxRate = 18.0)))
        assertEquals(Paise.ofRupees(79999), b.grand, "grand total of one line")
        assertEquals(b.tax, b.cgst + b.sgst, "cgst + sgst is EXACTLY the tax, to the paisa")
        assertEquals(Paise.ofRupees(79999), b.taxable + b.tax, "taxable + tax equals the total")

        val d = computeBillPaise(listOf(BillItem(qty = 1.0, rate = 79999.0, taxRate = 18.0)), billDiscountRupees = 5000.0)
        assertEquals(Paise.ofRupees(74999), d.grand, "bill discount is honoured")
        assertEquals(d.grand, d.taxable + d.cgst + d.sgst, "the printed rows still add up")

        val e = computeBillPaise(listOf(BillItem(qty = 1.0, rate = 25000.0, taxRate = 18.0)), exchangeRupees = 8000.0)
        assertEquals(Paise.ofRupees(17000), e.grand, "exchange comes off the total")
        assertEquals(Paise(2500000L - 2118644L), e.tax, "and not off the tax")
    }

    @Test fun anOddTaxSplitsWithoutLosingAPaisa() {
        val b = computeBillPaise(listOf(BillItem(qty = 1.0, rate = 100.0, taxRate = 18.0)))
        assertEquals(b.tax, b.cgst + b.sgst, "an odd number of paise still adds up")
        assertTrue(b.cgst <= b.sgst, "the half paisa goes to sgst")
    }

    @Test fun downPaymentInPaise() {
        assertEquals(Paise.ofRupees(6000), downPaymentPaise(Paise.ofRupees(25000), Paise.ofRupees(19000)))
        assertEquals(Paise.ofRupees(6876), downPaymentPaise(Paise.ofRupees(25000), Paise.of(18124.80)))
        assertEquals(Paise.ofRupees(5767), downPaymentPaise(Paise.ofRupees(25000), Paise.of(19233.50)))
    }

    @Test fun cashGuardInPaise() {
        assertEquals(0, cashGuardPaise(Paise.ZERO, Paise.ofRupees(99000)).second, "ninety-nine thousand passes")
        assertEquals(2, cashGuardPaise(Paise.ZERO, Paise.ofRupees(200000)).second, "two lakh is flagged")
        assertEquals(1, cashGuardPaise(Paise.ofRupees(180000), Paise.ofRupees(5000)).second, "approaching")
        assertEquals(2, cashGuardPaise(Paise.ofRupees(190000), Paise.ofRupees(20000)).second, "crossing two lakh")
        assertEquals(Paise.ofRupees(210000), cashGuardPaise(Paise.ofRupees(190000), Paise.ofRupees(20000)).first)
    }
}
