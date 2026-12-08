package com.swamendu.cckhata.domain

import kotlin.math.ceil

/**
 * Port of netAfterDiscount() from the Android app.
 * Divide by (1 + d/100), then round UP to the rupee.
 * 79,999 at 4% must land on 76,923, never 76,922.
 */
fun netAfterDiscount(gross: Double, discPct: Double, divisor: Boolean = true): Double {
    val d = discPct.coerceIn(0.0, 100.0)
    if (d == 0.0) return gross
    val raw = if (divisor) gross / (1 + d / 100.0) else gross * (1 - d / 100.0)
    return ceil(raw - 1e-9)
}
