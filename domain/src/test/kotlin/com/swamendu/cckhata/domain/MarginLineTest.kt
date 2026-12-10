package com.swamendu.cckhata.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MarginLineTest {

    @Test fun aTradeInIsTaxedOnTheMarginOnly() {
        // a new phone at 30,000 with an old phone taken in at 10,000: the margin is 20,000
        val t = computeBillPaise(
            items = listOf(BillItem(qty = 1.0, rate = 30000.0, taxRate = 18.0, marginCost = 10000.0)),
            sellerState = "21", buyerState = "21"
        )
        assertEquals(1_000_000L, t.buyback.value, "the buyback is recorded")
        assertEquals(1_694_915L, t.taxable.value, "tax falls on 20,000 inclusive, not 30,000")
        assertEquals(305_085L, t.tax.value)
        assertEquals(2_000_000L, t.grand.value,
            "the customer pays 30,000 less the 10,000 given for the old phone")
    }

    @Test fun anOrdinaryLineIsUnchanged() {
        val t = computeBillPaise(
            items = listOf(BillItem(qty = 1.0, rate = 11800.0, taxRate = 18.0)),
            sellerState = "21", buyerState = "21"
        )
        assertEquals(0L, t.buyback.value)
        assertEquals(1_000_000L, t.taxable.value)
        assertEquals(180_000L, t.tax.value)
    }

    @Test fun aMarginSmallerThanTheBuybackIsNotNegative() {
        // sold at 8,000 with 10,000 given for the old phone: no margin, so no tax on the margin
        val t = computeBillPaise(
            items = listOf(BillItem(qty = 1.0, rate = 8000.0, taxRate = 18.0, marginCost = 10000.0)),
            sellerState = "21", buyerState = "21"
        )
        assertEquals(800_000L, t.buyback.value, "the buyback cannot exceed what was paid")
        assertEquals(0L, t.taxable.value, "a loss is not a negative taxable value")
        assertEquals(0L, t.tax.value)
    }

    @Test fun aLossOnOnePhoneDoesNotOffsetTheNext() {
        val t = computeBillPaise(
            items = listOf(
                BillItem(qty = 1.0, rate = 8000.0, taxRate = 18.0, marginCost = 10000.0),
                BillItem(qty = 1.0, rate = 23600.0, taxRate = 18.0, marginCost = 11800.0)
            ),
            sellerState = "21", buyerState = "21"
        )
        assertEquals(1_000_000L, t.taxable.value, "only the second phone's margin is taxable")
        assertEquals(180_000L, t.tax.value)
    }
}
