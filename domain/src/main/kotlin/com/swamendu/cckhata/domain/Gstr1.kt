package com.swamendu.cckhata.domain

const val B2C_LARGE_LIMIT = 250000.0

/**
 * B2B by GSTIN. B2C large only when inter-state AND over 2.5 lakh.
 * Exactly 2.5 lakh is not large - the threshold is "more than".
 */
fun gstrSection(gstin: String, total: Double, interState: Boolean): String = when {
    gstin.isNotBlank() -> "B2B"
    interState && total > B2C_LARGE_LIMIT -> "B2C large"
    else -> "B2C small"
}
