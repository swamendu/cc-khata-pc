package com.swamendu.cckhata.domain

/**
 * What a discount actually does to the price.
 *
 * The shop names a discount by its ex-GST rate: "4% off". The formula is
 *
 *     price = MRP / (1 + gst) / (1 + discount) * (1 + gst)
 *
 * Note the divide. A 4% discount on the taxable value of an 18%-inclusive ₹18,000 is ₹17,307.69,
 * which is 3.85% off what the customer actually hands over. Multiplying by 0.96 instead would give
 * ₹17,280 - ₹27.69 different, and two people in the same shop would each defend one of them.
 * This object is the single place that decides, so no screen can disagree with another.
 */
object Discount {

    /**
     * The price to charge, in paise, when the shop gives [percent] off the taxable value.
     * Rounded to the nearest paisa; the rupee rounding to a tidy figure is the manager's choice.
     */
    fun pricePaise(mrpPaise: Long, percent: Double, gstRate: Double = 18.0): Long {
        require(mrpPaise >= 0) { "a price cannot be negative" }
        require(percent >= 0.0 && percent < 100.0) { "a discount is between 0 and 100 per cent" }
        val g = gstRate / 100.0
        val taxable = mrpPaise / (1.0 + g)
        val discounted = taxable / (1.0 + percent / 100.0)
        return Math.round(discounted * (1.0 + g))
    }

    /** The same discount, expressed as a percentage of what the customer pays. */
    fun effectivePercent(mrpPaise: Long, pricePaise: Long): Double {
        if (mrpPaise <= 0L) return 0.0
        return (mrpPaise - pricePaise) * 100.0 / mrpPaise
    }

    /** The taxable value inside a tax-inclusive price. */
    fun taxablePaise(pricePaise: Long, gstRate: Double = 18.0): Long =
        Math.round(pricePaise / (1.0 + gstRate / 100.0))
}
