package com.swamendu.cckhata.data

import com.swamendu.cckhata.domain.Role
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** PP-5.1: a person, not a device PIN. */
class UsersTest {

    private val file: File = File.createTempFile("cckhata-users", ".db")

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

    @Test fun aPersonCanBeCreatedAndSignIn() {
        val db = open()
        try {
            Users.create(db, "Ramesh", "1234", Role.OWNER)
            val u = Users.verify(db, "Ramesh", "1234")
            assertEquals("Ramesh", u?.name)
            assertEquals(Role.OWNER, u?.role)
        } finally { db.close() }
    }

    @Test fun theWrongPinIsRefused() {
        val db = open()
        try {
            Users.create(db, "Ramesh", "1234", Role.OWNER)
            assertNull(Users.verify(db, "Ramesh", "4321"), "the wrong PIN opens nothing")
            assertNull(Users.verify(db, "Nobody", "1234"), "an unknown name opens nothing")
        } finally { db.close() }
    }

    @Test fun thePinIsNeverStoredAsItWasTyped() {
        val db = open()
        try {
            Users.create(db, "Ramesh", "1234", Role.OWNER)
            val row = db.query("SELECT salt, hash FROM users").first()
            val hash = row["hash"] as String
            assertEquals(64, hash.length, "a PBKDF2 hash")
            assertTrue(!hash.contains("1234"), "the PIN itself must never be in the database")
            assertTrue((row["salt"] as String).length == 32, "a 16-byte salt")
        } finally { db.close() }
    }

    @Test fun twoPeopleWithTheSamePinGetDifferentHashes() {
        val db = open()
        try {
            Users.create(db, "Ramesh", "1234", Role.OWNER)
            Users.create(db, "Sunita", "1234", Role.CASHIER)
            val hashes = db.query("SELECT hash FROM users").map { it["hash"] as String }.toSet()
            assertEquals(2, hashes.size, "a per-person salt means the same PIN hashes differently")
        } finally { db.close() }
    }

    @Test fun aDeactivatedPersonCannotSignIn() {
        val db = open()
        try {
            val id = Users.create(db, "Sunita", "1234", Role.CASHIER)
            Users.deactivate(db, id)
            assertNull(Users.verify(db, "Sunita", "1234"), "a person who has left cannot sign in")
            assertEquals(0, Users.count(db))
        } finally { db.close() }
    }

    @Test fun aPinMustBeDigitsAndLongEnough() {
        val db = open()
        try {
            var threw = false
            try { Users.create(db, "X", "12", Role.CASHIER) } catch (e: Exception) { threw = true }
            assertTrue(threw, "two digits is not a PIN")

            threw = false
            try { Users.create(db, "Y", "abcd", Role.CASHIER) } catch (e: Exception) { threw = true }
            assertTrue(threw, "letters are not a PIN")
        } finally { db.close() }
    }

    @Test fun signingInRecordsTheTime() {
        val db = open()
        try {
            Users.create(db, "Ramesh", "1234", Role.OWNER, 1000L)
            Users.verify(db, "Ramesh", "1234", 5000L)
            assertEquals(5000L, (db.query("SELECT lastLoginMs FROM users").first()["lastLoginMs"] as Number).toLong())
        } finally { db.close() }
    }
}
