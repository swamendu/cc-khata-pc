package com.swamendu.cckhata.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Rule 32(5): tax the margin on a used handset, never the whole price, never a loss. */
class Rule32Test {

    @Test fun aMarginCarriesTax() {
        // bought at 6,000 and sold at 8,000: 2,000 margin, 18% of 2,000 inclusive = 305.08
        assertEquals(200_000L, Rule32.taxablePaise(800_000L, 600_000L))
        assertEquals(30_508L, Rule32.taxPaise(800_000L, 600_000L))
    }

    @Test fun aPhoneSoldAtCostCarriesNoTax() {
        assertEquals(0L, Rule32.taxablePaise(600_000L, 600_000L))
        assertEquals(0L, Rule32.taxPaise(600_000L, 600_000L))
    }

    @Test fun aLossIsNotANegativeTax() {
        // bought at 6,000, sold at 5,000: no tax, and the loss does not reduce tax on another phone
        assertEquals(0L, Rule32.taxablePaise(500_000L, 600_000L))
        assertEquals(0L, Rule32.taxPaise(500_000L, 600_000L))
    }

    @Test fun lossesAreNotNettedAcrossHandsets() {
        val loss = Rule32.taxablePaise(500_000L, 600_000L)          // 0, not -1000
        val gain = Rule32.taxablePaise(900_000L, 600_000L)          // 3000
        assertEquals(300_000L, loss + gain, "the loss must not eat into the other phone's margin")
    }

    @Test fun onlyASecondHandUnitIsTreatedThisWay() {
        assertTrue(Rule32.isSecondHand("Second-hand"))
        assertTrue(Rule32.isSecondHand(" used "))
        assertFalse(Rule32.isSecondHand("mobile"))
        assertFalse(Rule32.isSecondHand(null))
    }

    @Test fun theCustomerPaysTheCostPlusTheMargin() {
        assertEquals(800_000L, Rule32.totalPaise(800_000L, 600_000L))
    }
}
