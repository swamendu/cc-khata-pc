package com.swamendu.cckhata.domain

import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals

class WordsTest {

    @Test fun theIndianSystemIsUsed() {
        assertEquals("Zero", numberToWords(0))
        assertEquals("Nine", numberToWords(9))
        assertEquals("Nineteen", numberToWords(19))
        assertEquals("Twenty One", numberToWords(21))
        assertEquals("One Hundred", numberToWords(100))
        assertEquals("One Hundred Five", numberToWords(105))
        assertEquals("One Thousand", numberToWords(1_000))
        assertEquals("One Lakh", numberToWords(100_000))
        assertEquals("Twelve Lakh Thirty Four Thousand Five Hundred Sixty Seven", numberToWords(1_234_567))
        assertEquals("One Crore", numberToWords(10_000_000))
    }

    @Test fun theInvoicesAmountReadsAsItIsPrinted() {
        assertEquals("Forty Eight Thousand Four Hundred Ninety Eight Rupees Only",
            amountInWords(48_498.0))
    }

    @Test fun paiseAreSpokenWhenTheyExist() {
        assertEquals("One Rupee Only", amountInWords(1.0))
        assertEquals("Ten Rupees and Fifty Paise Only", amountInWords(10.5))
    }

    @Test fun roundingPaiseToAHundredCarriesIntoTheRupee() {
        // 10.999 must not read as "ten rupees and one hundred paise"
        assertEquals("Eleven Rupees Only", amountInWords(10.999))
    }

    @Test fun theCorrectionDeadlineIsTheNovemberAfterTheFinancialYear() {
        fun d(ms: Long) = SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH).format(java.util.Date(ms))
        val nov2026 = java.util.Calendar.getInstance().apply {
            set(2026, java.util.Calendar.NOVEMBER, 28, 12, 0, 0); set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
        assertEquals("30 Nov 2027", d(creditNoteDeadline(nov2026)),
            "a bill in FY 2026-27 is correctable until 30 Nov 2027")
        val may2026 = java.util.Calendar.getInstance().apply {
            set(2026, java.util.Calendar.MAY, 5, 12, 0, 0); set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
        assertEquals("30 Nov 2027", d(creditNoteDeadline(may2026)))
        val jan2027 = java.util.Calendar.getInstance().apply {
            set(2027, java.util.Calendar.JANUARY, 5, 12, 0, 0); set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
        assertEquals("30 Nov 2027", d(creditNoteDeadline(jan2027)),
            "January 2027 is still FY 2026-27, so its deadline is the same November")
    }
}
