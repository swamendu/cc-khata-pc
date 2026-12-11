package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * What is left behind when the app falls over: a file with the time, the version, the thread, what
 * the screens had failed to read, and the stack - so the shop has something to send.
 */
class CrashLogTest {

    private val root: File = File.createTempFile("cckhata-crash", "").also { it.delete(); it.mkdirs() }

    @AfterTest fun cleanUp() {
        root.deleteRecursively()
        CrashLog.clearNotes()
    }

    private fun boom(): Throwable = try { throw IllegalStateException("the bill was not found") }
    catch (e: Throwable) { e }

    @Test fun theReportSaysWhenWhereAndWhat() {
        val text = CrashLog.report(Thread.currentThread(), boom(), "1.0.0-PP12.3", 1_800_000_000_000L)
        assertTrue(text.contains("cc khata crash report"), "it says what it is")
        assertTrue(text.contains("Version: 1.0.0-PP12.3"), text)
        assertTrue(text.contains("Thread: " + Thread.currentThread().name), text)
        assertTrue(text.contains("IllegalStateException"), "and carries the stack")
        assertTrue(text.contains("the bill was not found"), "with the message, not just the class")
    }

    @Test fun theScreensLastFailuresAreAttached() {
        CrashLog.note("loadBills", "no such column: posState")
        val text = CrashLog.report(Thread.currentThread(), boom(), "1.0.0")
        assertTrue(text.contains("What the screens last failed to read"), text)
        assertTrue(text.contains("loadBills: no such column: posState"), text)
    }

    @Test fun theFileIsWrittenAndNamedAfterTheMoment() {
        val f = CrashLog.save(root, Thread.currentThread(), boom(), "1.0.0", 1_800_000_000_000L)
        assertTrue(f != null && f.exists(), "a file exists")
        assertTrue(f!!.name.startsWith("crash-") && f.name.endsWith(".txt"), f.name)
        assertTrue(f.readText().contains("IllegalStateException"))
        assertTrue(CrashLog.latest(root).contains("crash report"))
    }

    @Test fun onlyTheNewestTenAreKept() {
        var t = 1_800_000_000_000L
        for (i in 1..14) { CrashLog.save(root, Thread.currentThread(), boom(), "1.0.0", t); t += 1000 }
        assertEquals(10, CrashLog.files(root).size, "ten kept, the rest let go")
    }

    @Test fun aHugeStackIsCutRatherThanFillingTheDisk() {
        val deep = RuntimeException("deep", RuntimeException("deeper", boom()))
        val text = CrashLog.report(Thread.currentThread(), deep, "1.0.0")
        assertTrue(text.length <= 40_000, "the report is capped")
    }

    @Test fun clearingTakesThemAllAway() {
        CrashLog.save(root, Thread.currentThread(), boom(), "1.0.0")
        CrashLog.note("x", "y")
        assertEquals(1, CrashLog.clear(root))
        assertTrue(CrashLog.files(root).isEmpty())
        assertTrue(CrashLog.notes().isEmpty())
    }

    @Test fun theNotesDoNotGrowWithoutEnd() {
        for (i in 1..60) CrashLog.note("screen" + i, "failed")
        assertTrue(CrashLog.notes().size <= 40, "a screen failing every second must not fill memory")
    }

    @Test fun installingKeepsThePreviousHandler() {
        val was = Thread.getDefaultUncaughtExceptionHandler()
        try {
            assertTrue(CrashLog.install(root, "1.0.0"))
            assertTrue(Thread.getDefaultUncaughtExceptionHandler() != null, "a handler is in place")
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(was)
        }
    }
}
