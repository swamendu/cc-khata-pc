package com.swamendu.cckhata.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PairingTest {

    @Test fun aCodeIsSixDigits() {
        repeat(50) {
            val c = Pairing.newCode()
            assertEquals(6, c.length, "a pairing code is six characters")
            assertTrue(c.all { it.isDigit() }, "and only digits, so it can be read aloud")
        }
    }

    @Test fun aTokenIsThirtyTwoHexCharacters() {
        val t = Pairing.newToken()
        assertEquals(32, t.length)
        assertTrue(t.all { it in "0123456789abcdef" })
        assertTrue(t != Pairing.newToken(), "two tokens are never the same")
    }

    @Test fun codesMatchOnlyWhenIdentical() {
        assertTrue(Pairing.matches("123456", "123456"))
        assertTrue(Pairing.matches("123456", " 123456 "))
        assertTrue(!Pairing.matches("123456", "123457"))
        assertTrue(!Pairing.matches("123456", ""))
    }
}
