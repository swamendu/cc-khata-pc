package com.swamendu.cckhata.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GstinTest {

    @Test fun aRealGstinPasses() {
        // the number typed into the setup screen on 16 December 2026
        assertTrue(Gstin.isValid("29AAACH7409R1ZX"))
        assertNull(Gstin.problem("29AAACH7409R1ZX"))
    }

    @Test fun oneWrongCharacterIsCaught() {
        // the same number with a 1 turned into a 2 - still 15 characters, still State 29
        assertFalse(Gstin.isValid("29AAACH7409R2ZW"))
        val why = Gstin.problem("29AAACH7409R2ZW")
        assertNotNull(why)
        assertTrue(why!!.contains("should be"), why)
    }

    @Test fun theCheckDigitIsTheOneThatBelongs() {
        assertEquals('X', Gstin.checkDigit("29AAACH7409R1Z"))
    }

    @Test fun aShortNumberIsRefused() {
        assertFalse(Gstin.isValid("29AAACH7409R1Z"))
        assertTrue(Gstin.problem("29AAACH7409R1Z")!!.contains("15 characters"))
    }

    @Test fun aBadCharacterIsRefused() {
        assertFalse(Gstin.isValid("29AAACH7409R1Z-"))
    }
}
