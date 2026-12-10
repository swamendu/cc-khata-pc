package com.swamendu.cckhata.domain

// The line between a B2C invoice that is listed and one that is only summarised, and it only
// applies to inter-state supply. It is not one number: it was 2.5 lakh until the return for
// July 2024, and 1 lakh from the August 2024 return onwards (Notification 12/2024-Central Tax,
// amending Rule 59(4)). A single constant would classify an old month by today's rule.
const val B2C_LARGE_LIMIT_OLD = 250_000.0
const val B2C_LARGE_LIMIT_NEW = 100_000.0

/** The first day of the return period the new limit applies to: 1 August 2024. */
fun b2cThresholdChangedAt(): Long = java.util.Calendar.getInstance().apply {
    clear()
    set(2024, java.util.Calendar.AUGUST, 1, 0, 0, 0)
}.timeInMillis

fun b2cLargeLimitFor(ms: Long): Double =
    if (ms >= b2cThresholdChangedAt()) B2C_LARGE_LIMIT_NEW else B2C_LARGE_LIMIT_OLD

/**
 * B2B by GSTIN. B2C large only when inter-state AND over the limit for that month.
 * Exactly the limit is not large - the threshold is "more than".
 *
 * [invoiceValue] is the value of what was supplied - taxable plus tax - not what the customer
 * paid after a trade-in. A trade-in lowers the payment, not the supply.
 */
fun gstrSection(gstin: String, invoiceValue: Double, interState: Boolean, periodStartMs: Long): String = when {
    gstin.isNotBlank() -> "B2B"
    interState && invoiceValue > b2cLargeLimitFor(periodStartMs) -> "B2C large"
    else -> "B2C small"
}
