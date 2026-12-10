package com.swamendu.cckhata.domain

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class InterStateTest {

    @Test fun aSaleInTheShopsOwnStateIsIntraState() {
        assertFalse(isInterState("21", "21"))
        assertFalse(isInterState("19", "19"), "a Bengal shop selling in Bengal is not inter-state")
        assertFalse(isInterState("29", "29"), "nor a Karnataka shop in Karnataka")
    }

    @Test fun aSaleToAnotherStateIsInterState() {
        assertTrue(isInterState("19", "21"))
        assertTrue(isInterState("21", "19"))
    }

    @Test fun anUnstatedBuyerIsTreatedAsLocal() {
        assertFalse(isInterState("", "21"), "a walk-in at the counter")
        assertFalse(isInterState("", "19"), "in any State, not only Odisha")
    }

    @Test fun anUnstatedSellerIsTreatedAsLocal() {
        assertFalse(isInterState("19", ""))
    }

    @Test fun theOldBugIsGone() {
        // the PC used to compare every sale against the constant "21", so a shop in Bengal
        // billed its own customers IGST
        assertFalse(isInterState("19", "19"), "this was the bug: it used to say inter-state")
    }
}
