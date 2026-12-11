package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The copy a shop carries on a pen drive.
 *
 * The app runs in WAL mode, so `shop.db` on its own is not the book - everything billed since the
 * last checkpoint is in `shop.db-wal` beside it. Copying the one file loses the recent invoices,
 * which is the quietest way to lose a day's sales.
 */
class PenDriveTest {

    private val root: File = File.createTempFile("cckhata-pen", "").also { it.delete(); it.mkdirs() }

    @AfterTest fun cleanUp() { root.deleteRecursively() }

    private fun open(name: String = "shop.db"): Db {
        val db = Db.open(File(root, name).absolutePath)
        Schema.create(db)
        Schema.migrateToPaise(db)
        return db
    }

    private fun bill(db: Db, ms: Long, inv: String) {
        db.update(
            """INSERT INTO bills(ms, quote, inv, date, buyer, bphone, bstate, baddr1, taxable, cgst,
               sgst, igst, tax, total, paid, balance, cash, upi, card, lines, cancelled, branch)
               VALUES(?,0,?,'01/01/2026','Ramesh','9820000001','21','College Street',?,0,0,0,0,?,?,0,?,0,0,'[]',0,'S01')""",
            ms, inv, 11800_00L, 11800_00L, 11800_00L, 11800_00L
        )
    }

    @Test fun theSnapshotIsOneFileWithNoSidecars() {
        val db = open()
        try {
            bill(db, 1000L, "S01/2627/00001")
            val out = File(root, "copy.db")
            val r = PenDrive.snapshot(db, out)
            assertTrue(r.ok, r.note)
            assertTrue(out.exists(), "the file is there")
            assertEquals(1, r.bills, "and it holds the bill")
            assertTrue(!File(out.absolutePath + "-wal").exists(), "no sidecar beside the copy")
            assertTrue(!File(out.absolutePath + "-shm").exists())
        } finally { db.close() }
    }

    @Test fun theSnapshotOpensOnItsOwn() {
        val db = open()
        try {
            bill(db, 1000L, "S01/2627/00001")
            bill(db, 2000L, "S01/2627/00002")
            val out = File(root, "copy.db")
            assertTrue(PenDrive.snapshot(db, out).ok)

            val copy = Db.open(out.absolutePath)
            try {
                val n = (copy.query("SELECT COUNT(*) AS n FROM bills").first()["n"] as Number).toInt()
                assertEquals(2, n, "both bills travel with the file")
                assertEquals("ok", copy.query("PRAGMA quick_check").first().values.first().toString().lowercase())
            } finally { copy.close() }
        } finally { db.close() }
    }

    @Test fun aSecondSnapshotReplacesTheFirst() {
        val db = open()
        try {
            bill(db, 1000L, "S01/2627/00001")
            val out = File(root, "copy.db")
            assertTrue(PenDrive.snapshot(db, out).ok)
            bill(db, 2000L, "S01/2627/00002")
            val second = PenDrive.snapshot(db, out)
            assertTrue(second.ok, second.note)
            assertEquals(2, second.bills, "the newer copy, not the older one")
        } finally { db.close() }
    }

    @Test fun itSaysHowBigTheCopyIs() {
        val db = open()
        try {
            bill(db, 1000L, "S01/2627/00001")
            val r = PenDrive.snapshot(db, File(root, "copy.db"))
            assertTrue(r.bytes > 0)
            assertTrue(PenDrive.describe(r).contains("copy this file"), PenDrive.describe(r))
        } finally { db.close() }
    }

    @Test fun aChecksumComesBackForTheFile() {
        val db = open()
        try {
            bill(db, 1000L, "S01/2627/00001")
            val r = PenDrive.snapshot(db, File(root, "copy.db"))
            assertEquals(64, r.checksum.length, "a sha-256, so a bad pen drive can be caught")
        } finally { db.close() }
    }

    @Test fun sidecarsAreReportedAndCanBeCleared() {
        val dbFile = File(root, "shop.db")
        val db = Db.open(dbFile.absolutePath)
        try {
            Schema.create(db); Schema.migrateToPaise(db)
            bill(db, 1000L, "S01/2627/00001")
            // in WAL mode the sidecars exist while the book is open
            assertTrue(PenDrive.sidecarsPresent(dbFile).isNotEmpty(),
                "WAL means the book is more than one file - this is why a plain copy is unsafe")
        } finally { db.close() }
        val removed = PenDrive.clearSidecars(dbFile)
        assertTrue(PenDrive.sidecarsPresent(dbFile).isEmpty(), "cleared: " + removed)
    }
}
