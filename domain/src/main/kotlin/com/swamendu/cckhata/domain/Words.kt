package com.swamendu.cckhata.domain

import java.util.Calendar

/** The Indian system: thousand, lakh, crore - ported from numberToWords in the Android app. */
fun numberToWords(num: Long): String {
    if (num == 0L) return "Zero"
    val u = arrayOf("", "One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight", "Nine",
        "Ten", "Eleven", "Twelve", "Thirteen", "Fourteen", "Fifteen", "Sixteen", "Seventeen",
        "Eighteen", "Nineteen")
    val t = arrayOf("", "", "Twenty", "Thirty", "Forty", "Fifty", "Sixty", "Seventy", "Eighty", "Ninety")
    fun rec(n: Long): String {
        if (n < 20) return u[n.toInt()]
        if (n < 100) return t[(n / 10).toInt()] + " " + u[(n % 10).toInt()]
        if (n < 1000) return u[(n / 100).toInt()] + " Hundred " + rec(n % 100)
        if (n < 100_000) return rec(n / 1000) + " Thousand " + rec(n % 1000)
        if (n < 10_000_000) return rec(n / 100_000) + " Lakh " + rec(n % 100_000)
        return rec(n / 10_000_000) + " Crore " + rec(n % 10_000_000)
    }
    return rec(num).trim().replace(Regex("\\s+"), " ")
}

fun amountInWords(amount: Double): String {
    var rupees = amount.toLong()
    var paise = Math.round((amount - rupees) * 100).toInt()
    if (paise >= 100) { rupees += 1; paise = 0 }
    val rw = if (rupees == 1L) "One Rupee" else numberToWords(rupees) + " Rupees"
    return if (paise == 0) "$rw Only" else "$rw and " + numberToWords(paise.toLong()) + " Paise Only"
}

/**
 * The day after which a bill can only be corrected by a credit note: 30 November of the year
 * following the invoice's financial year. A November 2026 bill is correctable until 30 Nov 2027.
 */
fun creditNoteDeadline(billMs: Long): Long {
    val c = Calendar.getInstance().apply { timeInMillis = billMs }
    val y = c.get(Calendar.YEAR)
    val m = c.get(Calendar.MONTH) + 1
    val fyStart = if (m >= 4) y else y - 1
    return Calendar.getInstance().apply {
        set(Calendar.YEAR, fyStart + 1)
        set(Calendar.MONTH, Calendar.NOVEMBER)
        set(Calendar.DAY_OF_MONTH, 30)
        set(Calendar.HOUR_OF_DAY, 23); set(Calendar.MINUTE, 59)
        set(Calendar.SECOND, 59); set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}
