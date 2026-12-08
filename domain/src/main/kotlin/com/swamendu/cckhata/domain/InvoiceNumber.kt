package com.swamendu.cckhata.domain

/**
 * Rule 46(b): serially numbered, at most sixteen characters, only letters, digits, '-' and '/',
 * unique for a financial year.
 *
 * New scheme: S01/2627/00001  = 3 + 1 + 4 + 1 + 5 = 14 characters.
 *   S01   fixed-width outlet code (S01..S20, S001 for 100+, A001 for 1000+)
 *   2627  financial year
 *   00001 continuous annual serial, 99,999 capacity
 *
 * The date is NOT in the number: a daily component turns every day into its own GSTR-1 Table 13
 * series, which is 600 rows a month at twenty shops. The date lives in the bill row.
 */
object InvoiceNumber {
    const val MAX_CHARS = 16
    private val ALLOWED = Regex("^[A-Za-z0-9/-]+$")

    fun format(outletCode: String, fy: String, serial: Int): String {
        require(outletCode.isNotEmpty()) { "outlet code is empty" }
        require(fy.length == 4 && fy.all { it.isDigit() }) { "financial year must be four digits" }
        require(serial in 1..99999) { "serial out of range: $serial" }
        val n = outletCode + "/" + fy + "/" + serial.toString().padStart(5, '0')
        check(n.length <= MAX_CHARS) { "invoice number exceeds $MAX_CHARS characters: $n" }
        check(isValid(n)) { "invoice number has characters Rule 46(b) does not allow: $n" }
        return n
    }

    fun isValid(number: String): Boolean =
        number.length <= MAX_CHARS && ALLOWED.matches(number)

    /** The financial year label for a date, e.g. 2026-12-08 -> "2627". Never the system clock. */
    fun financialYear(year: Int, month: Int): String {
        val start = if (month >= 4) year else year - 1
        return "%02d%02d".format(start % 100, (start + 1) % 100)
    }
}
