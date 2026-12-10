package com.swamendu.cckhata.domain

import java.util.Calendar
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class B2cLimitTest {

    private fun month(year: Int, month1: Int, day: Int = 1): Long =
        Calendar.getInstance().apply { clear(); set(year, month1 - 1, day, 0, 0, 0) }.timeInMillis

    @Test fun theLimitWasTwoAndAHalfLakhBeforeAugust2024() {
        assertEquals(250_000.0, b2cLargeLimitFor(month(2024, 7)))
        assertEquals(250_000.0, b2cLargeLimitFor(month(2024, 3)))
    }

    @Test fun theLimitIsOneLakhFromTheAugust2024Return() {
        assertEquals(100_000.0, b2cLargeLimitFor(month(2024, 8)))
        assertEquals(100_000.0, b2cLargeLimitFor(month(2026, 12)))
    }

    @Test fun aTwoLakhInterStateSaleIsSmallUnderTheOldRuleAndLargeUnderTheNew() {
        val july = month(2024, 7)
        val december = month(2026, 12)
        assertEquals("B2C small", gstrSection("", 200_000.0, true, july), "July 2024 was still the old return")
        assertEquals("B2C large", gstrSection("", 200_000.0, true, december), "December 2026 is over one lakh")
    }

    @Test fun exactlyTheLimitIsNotLarge() {
        assertEquals("B2C small", gstrSection("", 100_000.0, true, month(2026, 12)),
            "the rule says more than one lakh")
    }

    @Test fun anIntraStateSaleIsNeverLarge() {
        assertEquals("B2C small", gstrSection("", 500_000.0, false, month(2026, 12)))
    }

    @Test fun aRegisteredBuyerIsAlwaysB2b() {
        assertEquals("B2B", gstrSection("21ABCDE1234F1Z5", 900_000.0, true, month(2026, 12)))
    }

    @Test fun theThresholdIsTheFirstOfAugust() {
        val first = month(2024, 8, 1)
        assertTrue(b2cThresholdChangedAt() == first)
    }
}
