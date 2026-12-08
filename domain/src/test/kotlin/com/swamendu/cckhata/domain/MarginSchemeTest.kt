package com.swamendu.cckhata.domain

import kotlin.test.Test
import kotlin.test.assertEquals

class MarginSchemeTest {

    @Test fun aTradeInIsTaxedOnTheMargin() {
        val r = marginTax(Paise.ofRupees(9770), Paise.ofRupees(8000))
        assertEquals(Paise.ofRupees(1500), r.taxable, "the taxable margin is 1,500")
        assertEquals(Paise.ofRupees(270), r.tax, "the GST on it is 270")
        assertEquals(Paise.ofRupees(1770), r.taxable + r.tax, "the two add to the margin")
    }

    @Test fun aLossProducesNothing() {
        val r = marginTax(Paise.ofRupees(7000), Paise.ofRupees(8000))
        assertEquals(Paise.ZERO, r.taxable, "a loss produces no taxable margin")
        assertEquals(Paise.ZERO, r.tax, "and no tax")
    }

    @Test fun sellingAtCostProducesNothing() {
        val r = marginTax(Paise.ofRupees(8000), Paise.ofRupees(8000))
        assertEquals(Paise.ZERO, r.taxable)
        assertEquals(Paise.ZERO, r.tax)
    }

    @Test fun aSmallMarginStillWorks() {
        val r = marginTax(Paise.ofRupees(8850), Paise.ofRupees(8000))
        assertEquals(Paise.ofRupees(720) + Paise(34), r.taxable, "a 850 margin gives 720.34 taxable")
        assertEquals(Paise.ofRupees(129) + Paise(66), r.tax, "and 129.66 of tax")
    }

    @Test fun aRepairIsNotDeductedFromTheMargin() {
        // deducting the battery would understate the taxable margin from 1,500 to 483.05
        val correct = marginTax(Paise.ofRupees(9770), Paise.ofRupees(8000))
        val wrong = marginTax(Paise.ofRupees(9770 - 1200), Paise.ofRupees(8000))
        assertEquals(Paise.ofRupees(1500), correct.taxable)
        assertEquals(true, wrong.taxable < correct.taxable, "deducting the battery understates the margin")
    }
}
