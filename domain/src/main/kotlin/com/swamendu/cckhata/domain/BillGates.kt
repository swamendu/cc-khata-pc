package com.swamendu.cckhata.domain

import java.util.Locale

/** Above this taxable value, an unregistered buyer must be named, addressed and in a State. */
const val GATE_46E = 50_000.0

/** Above this total, the buyer's PAN - or a Form 97 declaration where they have none. */
const val GATE_159 = 200_000.0

/** A PAN is five letters, four digits, one letter. */
fun panLooksValid(pan: String): Boolean =
    pan.trim().uppercase(Locale.ENGLISH).matches(Regex("[A-Z]{5}[0-9]{4}[A-Z]"))

/**
 * The two gates, ported from `billGateProblems` in the Android app.
 *
 * These are not warnings. Above these thresholds an invoice would be short of a particular the
 * law requires, so the bill is not written at all. Empty means the bill may proceed; each entry is
 * a sentence to put in front of the counter.
 */
fun billGateProblems(
    taxableRupees: Double,
    totalRupees: Double,
    buyerName: String,
    buyerAddr: String,
    buyerState: String,
    buyerGst: String,
    pan: String,
    form97: Boolean
): List<String> {
    val out = mutableListOf<String>()
    val unregistered = buyerGst.trim().isBlank()

    if (unregistered && taxableRupees >= GATE_46E) {
        if (buyerName.trim().isBlank()) {
            out.add("Rule 46(e): the buyer's name is needed above \u20B950,000 to an unregistered buyer.")
        }
        if (buyerAddr.trim().isBlank()) {
            out.add("Rule 46(e): the buyer's address is needed above \u20B950,000 to an unregistered buyer.")
        }
        val st = buyerState.trim().filter { it.isDigit() }
        if (st.length != 2) {
            out.add("Rule 46(e): the State code (two digits) is needed above \u20B950,000 to an unregistered buyer.")
        }
    }

    if (totalRupees > GATE_159) {
        val hasPan = panLooksValid(pan)
        if (!hasPan && !form97) {
            out.add("Rule 159: any sale over \u20B92,00,000 needs the buyer's PAN, or a Form 97 declaration where they have none.")
        } else if (!hasPan && form97 && pan.trim().isNotBlank()) {
            out.add("Rule 159: the PAN does not look like a PAN (AAAAA9999A). Clear it or correct it.")
        }
    }
    return out
}
