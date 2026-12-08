package com.swamendu.cckhata.domain

import kotlin.test.Test
import kotlin.test.assertEquals

class CrmTest {

    @Test fun theSpendBandsAreTheOnesTheAndroidAppUses() {
        assertEquals(0, spendBand(100000.0), "a lakh is the top band")
        assertEquals(1, spendBand(99999.0), "just under a lakh is the second")
        assertEquals(1, spendBand(50000.0))
        assertEquals(3, spendBand(10000.0))
        assertEquals(4, spendBand(9999.0))
        assertEquals(4, spendBand(0.0), "nothing spent is still the last band")
    }

    @Test fun theRecencyBandsAreTheOnesTheAndroidAppUses() {
        assertEquals(0, recencyBand(30), "thirty days is the first column")
        assertEquals(1, recencyBand(31))
        assertEquals(3, recencyBand(365), "a year is the fourth")
        assertEquals(4, recencyBand(366), "a year and a day is older")
    }

    @Test fun aCellShowsAShortFigure() {
        assertEquals("1.2L", shortMoney(Paise.of(120497.0)))
        assertEquals("25k", shortMoney(Paise.of(25000.0)))
        assertEquals("950", shortMoney(Paise.of(950.0)))
    }

    @Test fun everyCustomerLandsInExactlyOneCell() {
        // a boundary that is off by one would put a customer in two cells or none
        for (r in listOf(0.0, 9999.0, 10000.0, 24999.0, 25000.0, 49999.0, 50000.0, 99999.0, 100000.0, 500000.0)) {
            assertEquals(1, (0..4).count { it == spendBand(r) })
        }
        for (d in listOf(0, 30, 31, 90, 91, 180, 181, 365, 366, 5000)) {
            assertEquals(1, (0..4).count { it == recencyBand(d) })
        }
    }

    @Test fun theLetterStripSortsAndCatchesTheRest() {
        assertEquals("R", initialOf("Ramesh"))
        assertEquals("S", initialOf("  sunita"))
        assertEquals("#", initialOf("123 Traders"))
        assertEquals("#", initialOf(""))
    }
}
