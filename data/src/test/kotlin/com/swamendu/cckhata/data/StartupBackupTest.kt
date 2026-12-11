package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The copy at launch: once, then not again for twenty hours, and always visible on the dashboard.
 */
class StartupBackupTest {

    private val file: File = File.createTempFile("cckhata-start", ".db")
    private val root: File = File.createTempFile("cckhata-start-root", "").also { it.delete(); it.mkdirs() }

    @AfterTest fun cleanUp() {
        file.delete()
        File(file.absolutePath + "-wal").delete()
        File(file.absolutePath + "-shm").delete()
        root.deleteRecursively()
    }

    private fun open(): Db {
        val db = Db.open(file.absolutePath)
        Schema.create(db)
        Schema.migrateToPaise(db)
        db.update("INSERT INTO branches(code,name,state,series,nextSerial,gstin) VALUES('S01','M','21','S01',1,'21X')")
        return db
    }

    @Test fun theFirstLaunchOfTheDayMakesACopy() {
        val db = open()
        try {
            val said = StartupBackup.runOnce(db, root, 1_800_000_000_000L)
            assertTrue(said != null && said.startsWith("Automatic copy"), said ?: "nothing said")
            assertEquals(1, AutoBackup.files(root).size)
        } finally { db.close() }
    }

    @Test fun theSameDayDoesNotMakeASecond() {
        val db = open()
        try {
            val now = 1_800_000_000_000L
            StartupBackup.runOnce(db, root, now)
            assertNull(StartupBackup.runOnce(db, root, now + 3600_000L), "an hour later there is nothing to do")
            assertEquals(1, AutoBackup.files(root).size)
        } finally { db.close() }
    }

    @Test fun theNextMorningMakesAnother() {
        val db = open()
        try {
            val now = 1_800_000_000_000L
            StartupBackup.runOnce(db, root, now)
            val tomorrow = now + 21L * 3600L * 1000L
            assertTrue(StartupBackup.runOnce(db, root, tomorrow) != null, "twenty-one hours later, yes")
            assertEquals(2, AutoBackup.files(root).size)
        } finally { db.close() }
    }

    @Test fun onlySevenAreKept() {
        val db = open()
        try {
            var t = 1_800_000_000_000L
            for (i in 1..10) { StartupBackup.runOnce(db, root, t); t += 21L * 3600L * 1000L }
            assertEquals(AutoBackup.KEEP, AutoBackup.files(root).size, "seven kept, the rest let go")
        } finally { db.close() }
    }

    @Test fun theDashboardSaysWhenTheLastCopyWas() {
        val db = open()
        try {
            assertTrue(StartupBackup.lastLine(db, root, 1_800_000_000_000L).contains("No automatic copy"),
                "before anything has run, it says so plainly")
            val now = 1_800_000_000_000L
            StartupBackup.runOnce(db, root, now)
            val line = StartupBackup.lastLine(db, root, now + 60_000L)
            assertTrue(line.contains("today"), line)
            assertTrue(line.contains("1 kept"), line)
        } finally { db.close() }
    }

    @Test fun anOldCopyIsCalledOut() {
        val db = open()
        try {
            val now = 1_800_000_000_000L
            StartupBackup.runOnce(db, root, now)
            assertTrue(!StartupBackup.isStale(db, now + 3600_000L), "an hour old is not stale")
            assertTrue(StartupBackup.isStale(db, now + 4L * 24 * 3600 * 1000), "four days old is")
        } finally { db.close() }
    }

    @Test fun theCopyCanBeReadBack() {
        val db = open()
        try {
            val now = 1_800_000_000_000L
            StartupBackup.runOnce(db, root, now)
            val f = AutoBackup.files(root).first()
            assertTrue(f.length() > 0, "the file has something in it")
            assertTrue(f.name.startsWith("auto-") && f.name.endsWith(".pkh"), f.name)
        } finally { db.close() }
    }
}
