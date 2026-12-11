package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A restore must not look like a freeze. The bar is a real fraction, and the total is known before
 * the first row is written.
 */
class RestoreProgressTest {

    private val file: File = File.createTempFile("cckhata-rp", ".db")

    @AfterTest fun cleanUp() {
        file.delete()
        File(file.absolutePath + "-wal").delete()
        File(file.absolutePath + "-shm").delete()
    }

    @Test fun itStartsStopped() {
        val p = RestoreProgress()
        assertTrue(!p.running)
        assertEquals(0f, p.state.fraction)
    }

    @Test fun theTotalIsKnownBeforeAnyRowIsWritten() {
        val p = RestoreProgress()
        p.begin("Reading the file", 500)
        assertEquals(500, p.state.total, "the file said how many rows it holds")
        assertEquals(0, p.state.done)
        assertTrue(p.running)
    }

    @Test fun rowsAreEightyFivePercentOfTheBar() {
        val p = RestoreProgress()
        p.begin("Reading the file", 100)
        for (i in 1..100) p.tick()
        assertEquals(85, p.state.done, "the last fifteen per cent is the rebuild that follows")
        assertEquals(0.85f, p.state.fraction, 0.01f)
    }

    @Test fun itDoesNotPublishEveryRow() {
        val p = RestoreProgress()
        p.begin("Reading the file", 1000)
        p.tick()                       // 1 - not published
        assertEquals(0, p.state.done, "one row is not worth a redraw")
        for (i in 2..25) p.tick()
        assertEquals(25 * 85 / 100, p.state.done, "the twenty-fifth is")
    }

    @Test fun theLastRowIsAlwaysPublished() {
        val p = RestoreProgress()
        p.begin("Reading the file", 10)
        for (i in 1..10) p.tick()
        assertTrue(p.state.done > 0, "the bar reaches its end even when ten is not a multiple of twenty-five")
    }

    @Test fun aPhaseChangeKeepsWhatIsAlreadyDone() {
        val p = RestoreProgress()
        p.begin("Reading the file", 100)
        for (i in 1..50) p.tick()
        val before = p.state.done
        p.step("Rebuilding the customers")
        assertEquals(before, p.state.done, "the bar does not jump back")
        assertEquals("Rebuilding the customers", p.state.step)
    }

    @Test fun theEndStopsIt() {
        val p = RestoreProgress()
        p.begin("Reading the file", 100)
        for (i in 1..100) p.tick()
        p.end()
        assertTrue(!p.running)
        assertEquals(0f, p.state.fraction)
    }

    @Test fun anEmptyFileStillRunsAndEnds() {
        val p = RestoreProgress()
        p.begin("Reading the file", 0)
        assertEquals(1, p.state.total, "a zero total would divide by zero")
        p.tick()
        p.end()
        assertTrue(!p.running)
    }

    @Test fun aRealRestoreReportsItsRows() {
        val db = Db.open(file.absolutePath)
        try {
            Schema.create(db)
            Schema.migrateToPaise(db)
            db.update("INSERT INTO branches(code,name,state,series,nextSerial,gstin) VALUES('S01','M','21','S01',1,'21X')")
            val json = Backup.toJson(db)
            val p = RestoreProgress()
            val r = Backup.fromJson(db, json, p)
            assertTrue(p.state.total > 0, "the file said how many rows it holds")
            assertTrue(r.counts.isNotEmpty())
            p.end()
            assertTrue(!p.running)
        } finally { db.close() }
    }
}
