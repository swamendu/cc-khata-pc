package com.swamendu.cckhata.domain

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The rest of money_test.py, mirrored. Same inputs, same expected numbers. */
class RulesTest {

    @Test fun finance() {
        assertEquals(6000.0, downPayment(25000.0, 19000.0), 0.005, "25,000 with 19,000 disbursed")
        assertEquals(6876.0, downPayment(25000.0, 18124.80), 0.005, "paise round up: 6,875.20 -> 6,876")
        assertEquals(5767.0, downPayment(25000.0, 19233.50), 0.005, "paise round up: 5,766.50 -> 5,767")
        assertEquals(4500.0, downPayment(25500.0, 21000.0), 0.005, "an exact figure stays exact")

        val b = computeBill(listOf(BillItem(qty = 1.0, rate = 25500.0, taxRate = 18.0)),
            cash = 6000.0, financed = 19500.0)
        assertEquals(0.0, b.balance, 0.01, "a fully funded bill owes nothing")
    }

    @Test fun schemes() {
        val slabs = listOf(
            SchemeSlab(1.0, 3.0, 100.0),
            SchemeSlab(4.0, 6.0, 400.0),
            SchemeSlab(7.0, 999.0, 700.0)
        )
        assertEquals(300.0, slabProgress(3.0, slabs), 0.005, "3 units at the first slab")
        assertEquals(1600.0, slabProgress(4.0, slabs), 0.005, "4 units jump, on every unit")
        assertEquals(2400.0, slabProgress(6.0, slabs), 0.005, "6 units")
        assertEquals(4900.0, slabProgress(7.0, slabs), 0.005, "7 units jump again")
        assertEquals(0.0, slabProgress(0.0, slabs), 0.005, "no sale, no claim")
    }

    @Test fun margin() {
        assertEquals(10000.0, trueMargin(100000.0, 90000.0, 0.0, 0.0, 0.0), 0.005, "plain margin")
        assertEquals(15000.0, trueMargin(100000.0, 90000.0, 5000.0, 0.0, 0.0), 0.005, "a scheme improves it")
        assertEquals(14300.0, trueMargin(100000.0, 90000.0, 5000.0, 700.0, 0.0), 0.005, "dealer share eats into it")
        assertEquals(13829.0, trueMargin(100000.0, 90000.0, 5000.0, 700.0, 471.0), 0.005, "so does the subsidy")
        assertTrue(trueMargin(35000.0, 34000.0, 0.0, 1000.0, 471.0) < 0.0, "a bad deal can be a loss")
    }

    @Test fun registerImport() {
        assertEquals(300.0, rateFromLine(6600.0, 22.0), 0.005, "rate is the line total over the quantity")
        assertEquals(299.0, Math.round(rateFromLine(8671.0, 29.0) * 100.0) / 100.0, 0.005, "an odd line still divides")
        assertEquals(0.0, rateFromLine(500.0, 0.0), 0.005, "no quantity must not divide by zero")
    }

    @Test fun ageing() {
        assertEquals("0-30", ageBucket(0), "today is 0-30")
        assertEquals("0-30", ageBucket(30), "30 days is still 0-30")
        assertEquals("31-60", ageBucket(31), "31 days moves")
        assertEquals("61-90", ageBucket(90), "90 days is 61-90")
        assertEquals("over 90", ageBucket(91), "91 days is over 90")
    }

    @Test fun priceList() {
        val r = parsePriceRow(34134.0, 35499.0, 35499.0, 33499.0, 0.0)
        assertEquals(34134.0, r.dp, 0.005, "DP is kept as printed")
        assertEquals(35499.0, r.mop, 0.005, "MOP is the printed price")
        assertEquals(33499.0, r.card, 0.005, "a card landing price overrides the MOP")
        assertEquals(35499.0, r.finance, 0.005, "a missing finance price falls back to MOP")
    }

    @Test fun gstr1() {
        // judged against the month it is filed for, because the limit changed in August 2024
        val now = System.currentTimeMillis()
        val beforeChange = java.util.Calendar.getInstance().apply {
            clear(); set(2024, java.util.Calendar.JUNE, 1, 0, 0, 0)
        }.timeInMillis
        assertEquals("B2B", gstrSection("21ATOHY8756F1Z5", 5000.0, false, now), "a buyer with a GSTIN is B2B")
        assertEquals("B2C small", gstrSection("", 5000.0, false, now), "a walk-in is B2C small")
        assertEquals("B2C large", gstrSection("", 300000.0, true, beforeChange), "inter-state over 2.5 lakh was large")
        assertEquals("B2C small", gstrSection("", 300000.0, false, now), "intra-state stays B2C small")
        assertEquals("B2C small", gstrSection("", 250000.0, true, beforeChange), "exactly 2.5 lakh is not large")
        assertEquals("B2C large", gstrSection("", 250000.0, true, now), "but 2.5 lakh is large under the 1 lakh rule")
    }

    @Test fun merge() {
        assertEquals(MergeDecision.SKIP, mergeDecision(true, false), "a customer already here is skipped")
        assertEquals(MergeDecision.ADD, mergeDecision(false, false), "a new phone number is added")
        assertEquals(MergeDecision.SKIP, mergeDecision(false, true), "a blank key is never merged")
    }

    @Test fun cashLimitSection186() {
        assertEquals(0, cashGuard(0.0, 99000.0).level, "ninety-nine thousand passes")
        assertEquals(99000.0, cashGuard(0.0, 99000.0).total, 0.005, "the total is the bill")
        assertEquals(2, cashGuard(0.0, 200000.0).level, "two lakh in one bill is flagged")
        assertEquals(185000.0, cashGuard(180000.0, 5000.0).total, 0.005, "a person over the day is aggregated")
        assertEquals(1, cashGuard(180000.0, 5000.0).level, "and flagged as approaching")
        assertEquals(2, cashGuard(190000.0, 20000.0).level, "crossing two lakh over a day is flagged")
        assertEquals(210000.0, cashGuard(190000.0, 20000.0).total, 0.005, "the day's cash counts toward it")
        assertEquals(2, cashGuard(90000.0, 180000.0).level, "a single transaction over days is flagged")
        assertEquals(1, cashGuard(185000.0, 0.0).level, "one customer alone does not breach")
    }

    @Test fun creditNoteWindowAndNumber() {
        assertEquals("2027-11-30", dateOf(CreditNote.deadline(at(2026, 12, 4))), "a December 2026 bill closes 30 Nov 2027")
        assertEquals("2027-11-30", dateOf(CreditNote.deadline(at(2026, 5, 1))), "a May 2026 bill closes 30 Nov 2027")
        assertEquals("2027-11-30", dateOf(CreditNote.deadline(at(2027, 3, 31))), "a March 2027 bill closes 30 Nov 2027")
        assertEquals("2028-11-30", dateOf(CreditNote.deadline(at(2027, 4, 1))), "an April 2027 bill closes 30 Nov 2028")

        val cn = CreditNote.format("S01", "2627", 1)
        assertEquals("S01/2627/C0001", cn)
        assertTrue(cn.length <= 16, "the credit note fits sixteen")
        assertTrue(cn != InvoiceNumber.format("S01", "2627", 1), "a credit note never collides with a bill")
    }

    private fun at(y: Int, m: Int, d: Int): Long =
        Calendar.getInstance().apply { clear(); set(y, m - 1, d, 12, 0, 0) }.timeInMillis

    private fun dateOf(ms: Long): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH).format(Date(ms))
}
