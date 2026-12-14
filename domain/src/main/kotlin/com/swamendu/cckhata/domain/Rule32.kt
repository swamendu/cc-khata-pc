package com.swamendu.cckhata.domain

/**
 * GST on a second-hand phone, under Rule 32(5) of the CGST Rules.
 *
 * A shop that buys a used handset from a customer pays no GST to that customer - the customer is not
 * registered. When the shop sells it on, the tax is not charged on the whole price: Rule 32(5) lets
 * the dealer charge GST on the **margin**, the selling price less the purchase price, and only where
 * that margin is positive.
 *
 * Two consequences a shopkeeper feels:
 *  - a phone bought for 6,000 and sold for 6,000 carries no GST at all, not 18% of 6,000;
 *  - a loss on one handset cannot be set against the margin on another. Each phone stands alone.
 */
object Rule32 {

    /** A used handset sold at a loss carries no tax, not a negative one. */
    fun taxablePaise(salePaise: Long, costPaise: Long): Long =
        (salePaise - costPaise).coerceAtLeast(0L)

    /** The tax on that margin, at the rate the handset carries (18% for a phone, HSN 8517). */
    fun taxPaise(salePaise: Long, costPaise: Long, ratePercent: Double = 18.0): Long {
        val base = taxablePaise(salePaise, costPaise)
        if (base <= 0L) return 0L
        return Math.round(base * ratePercent / (100.0 + ratePercent))
    }

    /** What the customer pays for a used handset: the margin plus its tax plus the cost. */
    fun totalPaise(salePaise: Long, costPaise: Long, ratePercent: Double = 18.0): Long =
        costPaise + taxablePaise(salePaise, costPaise)

    /** Is this unit second-hand? The shop marks it at buyback time. */
    fun isSecondHand(cls: String?): Boolean =
        (cls ?: "").trim().equals("Second-hand", ignoreCase = true) ||
            (cls ?: "").trim().equals("secondhand", ignoreCase = true) ||
            (cls ?: "").trim().equals("used", ignoreCase = true)
}
