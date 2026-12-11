package com.swamendu.cckhata.data

import java.io.File
import java.util.concurrent.CancellationException
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Reading a result set without building a list of it.
 *
 * The list-of-maps habit costs about 1.4 KB a row and hides a type trap: JDBC hands back an
 * `Integer` below two thousand crore paise and a `Long` above it, so a cast that works all year
 * fails on the one big bill. These tests hold both.
 */
class RowCursorTest {

    private val file: File = File.createTempFile("cckhata-cursor", ".db")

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

    private fun bill(db: Db, ms: Long, inv: String, total: Long) {
        db.update(
            """INSERT INTO bills(ms, quote, inv, date, buyer, bphone, bstate, baddr1, taxable, cgst,
               sgst, igst, tax, total, paid, balance, cash, upi, card, lines, cancelled, branch)
               VALUES(?,0,?,'01/01/2026','Ramesh','9820000001','21','College Street',?,0,0,0,0,?,?,0,?,0,0,'[]',0,'S01')""",
            ms, inv, total, total, total, total
        )
    }

    @Test fun itHandsEveryRowOverOneAtATime() {
        val db = open()
        try {
            for (i in 1..5) bill(db, i * 1000L, "S01/2627/0000" + i, 11800_00L)
            var seen = 0
            val n = db.each("SELECT inv FROM bills ORDER BY ms") { seen++ }
            assertEquals(5L, n, "the count comes back")
            assertEquals(5, seen, "and every row was visited")
        } finally { db.close() }
    }

    @Test fun aLargeNumberIsReadAsALongNotAnInt() {
        val db = open()
        try {
            // 2,14,74,83,648 rupees in paise - past Integer.MAX_VALUE, where getObject switches type
            val big = 2_147_483_648_00L
            bill(db, 1000L, "S01/2627/00001", big)
            var got = 0L
            db.each("SELECT total FROM bills") { got = it.long("total") }
            assertEquals(big, got, "a big bill reads as a Long, never a crashed cast")
        } finally { db.close() }
    }

    @Test fun aMissingValueComesBackAsNullNotZero() {
        val db = open()
        try {
            bill(db, 1000L, "S01/2627/00001", 11800_00L)
            var missing: String? = "not read"
            db.each("SELECT NULL AS n, 'x' AS v FROM bills") { missing = it.stringOrNull("n") }
            assertEquals(null, missing, "absent is absent, not an empty string")
        } finally { db.close() }
    }

    @Test fun aColumnThatIsNotThereSaysSo() {
        val db = open()
        try {
            bill(db, 1000L, "S01/2627/00001", 11800_00L)
            var message = ""
            try { db.each("SELECT inv FROM bills") { it.long("total") } }
            catch (e: Exception) { message = e.message ?: "" }
            assertTrue(message.contains("No column"), message)
        } finally { db.close() }
    }

    @Test fun theRowCannotBeKeptAfterTheBlock() {
        val db = open()
        try {
            bill(db, 1000L, "S01/2627/00001", 11800_00L)
            var kept: RowCursor? = null
            db.each("SELECT inv FROM bills") { kept = it }
            var message = ""
            try { kept!!.string("inv") } catch (e: Exception) { message = e.message ?: "" }
            assertTrue(message.contains("no longer valid"), message)
        } finally { db.close() }
    }

    @Test fun aCancelStopsTheWalk() {
        val db = open()
        try {
            for (i in 1..2000) bill(db, i * 1000L, "S01/2627/" + String.format("%05d", i), 100_00L)
            val flag = AtomicBoolean(false)
            var seen = 0
            var cancelled = false
            try {
                db.each("SELECT inv FROM bills", cancelled = flag) {
                    seen++
                    if (seen == 100) flag.set(true)
                }
            } catch (e: CancellationException) { cancelled = true }
            assertTrue(cancelled, "the walk was stopped")
            assertTrue(seen < 2000, "and it did not read everything: " + seen)
        } finally { db.close() }
    }

    @Test fun anExceptionInsideTheBlockLeavesTheConnectionUsable() {
        val db = open()
        try {
            for (i in 1..10) bill(db, i * 1000L, "S01/2627/" + String.format("%05d", i), 100_00L)
            try {
                db.each("SELECT inv FROM bills") { throw IllegalStateException("boom") }
            } catch (e: IllegalStateException) { }
            val n = (db.query("SELECT COUNT(*) AS n FROM bills").first()["n"] as Number).toInt()
            assertEquals(10, n, "the statement was closed, the connection still works")
        } finally { db.close() }
    }

    @Test fun theGstrCsvStillAddsUpWhenStreamed() {
        val db = open()
        try {
            bill(db, 1_800_000_000_000L, "S01/2627/00001", 11800_00L)
            bill(db, 1_800_000_000_001L, "S01/2627/00002", 23600_00L)
            val csv = Gstr1Table.exportCsv(db, 1_799_000_000_000L, 1_801_000_000_000L)
            assertTrue(csv.lines().size >= 3, "a header and two bills")
            assertTrue(csv.contains("S01/2627/00001"), "the invoice numbers are in it")
        } finally { db.close() }
    }
}
