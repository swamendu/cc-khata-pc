package com.swamendu.cckhata.domain

import kotlin.math.ceil
import kotlin.math.round

/**
 * Money is counted in paise, never in floating point rupees.
 *
 * 0.1 + 0.2 is not 0.3 in binary floating point. One bill never shows it; thirty-six million
 * bills across four GSTINs do, and the GSTR-1 totals stop matching the books. A Long counts
 * exactly, and 2^63 paise is more money than the company will ever bill.
 */
@JvmInline
value class Paise(val value: Long) : Comparable<Paise> {

    operator fun plus(other: Paise) = Paise(value + other.value)
    operator fun minus(other: Paise) = Paise(value - other.value)
    operator fun times(n: Long) = Paise(value * n)
    operator fun unaryMinus() = Paise(-value)
    override fun compareTo(other: Paise) = value.compareTo(other.value)

    fun rupees(): Double = value / 100.0

    /** "1,23,456.78" - Indian grouping, always two decimals. */
    fun format(): String {
        val neg = value < 0
        val abs = Math.abs(value)
        val whole = abs / 100
        val frac = abs % 100
        val digits = whole.toString()
        val sb = StringBuilder()
        if (digits.length > 3) {
            val head = digits.substring(0, digits.length - 3)
            val tail = digits.substring(digits.length - 3)
            val grouped = StringBuilder()
            var i = head.length
            var count = 0
            while (i > 0) {
                val start = maxOf(0, i - 2)
                if (grouped.isNotEmpty()) grouped.insert(0, ',')
                grouped.insert(0, head.substring(start, i))
                i = start
                count++
            }
            sb.append(grouped).append(',').append(tail)
        } else {
            sb.append(digits)
        }
        sb.append('.').append(frac.toString().padStart(2, '0'))
        return (if (neg) "-" else "") + sb.toString()
    }

    companion object {
        val ZERO = Paise(0L)
        fun of(rupees: Double): Paise = Paise(round(rupees * 100.0).toLong())
        fun ofRupees(rupees: Long): Paise = Paise(rupees * 100L)
    }
}

/**
 * Divide by (1 + d/100), then round UP to the rupee - the same rule as netAfterDiscount(),
 * but the result is an exact whole-rupee Paise.
 */
fun netAfterDiscountPaise(gross: Paise, discPct: Double, divisor: Boolean = true): Paise {
    val d = discPct.coerceIn(0.0, 100.0)
    if (d == 0.0) return gross
    val raw = if (divisor) gross.value / (1 + d / 100.0) else gross.value * (1 - d / 100.0)
    val rupeesUp = ceil(raw / 100.0 - 1e-9)
    return Paise((rupeesUp * 100.0).toLong())
}

data class BillTotalsPaise(
    val gross: Paise,
    val itemDiscount: Paise,
    val billDiscount: Paise,
    val taxable: Paise,
    val cgst: Paise,
    val sgst: Paise,
    val igst: Paise,
    val tax: Paise,
    val roundOff: Paise,
    val grand: Paise,
    val paid: Paise,
    val balance: Paise,
    val interState: Boolean,
    /** The part of a trade-in sale that is the customer's old phone, not the shop's taxable value. */
    val buyback: Paise = Paise.ZERO
)

/**
 * computeBill() in exact paise.
 *
 * The tax is split so that cgst + sgst is EXACTLY the tax: half rounded down, the remainder to
 * sgst. The floating point version could leave a paisa behind and a printed bill that does not
 * add up is a dispute.
 */
fun computeBillPaise(
    items: List<BillItem>,
    billDiscountRupees: Double = 0.0,
    exchangeRupees: Double = 0.0,
    cashRupees: Double = 0.0,
    upiRupees: Double = 0.0,
    cardRupees: Double = 0.0,
    sellerState: String = HOME_STATE,
    buyerState: String = "",
    divisor: Boolean = true,
    financedRupees: Double = 0.0
): BillTotalsPaise {
    var gross = Paise.ZERO
    var itemDisc = Paise.ZERO
    var taxable = Paise.ZERO
    var tax = Paise.ZERO
    var buyback = Paise.ZERO

    for (it in items) {
        val g = Paise.of(it.qty * it.rate)
        val net = netAfterDiscountPaise(g, it.discount, divisor)
        itemDisc += g - net
        val tr = it.taxRate.coerceIn(0.0, 100.0)
        if (it.marginCost > 0.004) {
            // a phone taken in trade: tax falls on the margin alone, and only when it is positive.
            // The buyback is part of what the customer pays but not of the taxable value.
            val bb = Paise.of(it.marginCost).value.coerceAtMost(net.value)
            val marginInc = (net.value - bb).coerceAtLeast(0L)
            val mBase = Paise(round(marginInc.toDouble() / (1 + tr / 100.0)).toLong())
            buyback += Paise(bb)
            gross += g
            taxable += mBase
            tax += Paise(marginInc) - mBase
            continue
        }
        val base = Paise(round(net.value / (1 + tr / 100.0)).toLong())
        gross += g
        taxable += base
        tax += net - base
    }

    val bd = Paise.of(billDiscountRupees).let { if (it > taxable + tax) taxable + tax else it }
    val before = taxable + tax
    val after = before - bd
    val keep = if (before.value > 0) after.value.toDouble() / before.value.toDouble() else 0.0
    val taxableAfter = Paise(round(taxable.value * keep).toLong())
    val taxAfter = Paise(round(tax.value * keep).toLong())

    val preRound = taxableAfter + taxAfter
    val roundedRupees = round(preRound.value / 100.0)
    val rounded = Paise((roundedRupees * 100.0).toLong())
    val roundOff = rounded - preRound

    val paid = Paise.of(cashRupees) + Paise.of(upiRupees) + Paise.of(cardRupees)
    val exchange = Paise.of(exchangeRupees)
    val financed = Paise.of(financedRupees).let { if (it.value < 0) Paise.ZERO else it }
    val inter = isInterState(buyerState, sellerState)
    val grand = rounded - exchange

    val half = Paise(taxAfter.value / 2)
    return BillTotalsPaise(
        gross = gross,
        itemDiscount = itemDisc,
        billDiscount = bd,
        taxable = taxableAfter,
        cgst = if (inter) Paise.ZERO else half,
        sgst = if (inter) Paise.ZERO else taxAfter - half,
        igst = if (inter) taxAfter else Paise.ZERO,
        tax = taxAfter,
        roundOff = roundOff,
        grand = grand,
        paid = paid,
        balance = grand - paid - financed,
        interState = inter,
        buyback = buyback
    )
}

/** Down payment = bill - disbursement, rounded UP to the rupee, in exact paise. */
fun downPaymentPaise(billTotal: Paise, disbursement: Paise): Paise {
    val diff = billTotal.value - disbursement.value
    val rupeesUp = ceil(diff / 100.0 - 1e-9)
    return Paise((rupeesUp * 100.0).toLong())
}

/** Section 186, in exact paise. */
fun cashGuardPaise(todayCash: Paise, thisBillCash: Paise): Pair<Paise, Int> {
    val total = todayCash + thisBillCash
    val limit = Paise.ofRupees(200000)
    val level = when {
        total >= limit -> 2
        total.value * 10 >= limit.value * 9 -> 1
        else -> 0
    }
    return total to level
}
