package com.swamendu.cckhata.domain

import java.util.Calendar

/**
 * A wrong bill from a filed month needs a credit note, not a cancellation.
 * The window closes on 30 November following the financial year.
 * Its own series inside the same sixteen characters, so it can never collide with a bill.
 */
object CreditNote {

    fun deadline(billMs: Long): Long {
        val c = Calendar.getInstance().apply { timeInMillis = billMs }
        val year = c.get(Calendar.YEAR)
        val month = c.get(Calendar.MONTH) + 1
        val fyStart = if (month >= 4) year else year - 1
        return Calendar.getInstance().apply {
            set(Calendar.YEAR, fyStart + 1)
            set(Calendar.MONTH, Calendar.NOVEMBER)
            set(Calendar.DAY_OF_MONTH, 30)
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    fun format(outletCode: String, fy: String, serial: Int): String {
        require(serial in 1..9999) { "credit note serial out of range: $serial" }
        val n = outletCode + "/" + fy + "/C" + serial.toString().padStart(4, '0')
        check(n.length <= InvoiceNumber.MAX_CHARS) { "credit note exceeds sixteen characters: $n" }
        return n
    }
}
