package com.swamendu.cckhata.domain

data class PriceRow(
    val dp: Double,
    val mop: Double,
    val cash: Double,
    val card: Double,
    val finance: Double
)

/**
 * The landing-price fallback: when a mode has no price of its own, the MOP is what applies.
 * A missing finance price must never read as zero, or the bill gives the phone away.
 */
fun parsePriceRow(dp: Double, mop: Double, cash: Double, card: Double, finance: Double): PriceRow =
    PriceRow(
        dp = dp,
        mop = mop,
        cash = if (cash > 0) cash else mop,
        card = if (card > 0) card else mop,
        finance = if (finance > 0) finance else mop
    )
