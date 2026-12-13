package com.swamendu.cckhata.pc

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The guard must never swallow a keystroke a person meant.
 *
 * A missed gun burst costs one Enter going through as usual. A false positive would eat a real
 * keypress at a counter, so every test here is written to prove the guard is *slow* to accuse.
 */
class ScanGuardTest {

    private fun feed(text: String, gapMs: Long, start: Long = 1000L): ScanGuard.Feed {
        val f = ScanGuard.Feed()
        var t = start
        for (c in text) { f.key(c, t); t += gapMs }
        return f
    }

    @Test fun aGunAtGunSpeedIsABurst() {
        val f = feed("356193625181124", gapMs = 8)
        assertTrue(f.enterIsFromGun(at = 1000L + 8 * 15 + 5), "a 15-digit code in 8 ms steps is a gun")
    }

    @Test fun aPersonTypingIsNeverABurst() {
        val f = feed("356193625181124", gapMs = 120)
        assertFalse(f.enterIsFromGun(at = 1000L + 120 * 15 + 100), "a person's Enter must go through")
    }

    @Test fun oneSlowKeystrokeInTheMiddleMakesItAPerson() {
        val f = ScanGuard.Feed()
        var t = 1000L
        for ((i, c) in "356193625181124".withIndex()) {
            f.key(c, t)
            t += if (i == 7) 400L else 8L          // a hand paused to think
        }
        assertFalse(f.enterIsFromGun(at = t + 5), "one slow keystroke means a person")
    }

    @Test fun aShortRunIsNotACode() {
        val f = feed("3561", gapMs = 5)
        assertFalse(f.enterIsFromGun(at = 1000L + 4 * 5 + 3), "four characters is not an IMEI")
    }

    @Test fun aStaleBurstIsNotACode() {
        val f = feed("356193625181124", gapMs = 8)
        val end = 1000L + 8 * 15
        assertFalse(f.enterIsFromGun(at = end + 5_000), "a burst from five seconds ago is not this Enter")
    }

    @Test fun textWithPunctuationIsNotABarcode() {
        val f = feed("Ramesh Kumar!", gapMs = 6)
        assertFalse(f.enterIsFromGun(at = 1000L + 6 * 13 + 4), "a name is not a code, however fast it arrives")
    }

    @Test fun anEanWithLettersStillCounts() {
        val f = feed("ACC12X99887", gapMs = 9)
        assertTrue(f.enterIsFromGun(at = 1000L + 9 * 11 + 4), "an accessory EAN can carry letters")
    }

    @Test fun theRunIsForgottenAfterAnEnter() {
        val f = feed("356193625181124", gapMs = 8)
        assertTrue(f.enterIsFromGun(at = 1000L + 8 * 15 + 5))
        assertFalse(f.enterIsFromGun(at = 2000L), "a second Enter with nothing typed is not a gun")
    }

    @Test fun aGapOfExactlyTheThresholdIsStillABurst() {
        assertTrue(ScanGuard.isBurst(listOf(35L, 35L, 35L), "12345678", 5L), "35 ms is the boundary and counts")
        assertFalse(ScanGuard.isBurst(listOf(36L, 35L, 35L), "12345678", 5L), "one millisecond over is a person")
    }

    @Test fun theConstantsAreTheOnesTheReportMeasured() {
        assertEquals(35L, ScanGuard.BURST_GAP_MS)
        assertEquals(8, ScanGuard.MIN_LENGTH)
    }
}
