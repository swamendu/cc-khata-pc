package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** PP-4.2: a paired phone survives a restart, and a revoked one stays out. */
class DevicesTest {

    private val file: File = File.createTempFile("cckhata-devices", ".db")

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

    @Test fun onlyTheHashIsStored() {
        val db = open()
        try {
            val token = "abcdef0123456789abcdef0123456789"
            Devices.pair(db, "Counter phone", token)
            val raw = db.query("SELECT tokenHash FROM devices").first()["tokenHash"] as String
            assertEquals(64, raw.length, "a SHA-256 hash")
            assertTrue(!raw.contains(token), "the token itself must never be in the database")
            assertEquals(Devices.hash(token), raw)
        } finally { db.close() }
    }

    @Test fun aPairedTokenIsFoundAndAnUnknownOneIsNot() {
        val db = open()
        try {
            val token = "0123456789abcdef0123456789abcdef"
            Devices.pair(db, "Pixel", token)
            val d = Devices.find(db, token)
            assertEquals("Pixel", d?.name)
            assertNull(Devices.find(db, "not-a-real-token"), "an unknown token is nobody")
            assertNull(Devices.find(db, ""), "a blank token is nobody")
        } finally { db.close() }
    }

    @Test fun pairingSurvivesARestart() {
        val token = "11111111111111111111111111111111"
        val first = open()
        try { Devices.pair(first, "Pixel", token) } finally { first.close() }

        val second = open()
        try {
            assertEquals("Pixel", Devices.find(second, token)?.name,
                "a paired phone does not have to pair again after a restart")
        } finally { second.close() }
    }

    @Test fun aRevokedDeviceIsRefusedImmediately() {
        val db = open()
        try {
            val token = "22222222222222222222222222222222"
            val id = Devices.pair(db, "Old phone", token)
            assertEquals(1, Devices.active(db))
            Devices.revoke(db, id)
            assertNull(Devices.find(db, token), "a revoked device is refused")
            assertEquals(0, Devices.active(db))
        } finally { db.close() }
    }

    @Test fun seeingADeviceUpdatesTheTime() {
        val db = open()
        try {
            val token = "33333333333333333333333333333333"
            val id = Devices.pair(db, "Pixel", token, 1000L)
            Devices.touch(db, id, 5000L)
            // the test keeps its own clock: a device seen at 5000 is fresh at 5001, not in 2026
            assertEquals(5000L, Devices.find(db, token, 5001L)?.lastSeenMs)
        } finally { db.close() }
    }
}
