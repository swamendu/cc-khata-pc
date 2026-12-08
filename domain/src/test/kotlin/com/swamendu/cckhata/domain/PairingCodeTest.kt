package com.swamendu.cckhata.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PairingCodeTest {

    @Test fun theRightCodeIsAccepted() {
        val c = PairingCode(code = "123456", issuedMs = 1000)
        assertEquals(PairResult.ACCEPTED, c.tryUse("123456", 2000))
    }

    @Test fun aWrongCodeIsCounted() {
        val c = PairingCode(code = "123456", issuedMs = 1000)
        assertEquals(PairResult.WRONG, c.tryUse("000000", 2000))
        assertEquals(1, c.attempts)
    }

    @Test fun fiveWrongTriesLockItEvenForTheRightCode() {
        val c = PairingCode(code = "123456", issuedMs = 1000)
        repeat(4) { assertEquals(PairResult.WRONG, c.tryUse("000000", 2000)) }
        assertEquals(PairResult.LOCKED, c.tryUse("000000", 2000), "the fifth wrong try locks it")
        assertEquals(PairResult.LOCKED, c.tryUse("123456", 2000), "and the right code is refused too")
        assertTrue(c.isLocked())
    }

    @Test fun itExpires() {
        val c = PairingCode(code = "123456", issuedMs = 1000, ttlMs = 60_000)
        assertEquals(PairResult.EXPIRED, c.tryUse("123456", 62_000), "ten minutes later the code is dead")
        assertTrue(c.isExpired(62_000))
    }

    @Test fun remainingTimeCountsDown() {
        val c = PairingCode(code = "123456", issuedMs = 0, ttlMs = 60_000)
        assertEquals(60_000L, c.remainingMs(0))
        assertEquals(30_000L, c.remainingMs(30_000))
        assertEquals(0L, c.remainingMs(90_000), "never negative")
    }
}
