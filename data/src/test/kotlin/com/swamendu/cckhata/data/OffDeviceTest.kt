package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The copy that leaves the computer. A copy on the same disk survives a mistake, not a dead disk.
 */
class OffDeviceTest {

    private val file: File = File.createTempFile("cckhata-off", ".db")

    @AfterTest fun cleanUp() {
        file.delete()
        File(file.absolutePath + "-wal").delete()
        File(file.absolutePath + "-shm").delete()
    }

    private fun open(): Db {
        val db = Db.open(file.absolutePath)
        Schema.create(db)
        Schema.migrateToPaise(db)
        return db
    }

    @Test fun aShopThatHasNeverCopiedIsAskedAtOnce() {
        val db = open()
        try {
            assertTrue(OffDevice.isDue(db, 1_800_000_000_000L), "there is no copy anywhere else")
            assertEquals(-1, OffDevice.daysAgo(db, 1_800_000_000_000L))
            assertTrue(OffDevice.line(db, 1_800_000_000_000L).contains("does not survive a dead disk"))
        } finally { db.close() }
    }

    @Test fun aCopyTodayMeansNothingIsDue() {
        val db = open()
        try {
            val now = 1_800_000_000_000L
            OffDevice.markDone(db, now)
            assertTrue(!OffDevice.isDue(db, now + 3600_000L), "an hour later there is nothing to ask")
            assertEquals(0, OffDevice.daysAgo(db, now + 3600_000L))
            assertTrue(OffDevice.line(db, now + 3600_000L).contains("today"))
        } finally { db.close() }
    }

    @Test fun aWeekLaterItAsksAgain() {
        val db = open()
        try {
            val now = 1_800_000_000_000L
            OffDevice.markDone(db, now)
            assertTrue(!OffDevice.isDue(db, now + 6L * 24 * 3600 * 1000), "six days is still fine")
            assertTrue(OffDevice.isDue(db, now + 8L * 24 * 3600 * 1000), "eight days is not")
            assertEquals(8, OffDevice.daysAgo(db, now + 8L * 24 * 3600 * 1000))
        } finally { db.close() }
    }

    @Test fun snoozingPutsItOffForAWeek() {
        val db = open()
        try {
            val now = 1_800_000_000_000L
            OffDevice.snooze(db, now)
            assertTrue(!OffDevice.isDue(db, now + 3L * 24 * 3600 * 1000), "not now means not now")
            assertTrue(OffDevice.isDue(db, now + 8L * 24 * 3600 * 1000), "but a week later, yes")
        } finally { db.close() }
    }

    @Test fun copyingAgainClearsTheSnooze() {
        val db = open()
        try {
            val now = 1_800_000_000_000L
            OffDevice.snooze(db, now)
            OffDevice.markDone(db, now + 1000)
            assertTrue(!OffDevice.isDue(db, now + 2L * 24 * 3600 * 1000), "done beats snoozed")
        } finally { db.close() }
    }

    @Test fun aFolderInsideTheDataFolderIsNotOffTheComputer() {
        val root = File(System.getProperty("java.io.tmpdir"), "cckhata-root")
        assertTrue(!OffDevice.isOffDevice(File(root, "backup.pkh"), root), "same folder, same disk")
        assertTrue(!OffDevice.isOffDevice(File(root, "sub/backup.pkh"), root), "a subfolder is still here")
    }

    @Test fun somewhereElseIsOffTheComputer() {
        val root = File(System.getProperty("java.io.tmpdir"), "cckhata-root")
        val elsewhere = File(System.getProperty("java.io.tmpdir"), "pen-drive/backup.pkh")
        assertTrue(OffDevice.isOffDevice(elsewhere, root), "outside the shop's folder")
    }
}
