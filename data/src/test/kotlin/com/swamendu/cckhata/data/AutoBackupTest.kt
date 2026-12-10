package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AutoBackupTest {

    private val file: File = File.createTempFile("cckhata-auto", ".db")
    private val root: File = File.createTempFile("cckhata-autodir", "").also { it.delete(); it.mkdirs() }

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

    @Test fun aFreshMachineIsDueAtOnce() {
        val db = open()
        try {
            assertTrue(AutoBackup.isDue(db), "nothing has ever been backed up")
        } finally { db.close() }
    }

    @Test fun theCopyIsNotDueAgainForTwentyHours() {
        val db = open()
        try {
            val now = 1_800_000_000_000L
            assertNotNull(AutoBackup.run(db, root, now))
            assertTrue(!AutoBackup.isDue(db, now + 19L * 3600L * 1000L), "nineteen hours is too soon")
            assertTrue(AutoBackup.isDue(db, now + 20L * 3600L * 1000L), "twenty hours is the rule")
        } finally { db.close() }
    }

    @Test fun theCopyIsWrittenWhereItCanBeFound() {
        val db = open()
        try {
            val f = AutoBackup.run(db, root, 1_800_000_000_000L)
            assertNotNull(f)
            assertTrue(f!!.exists() && f.length() > 0, "the file has something in it")
            assertTrue(f.name.startsWith("auto-") && f.name.endsWith(".pkh"))
            assertEquals(1, AutoBackup.files(root).size)
        } finally { db.close() }
    }

    @Test fun onlyTheNewestSevenAreKept() {
        val db = open()
        try {
            val start = 1_800_000_000_000L
            for (i in 0 until 10) {
                AutoBackup.run(db, root, start + i * 60_000L)
            }
            assertEquals(AutoBackup.KEEP, AutoBackup.files(root).size, "the eighth oldest is deleted")
        } finally { db.close() }
    }

    @Test fun runningIfNotDueDoesNothing() {
        val db = open()
        try {
            val now = 1_800_000_000_000L
            AutoBackup.run(db, root, now)
            assertNull(AutoBackup.runIfDue(db, root, now + 3600_000L), "an hour later, nothing to do")
            assertEquals(1, AutoBackup.files(root).size)
        } finally { db.close() }
    }
}
