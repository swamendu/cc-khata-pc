package com.swamendu.cckhata.domain

/**
 * The customer grid: how much a person has spent, against how recently they were last seen.
 *
 * The boundaries live here and nowhere else. Two copies of a boundary is how the same customer
 * ends up in two cells, or in none.
 */
fun spendBand(rupees: Double): Int = when {
    rupees >= 100_000 -> 0
    rupees >= 50_000 -> 1
    rupees >= 25_000 -> 2
    rupees >= 10_000 -> 3
    else -> 4
}

fun recencyBand(days: Int): Int = when {
    days <= 30 -> 0
    days <= 90 -> 1
    days <= 180 -> 2
    days <= 365 -> 3
    else -> 4
}

val SPEND_BAND_LABELS = listOf("1L+", "50k+", "25k+", "10k+", "under 10k")
val RECENCY_BAND_LABELS = listOf("30 days", "90 days", "180 days", "1 year", "older")

/** A figure short enough for a grid cell: 1,20,497 becomes 1.2L. */
fun shortMoney(p: Paise): String {
    val r = p.value / 100.0
    return when {
        r >= 100_000 -> String.format(java.util.Locale.ENGLISH, "%.1fL", r / 100_000)
        r >= 1_000 -> String.format(java.util.Locale.ENGLISH, "%.0fk", r / 1_000)
        else -> String.format(java.util.Locale.ENGLISH, "%.0f", r)
    }
}

/** The letter a customer sorts under. Anything that is not a letter goes to "#". */
fun initialOf(name: String): String {
    val c = name.trim().firstOrNull()?.uppercaseChar()
    return if (c != null && c in 'A'..'Z') c.toString() else "#"
}
