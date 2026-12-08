package com.swamendu.cckhata.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The pincode directory has to load from the packaged resources, not from the source tree.
 * A missing or unreadable file would leave the State box silently manual, so this is checked.
 */
class PincodesTest {

    @Test fun theDirectoryLoads() {
        val hit = Pincodes.exact("753003")
        assertTrue(hit != null, "the 19,000-row directory must be on the classpath")
        assertEquals("21", hit?.state, "753003 is Odisha")
        assertTrue(hit?.district?.isNotBlank() == true, "and it carries a district for the print")
    }

    @Test fun aDelhiPincodeAnswersDelhi() {
        assertEquals("07", Pincodes.exact("110001")?.state)
    }

    @Test fun aKolkataPincodeAnswersWestBengal() {
        assertEquals("19", Pincodes.exact("700001")?.state)
    }

    @Test fun thePrefixTableNarrowsAState() {
        val c = Pincodes.candidates("753999")
        assertTrue(c.contains("21"), "the 753 prefix belongs to Odisha, got " + c)
    }

    @Test fun nonsenseGivesNothingRatherThanAGuess() {
        assertEquals(null, Pincodes.exact("000000"))
        assertEquals(null, Pincodes.exact("7530"), "four digits is not a pincode")
        assertTrue(Pincodes.candidates("1").isEmpty())
    }

    @Test fun theWholeRuleWorksAgainstTheRealDirectory() {
        val p = com.swamendu.cckhata.domain.resolvePlaceOfSupply("753003", "", "", "21", Pincodes)
        assertEquals("21", p.state)
        assertEquals("pincode", p.source)
        assertTrue(p.district.isNotBlank())
    }
}
