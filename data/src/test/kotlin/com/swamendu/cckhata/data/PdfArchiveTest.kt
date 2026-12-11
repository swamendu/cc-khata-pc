package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The invoice as it was actually issued, so a reprint is the original rather than a fresh rendering
 * that happens to look the same.
 */
class PdfArchiveTest {

    private val file: File = File.createTempFile("cckhata-pdf", ".db")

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

    private fun pdf(tag: String) = ("%PDF-1.4 " + tag + " body").toByteArray()

    @Test fun whatWasKeptComesBackExactly() {
        val db = open()
        try {
            val bytes = pdf("first")
            assertTrue(PdfArchive.store(db, "S01/2627/00001", bytes, 1_800_000_000_000L))
            val back = PdfArchive.get(db, "S01/2627/00001")
            assertTrue(back != null && back.contentEquals(bytes), "byte for byte, not nearly")
        } finally { db.close() }
    }

    @Test fun theHashIsTheProof() {
        val db = open()
        try {
            val a = pdf("one")
            val b = pdf("two")
            PdfArchive.store(db, "S01/2627/00001", a)
            assertEquals(PdfArchive.sha(a), PdfArchive.sha(PdfArchive.get(db, "S01/2627/00001")!!),
                "the kept copy hashes to what was stored")
            assertTrue(PdfArchive.sha(a) != PdfArchive.sha(b), "and a different rendering is a different hash")
        } finally { db.close() }
    }

    @Test fun storingAgainReplacesRatherThanDuplicating() {
        val db = open()
        try {
            PdfArchive.store(db, "S01/2627/00001", pdf("first"))
            PdfArchive.store(db, "S01/2627/00001", pdf("second"))
            assertEquals(1, PdfArchive.count(db))
            assertTrue(PdfArchive.get(db, "S01/2627/00001")!!.contentEquals(pdf("second")))
        } finally { db.close() }
    }

    @Test fun aBillWithNoKeptCopySaysNothingRatherThanGuessing() {
        val db = open()
        try {
            assertNull(PdfArchive.get(db, "S01/2627/99999"))
            assertTrue(!PdfArchive.has(db, "S01/2627/99999"))
        } finally { db.close() }
    }

    @Test fun onlyTheNewestAreKept() {
        val db = open()
        try {
            for (i in 1..12) PdfArchive.store(db, "S01/2627/000" + (10 + i), pdf("p" + i), 1_800_000_000_000L + i)
            assertEquals(12, PdfArchive.count(db))
            val dropped = PdfArchive.prune(db, keep = 5)
            assertEquals(7, dropped)
            assertEquals(5, PdfArchive.count(db))
            assertTrue(PdfArchive.has(db, "S01/2627/00022"), "the newest stay")
            assertTrue(!PdfArchive.has(db, "S01/2627/00011"), "the oldest go")
        } finally { db.close() }
    }

    @Test fun anEmptyInvoiceNumberIsRefused() {
        val db = open()
        try {
            assertTrue(!PdfArchive.store(db, "  ", pdf("x")), "say which bill")
            assertTrue(!PdfArchive.store(db, "S01/2627/00001", ByteArray(0)), "there is nothing to keep")
        } finally { db.close() }
    }

    @Test fun clearingTakesThemAll() {
        val db = open()
        try {
            PdfArchive.store(db, "S01/2627/00001", pdf("a"))
            PdfArchive.store(db, "S01/2627/00002", pdf("b"))
            assertEquals(2, PdfArchive.clear(db))
            assertEquals(0, PdfArchive.count(db))
        } finally { db.close() }
    }

    @Test fun theArchiveIsNotCarriedInABackup() {
        val db = open()
        try {
            PdfArchive.store(db, "S01/2627/00001", pdf("a"))
            val json = Backup.toJson(db)
            assertTrue(!json.contains("bill_pdfs"), "a bill can always be rebuilt; thousands of PDFs cannot be carried")
        } finally { db.close() }
    }
}
