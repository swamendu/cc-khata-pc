package com.swamendu.cckhata.domain

import kotlin.math.round

data class BillItem(
    val qty: Double = 1.0,
    val rate: Double = 0.0,
    val discount: Double = 0.0,
    val taxRate: Double = 18.0,
    /**
     * A phone taken in trade on this line. The buyback is part of what the customer pays but is
     * not part of the taxable value, so tax falls on the margin alone - and only when the margin
     * is positive. A loss on one phone never offsets the profit on another.
     */
    val marginCost: Double = 0.0
)

data class BillTotals(
    val gross: Double,
    val itemDiscount: Double,
    val billDiscount: Double,
    val taxable: Double,
    val cgst: Double,
    val sgst: Double,
    val igst: Double,
    val tax: Double,
    val roundOff: Double,
    val grand: Double,
    val paid: Double,
    val balance: Double,
    val interState: Boolean
)

/** Port of computeBill() from the Android app. Rates are tax-inclusive. */
fun computeBill(
    items: List<BillItem>,
    billDiscount: Double = 0.0,
    exchange: Double = 0.0,
    cash: Double = 0.0,
    upi: Double = 0.0,
    card: Double = 0.0,
    sellerState: String = HOME_STATE,
    buyerState: String = "",
    divisor: Boolean = true,
    financed: Double = 0.0
): BillTotals {
    var gross = 0.0
    var itemDisc = 0.0
    var taxable = 0.0
    var tax = 0.0
    for (it in items) {
        val g = it.qty * it.rate
        val net = netAfterDiscount(g, it.discount, divisor)
        itemDisc += g - net
        val tr = it.taxRate.coerceIn(0.0, 100.0)
        val base = net / (1 + tr / 100.0)
        gross += g
        taxable += base
        tax += net - base
    }
    val bd = billDiscount.coerceIn(0.0, taxable + tax)
    val before = taxable + tax
    val keep = if (before > 0) (before - bd) / before else 0.0
    val taxableAfter = taxable * keep
    val taxAfter = tax * keep
    val preRound = taxableAfter + taxAfter
    val rounded = round(preRound)
    val roundOff = rounded - preRound
    val paid = cash + upi + card
    val inter = isInterState(buyerState, sellerState)
    val grand = rounded - exchange
    return BillTotals(
        gross = gross,
        itemDiscount = itemDisc,
        billDiscount = bd,
        taxable = taxableAfter,
        cgst = if (inter) 0.0 else taxAfter / 2,
        sgst = if (inter) 0.0 else taxAfter / 2,
        igst = if (inter) taxAfter else 0.0,
        tax = taxAfter,
        roundOff = roundOff,
        grand = grand,
        paid = paid,
        balance = grand - paid - financed.coerceAtLeast(0.0),
        interState = inter
    )
}
