package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The database settings that decide what a power cut costs the shop.
 *
 * `synchronous=NORMAL` would be faster and would roll back the last committed invoice on a mains
 * failure - leaving a printed bill with no record and an IMEI gone from stock. A shop with a tired
 * UPS cannot afford that, so this build asks for FULL and this test holds it there.
 */
class DbSettingsTest {

    private val file: File = File.createTempFile("cckhata-prag", ".db")

    @AfterTest fun cleanUp() {
        file.delete()
        File(file.absolutePath + "-wal").delete()
        File(file.absolutePath + "-shm").delete()
    }

    @Test fun theBookIsWrittenAheadSoAReportCanBeReadWhileBilling() {
        val db = Db.open(file.absolutePath)
        try {
            assertEquals("wal", db.settings()["journal_mode"]?.lowercase(), "WAL, so a read never blocks a sale")
        } finally { db.close() }
    }

    @Test fun aPowerCutDoesNotRollBackAPrintedInvoice() {
        val db = Db.open(file.absolutePath)
        try {
            val sync = db.settings()["synchronous"]
            assertTrue(sync == "2" || sync.equals("full", true), "synchronous must be FULL, was " + sync)
        } finally { db.close() }
    }

    @Test fun theCacheIsModestEnoughForAShopPc() {
        val db = Db.open(file.absolutePath)
        try {
            val cache = db.settings()["cache_size"]?.toIntOrNull() ?: 0
            assertEquals(-32768, cache, "32 MB, in kibibytes because the value is negative")
        } finally { db.close() }
    }

    @Test fun bigSortsGoToDiskNotToMemory() {
        val db = Db.open(file.absolutePath)
        try {
            val temp = db.settings()["temp_store"]?.lowercase()
            assertTrue(temp == "1" || temp == "file", "temp_store should be FILE, was " + temp)
        } finally { db.close() }
    }

    @Test fun memoryMappingIsOffOnWindows() {
        val db = Db.open(file.absolutePath)
        try {
            assertEquals("0", db.settings()["mmap_size"], "mmap stops VACUUM truncating and can kill the JVM")
        } finally { db.close() }
    }

    @Test fun foreignKeysAreEnforcedOnEveryConnection() {
        val db = Db.open(file.absolutePath)
        try {
            assertEquals("1", db.settings()["foreign_keys"], "SQLite defaults this off on every open")
        } finally { db.close() }
    }

    @Test fun theHealthCheckReportsTheSettings() {
        val db = Db.open(file.absolutePath)
        try {
            Schema.create(db)
            Schema.migrateToPaise(db)
            val run = HealthCheck.run(db, file.absolutePath, "1.0.0", "test")
            val c = run.checks.firstOrNull { it.name == "The book is durable and concurrent" }
            assertTrue(c != null, "the check is there")
            assertTrue(c!!.ok, "and it passes: " + c.detail)
            assertTrue(c.detail.contains("wal"), c.detail)
        } finally { db.close() }
    }
}
