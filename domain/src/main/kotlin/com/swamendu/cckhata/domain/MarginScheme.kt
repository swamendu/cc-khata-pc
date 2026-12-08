package com.swamendu.cckhata.domain

import kotlin.math.round

data class MarginTax(val taxable: Paise, val tax: Paise)

/**
 * A phone taken in trade is taxed on the margin alone, and only when the margin is positive.
 *
 * Buy at 8,000, sell at 9,770: taxable margin 1,500 and GST 270. A loss produces nothing and
 * never becomes a credit against another phone. A repair bill for a battery is a separate
 * purchase with its own credit, so it is not deducted from the margin - deducting it would
 * understate the taxable margin and underpay the tax.
 */
fun marginTax(saleInclusive: Paise, buybackInclusive: Paise, rate: Double = 18.0): MarginTax {
    val margin = saleInclusive.value - buybackInclusive.value
    if (margin <= 0L) return MarginTax(Paise.ZERO, Paise.ZERO)
    val taxable = Paise(round(margin * 100.0 / (100.0 + rate)).toLong())
    return MarginTax(taxable, Paise(margin - taxable.value))
}
