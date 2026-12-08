package com.swamendu.cckhata.domain

import kotlin.test.Test
import kotlin.test.assertEquals

class PlaceOfSupplyTest {

    private val pins = object : PincodeSource {
        override fun exact(pin: String): PinHit? = when (pin) {
            "753003" -> PinHit("21", "CUTTACK")
            "700001" -> PinHit("19", "KOLKATA")
            "110001" -> PinHit("07", "CENTRAL DELHI")
            "999999" -> PinHit("21", "")
            else -> null
        }
        override fun candidates(pin: String): Set<String> = when (pin.take(3)) {
            "753" -> setOf("21")
            "700" -> setOf("19")
            "800" -> setOf("10")
            "790" -> setOf("12", "13")   // two States under one prefix
            else -> emptySet()
        }
    }

    @Test fun theGstinDecidesFirst() {
        val p = resolvePlaceOfSupply("700001", "21ABCDE1234F1Z5", "", "21", pins)
        assertEquals("21", p.state, "a registered buyer's GSTIN outranks the delivery pincode")
        assertEquals("gstin", p.source)
    }

    @Test fun anExactPincodeGivesTheStateAndDistrict() {
        val p = resolvePlaceOfSupply("753003", "", "", "21", pins)
        assertEquals("21", p.state)
        assertEquals("pincode", p.source)
        assertEquals("CUTTACK", p.district)
    }

    @Test fun aPrefixWithOneStateIsUsed() {
        val p = resolvePlaceOfSupply("753999", "", "", "21", pins)
        assertEquals("21", p.state)
        assertEquals("prefix", p.source)
    }

    @Test fun aPrefixCoveringTwoStatesProposesNothing() {
        val p = resolvePlaceOfSupply("790001", "", "", "21", pins)
        assertEquals("", p.state, "two States under one prefix must not be guessed")
        assertEquals("ambiguous", p.source)
    }

    @Test fun aTypedStateIsUsedWhenThePincodeIsUnknown() {
        val p = resolvePlaceOfSupply("", "", "19", "21", pins)
        assertEquals("19", p.state)
        assertEquals("typed", p.source)
    }

    @Test fun nothingAtAllFallsBackToTheShop() {
        val p = resolvePlaceOfSupply("", "", "", "21", pins)
        assertEquals("21", p.state)
        assertEquals("assumed", p.source)
    }

    @Test fun aPincodeWithNoDistrictPrintsBlank() {
        val p = resolvePlaceOfSupply("999999", "", "", "21", pins)
        assertEquals("21", p.state)
        assertEquals("", p.district, "a pincode covering many districts carries none")
    }

    @Test fun theStateBoxTakesANameOrACode() {
        assertEquals("21", stateCodeFromName("Odisha"))
        assertEquals("21", stateCodeFromName("odis"))
        assertEquals("21", stateCodeFromName("21"))
        assertEquals(null, stateCodeFromName("zz"))
        assertEquals("Odisha", stateName("21"))
    }

    @Test fun theGstinCarriesTheStateInItsFirstTwoDigits() {
        assertEquals("21", stateFromGstin("21ABCDE1234F1Z5"))
        assertEquals(null, stateFromGstin("99ABCDE1234F1Z5"), "99 is not a State code")
        assertEquals(null, stateFromGstin(""))
    }
}
