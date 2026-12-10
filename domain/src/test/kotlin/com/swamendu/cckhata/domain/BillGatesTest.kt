package com.swamendu.cckhata.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BillGatesTest {

    private fun gates(
        taxable: Double = 0.0, total: Double = 0.0,
        name: String = "Ramesh", addr: String = "College Square", state: String = "21",
        gst: String = "", pan: String = "", form97: Boolean = false
    ) = billGateProblems(taxable, total, name, addr, state, gst, pan, form97)

    @Test fun aSmallBillToAWalkInNeedsNothing() {
        assertTrue(gates(taxable = 1000.0, total = 1180.0).isEmpty())
    }

    @Test fun aRegisteredBuyerSkipsRule46e() {
        assertTrue(gates(taxable = 80000.0, total = 94400.0, gst = "21ATOHY8756F1Z5").isEmpty())
    }

    @Test fun anUnregisteredBuyerOverFiftyThousandMustBeNamed() {
        val p = gates(taxable = 60000.0, total = 70800.0, name = "")
        assertEquals(1, p.size)
        assertTrue(p.first().contains("46(e)"))
        assertTrue(p.first().contains("name"))
    }

    @Test fun anUnregisteredBuyerOverFiftyThousandMustBeAddressed() {
        val p = gates(taxable = 60000.0, total = 70800.0, addr = "")
        assertTrue(p.any { it.contains("address") })
    }

    @Test fun anUnregisteredBuyerOverFiftyThousandMustBeInAState() {
        val p = gates(taxable = 60000.0, total = 70800.0, state = "")
        assertTrue(p.any { it.contains("State code") })
    }

    @Test fun exactlyFiftyThousandIsAlreadyOverTheLine() {
        val p = gates(taxable = 50_000.0, total = 59_000.0, name = "")
        assertTrue(p.isNotEmpty(), "the rule says above 50,000, and 50,000 itself is the boundary")
    }

    @Test fun aSaleOverTwoLakhNeedsAPanOrAForm97() {
        val p = gates(taxable = 180_000.0, total = 212_400.0)
        assertEquals(1, p.size)
        assertTrue(p.first().contains("159"))
    }

    @Test fun aValidPanSatisfiesTheGate() {
        assertTrue(gates(taxable = 180_000.0, total = 212_400.0, pan = "ABCDE1234F").isEmpty())
    }

    @Test fun aForm97SatisfiesTheGateWhenThereIsNoPan() {
        assertTrue(gates(taxable = 180_000.0, total = 212_400.0, form97 = true).isEmpty())
    }

    @Test fun aForm97WithAMalformedPanIsStillRefused() {
        val p = gates(taxable = 180_000.0, total = 212_400.0, pan = "12345", form97 = true)
        assertEquals(1, p.size)
        assertTrue(p.first().contains("does not look like a PAN"))
    }

    @Test fun thePanPatternIsTheRealOne() {
        assertTrue(panLooksValid("abcde1234f"), "case does not matter")
        assertTrue(!panLooksValid("ABCD1234F"), "four letters is not a PAN")
        assertTrue(!panLooksValid("ABCDE12345"), "the last character is a letter")
        assertTrue(!panLooksValid(""))
    }

    @Test fun theThresholdsAreTheLawNotAGuess() {
        assertEquals(50_000.0, GATE_46E)
        assertEquals(200_000.0, GATE_159)
    }
}
