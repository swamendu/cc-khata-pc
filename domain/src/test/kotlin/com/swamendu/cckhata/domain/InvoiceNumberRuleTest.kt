package com.swamendu.cckhata.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Rule 46(b) and Rule 53(1A)(c): a consecutive serial number not exceeding sixteen characters,
 * letters or numerals or '-' or '/', unique for a financial year.
 *
 * The e-invoice portal adds two more that a shop above the turnover threshold meets: the number
 * may not begin with 0, '/' or '-', and it may not contain a lower-case letter.
 */
class InvoiceNumberRuleTest {

    @Test fun theInvoiceNumberFitsTheRule() {
        val n = InvoiceNumber.format("S01", "2627", 1)
        assertEquals("S01/2627/00001", n)
        assertEquals(14, n.length)
        assertTrue(InvoiceNumber.isValid(n))
    }

    @Test fun itNeverExceedsSixteenWhateverTheSerial() {
        for (s in listOf(1, 9, 99, 999, 9999, 99999)) {
            val n = InvoiceNumber.format("S01", "2627", s)
            assertTrue(n.length <= 16, "serial $s gives $n")
        }
    }

    @Test fun theAllowedCharactersAreTheOnesTheRuleNames() {
        assertTrue(InvoiceNumber.isValid("S01/2627/00001"))
        assertTrue(InvoiceNumber.isValid("A-1/2627/00001"))
        assertFalse(InvoiceNumber.isValid("S01*2627*00001"), "an asterisk is not allowed")
        assertFalse(InvoiceNumber.isValid("S01 2627 00001"), "nor a space")
        assertFalse(InvoiceNumber.isValid("S01#2627#00001"), "nor a hash")
        assertFalse(InvoiceNumber.isValid("S01/2627/0000112345"), "seventeen characters is too many")
    }

    @Test fun itNeverBeginsWithZeroSlashOrHyphen() {
        // the portal rejects a leading 0, / or -
        for (code in listOf("S01", "S99", "A01")) {
            val n = InvoiceNumber.format(code, "2627", 1)
            assertFalse(n.startsWith("0") || n.startsWith("/") || n.startsWith("-"), n)
            assertTrue(n.first().isLetter(), "it begins with a letter: $n")
        }
    }

    @Test fun itCarriesNoLowerCase() {
        val n = InvoiceNumber.format("S01", "2627", 1)
        assertTrue(n.none { it.isLowerCase() }, "the portal rejects lower case: $n")
    }

    @Test fun theYearIsTheFinancialYearOfTheDateNotTheClock() {
        assertEquals("2627", InvoiceNumber.financialYear(2026, 12), "December 2026 is FY 2026-27")
        assertEquals("2627", InvoiceNumber.financialYear(2027, 3), "March 2027 is still FY 2026-27")
        assertEquals("2728", InvoiceNumber.financialYear(2027, 4), "April 2027 starts FY 2027-28")
    }

    @Test fun aSerialOutOfRangeIsRefused() {
        var threw = false
        try { InvoiceNumber.format("S01", "2627", 100000) } catch (e: Exception) { threw = true }
        assertTrue(threw, "a six digit serial would overflow the number")
    }

    @Test fun anOutletCodeWithAColonIsRefusedByTheCheck() {
        var threw = false
        try { InvoiceNumber.format("S:1", "2627", 1) } catch (e: Exception) { threw = true }
        assertTrue(threw, "a colon is not a character Rule 46 allows")
    }
}
