package com.swamendu.cckhata.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VersionTest {

    @Test fun itParsesWhatThisProjectBuilds() {
        val v = Version.parse("1.0.0-PP5.3")
        assertEquals(1, v?.major)
        assertEquals(0, v?.minor)
        assertEquals(0, v?.patch)
        assertEquals("PP5.3", v?.stage)
        assertEquals("1.0.0-PP5.3", v.toString())
    }

    @Test fun numbersDecideNotTheStageLabel() {
        assertTrue(Version.parse("1.0.1-PP5.1")!! > Version.parse("1.0.0-PP5.3")!!,
            "a patch release beats an older stage label")
        assertTrue(Version.parse("1.1.0")!! > Version.parse("1.0.9")!!)
        assertTrue(Version.parse("2.0.0")!! > Version.parse("1.9.9")!!)
    }

    @Test fun junkIsRefused() {
        assertNull(Version.parse("latest"))
        assertNull(Version.parse("1.0"))
        assertNull(Version.parse(""))
        assertNull(Version.parse("1.0.0.0"))
    }

    @Test fun anUnreadableManifestNeverPushesAnUpdate() {
        assertEquals(UpdateDecision.UNREADABLE, updateDecision("1.0.0-PP5.3", "banana"))
        assertEquals(UpdateDecision.UNREADABLE, updateDecision("banana", "1.0.1"))
    }

    @Test fun aNewerVersionIsOfferedAndTheSameIsNot() {
        assertEquals(UpdateDecision.AVAILABLE, updateDecision("1.0.0-PP5.3", "1.0.1-PP5.3"))
        assertEquals(UpdateDecision.UP_TO_DATE, updateDecision("1.0.0-PP5.3", "1.0.0-PP5.3"))
        assertEquals(UpdateDecision.UP_TO_DATE, updateDecision("1.0.1", "1.0.0-PP9.9"),
            "an older build is never offered as an update")
    }
}
