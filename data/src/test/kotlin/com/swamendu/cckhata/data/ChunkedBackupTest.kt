package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * An encrypted backup that can be opened again, however big the book.
 *
 * AES-GCM carries one tag for a whole message, so the JCE has to hold the entire payload before it
 * can say the file is genuine. At fifty lakh bills that is not a slow restore, it is an impossible
 * one. Cutting the payload into tagged chunks removes the limit - and this holds it removed.
 */
class ChunkedBackupTest {

    private val root: File = File.createTempFile("cckhata-chunk", "").also { it.delete(); it.mkdirs() }

    @AfterTest fun cleanUp() { root.deleteRecursively() }

    private fun open(name: String): Db {
        val db = Db.open(File(root, name).absolutePath)
        Schema.create(db)
        Schema.migrateToPaise(db)
        db.update("INSERT INTO branches(code,name,state,series,nextSerial,gstin) VALUES('S01','M','21','S01',1,'21X')")
        Master.addModel(db, "SAMSUNG", "mobile", "GALAXY", hsn = "85171300")
        return db
    }

    private fun sell(db: Db, serial: String, now: Long) =
        Billing.saveBill(db, "S01", NewBill(
            buyerName = "Ramesh", buyerPhone = "9820000001", buyerState = "21",
            buyerAddr1 = "College Square", cash = 11800.0,
            lines = listOf(NewBillLine(model = "GALAXY", qty = 1.0, rate = 11800.0, cost = 10000.0,
                serial = serial, brand = "SAMSUNG", hsn = "85171300"))), now)

    private fun stock(db: Db, serials: String) = Purchase.receive(db, GrnDraft(
        distributor = "D", invoiceNo = "1", branch = "S01",
        lines = listOf(GrnLine(model = "GALAXY", qty = serials.lines().size.toDouble(),
            costRupees = 10000.0, hsn = "85171300", serials = serials))))

    @Test fun aNewEncryptedBackupUsesTheChunkedFormat() {
        val db = open("a.db")
        try {
            stock(db, "350600000000301")
            sell(db, "350600000000301", 1_800_000_000_000L)
            val f = File(root, "a.pkh")
            Backup.writeFile(db, f, "secret")
            val head = f.inputStream().use { input -> ByteArray(4).also { input.read(it) } }
            assertEquals("PKH2", String(head, Charsets.US_ASCII), "new encrypted files are chunked")
        } finally { db.close() }
    }

    @Test fun aChunkedBackupRestoresWithItsPassword() {
        val db = open("b.db")
        try {
            stock(db, "350600000000301\n350600000000302")
            sell(db, "350600000000301", 1_800_000_000_000L)
            sell(db, "350600000000302", 1_800_000_000_001L)
            val f = File(root, "b.pkh")
            Backup.writeFile(db, f, "secret")

            val fresh = open("b2.db")
            try {
                Backup.readFile(fresh, f, "secret")
                assertEquals(2, (fresh.query("SELECT COUNT(*) AS n FROM bills").first()["n"] as Number).toInt())
            } finally { fresh.close() }
        } finally { db.close() }
    }

    @Test fun aWrongPasswordFailsCleanly() {
        val db = open("c.db")
        try {
            stock(db, "350600000000301")
            sell(db, "350600000000301", 1_800_000_000_000L)
            val f = File(root, "c.pkh")
            Backup.writeFile(db, f, "right")
            val fresh = open("c2.db")
            try {
                var message = ""
                try { Backup.readFile(fresh, f, "wrong") } catch (e: Exception) { message = e.message ?: "" }
                assertTrue(message.contains("wrong password") || message.contains("damaged"), message)
                assertEquals(0, (fresh.query("SELECT COUNT(*) AS n FROM bills").first()["n"] as Number).toInt(),
                    "and nothing was half-written")
            } finally { fresh.close() }
        } finally { db.close() }
    }

    @Test fun thePeekReadsAChunkedFileToo() {
        val db = open("d.db")
        try {
            stock(db, "350600000000301")
            sell(db, "350600000000301", 1_800_000_000_000L)
            val f = File(root, "d.pkh")
            Backup.writeFile(db, f, "secret")
            val p = Backup.peek(f, "secret")
            assertTrue(p.ok, p.note)
            assertEquals(1, p.bills)
        } finally { db.close() }
    }

    @Test fun aPayloadBiggerThanOneChunkSurvivesInOnePiece() {
        // the cipher, tested on its own: 3 MB of incompressible bytes crosses three chunk
        // boundaries. Through a backup the zip would compress the JSON and hide the boundary.
        val original = ByteArray(3 * 1024 * 1024 + 12345)
        java.util.Random(7).nextBytes(original)

        val encrypted = java.io.ByteArrayOutputStream()
        ChunkedCipher.Encrypting(encrypted, "secret").use { it.write(original) }
        val bytes = encrypted.toByteArray()
        assertTrue(bytes.size > 3 * 1024 * 1024, "the ciphertext is as big as the plaintext")

        val back = ChunkedCipher.Decrypting(java.io.ByteArrayInputStream(bytes), "secret").use { it.readBytes() }
        assertEquals(original.size, back.size, "every byte came back")
        assertTrue(original.contentEquals(back), "and they are the same bytes")
    }

    @Test fun anEncryptedBackupOfManyBillsRestoresEveryOne() {
        val db = open("e.db")
        try {
            val serials = (1..2500).joinToString("\n") { "3506000" + String.format("%08d", it) }
            stock(db, serials)
            serials.lines().forEachIndexed { i, s -> sell(db, s, 1_800_000_000_000L + i * 1000L) }
            val f = File(root, "e.pkh")
            Backup.writeFile(db, f, "secret")

            val fresh = open("e2.db")
            try {
                Backup.readFile(fresh, f, "secret")
                assertEquals(2500, (fresh.query("SELECT COUNT(*) AS n FROM bills").first()["n"] as Number).toInt())
            } finally { fresh.close() }
        } finally { db.close() }
    }

    @Test fun aDamagedChunkIsRefusedNotIgnored() {
        val db = open("f.db")
        try {
            stock(db, "350600000000301")
            sell(db, "350600000000301", 1_800_000_000_000L)
            val f = File(root, "f.pkh")
            Backup.writeFile(db, f, "secret")

            // flip one byte in the middle of the payload
            val bytes = f.readBytes()
            bytes[bytes.size / 2] = (bytes[bytes.size / 2].toInt() xor 0x5A).toByte()
            f.writeBytes(bytes)

            val fresh = open("f2.db")
            try {
                var refused = false
                try { Backup.readFile(fresh, f, "secret") } catch (e: Exception) { refused = true }
                assertTrue(refused, "a damaged file must be refused, not silently half-restored")
            } finally { fresh.close() }
        } finally { db.close() }
    }
}
