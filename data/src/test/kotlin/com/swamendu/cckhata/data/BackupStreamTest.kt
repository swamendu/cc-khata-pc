package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The backup is written as it is read - one row at a time, straight to the file.
 *
 * The point is not speed, it is that a shop with five lakh bills can still take a backup at all.
 * These tests check the format did not change while the writing did: an old file still restores,
 * a new file still restores, and the numbers come back the same.
 */
class BackupStreamTest {

    private val root: File = File.createTempFile("cckhata-stream", "").also { it.delete(); it.mkdirs() }

    @AfterTest fun cleanUp() { root.deleteRecursively() }

    private fun open(name: String): Db {
        val db = Db.open(File(root, name).absolutePath)
        Schema.create(db)
        Schema.migrateToPaise(db)
        db.update("INSERT INTO branches(code,name,state,series,nextSerial,gstin) VALUES('S01','M','21','S01',1,'21X')")
        Master.addModel(db, "SAMSUNG", "mobile", "GALAXY", hsn = "85171300")
        return db
    }

    private fun sell(db: Db, serial: String, now: Long, name: String = "Ramesh") =
        Billing.saveBill(db, "S01", NewBill(
            buyerName = name, buyerPhone = "9820000001", buyerState = "21",
            buyerAddr1 = "College Square", cash = 11800.0,
            lines = listOf(NewBillLine(model = "GALAXY", qty = 1.0, rate = 11800.0, cost = 10000.0,
                serial = serial, brand = "SAMSUNG", hsn = "85171300"))), now)

    private fun stock(db: Db, serials: String) = Purchase.receive(db, GrnDraft(
        distributor = "D", invoiceNo = "1", branch = "S01",
        lines = listOf(GrnLine(model = "GALAXY", qty = serials.lines().size.toDouble(),
            costRupees = 10000.0, hsn = "85171300", serials = serials))))

    @Test fun aStreamedFileRestoresToTheSameBook() {
        val db = open("a.db")
        try {
            stock(db, "350600000000301\n350600000000302")
            sell(db, "350600000000301", 1_800_000_000_000L)
            sell(db, "350600000000302", 1_800_000_000_001L, "Suresh")

            val f = File(root, "a.pkh")
            Backup.writeFile(db, f, null)
            assertTrue(f.exists() && f.length() > 0, "the file is there")

            val fresh = open("b.db")
            try {
                try { Backup.readFile(fresh, f, null) }
                catch (e: Exception) {
                    java.io.File("build/data-failures.txt").appendText(
                        "restore said: " + (e.message ?: "") + "\nfile: " + f.length() + " bytes\n")
                    throw e
                }
                assertEquals(2, (fresh.query("SELECT COUNT(*) AS n FROM bills").first()["n"] as Number).toInt())
                assertEquals("Ramesh", fresh.query("SELECT buyer FROM bills ORDER BY ms LIMIT 1").first()["buyer"])
                assertEquals("Suresh", fresh.query("SELECT buyer FROM bills ORDER BY ms DESC LIMIT 1").first()["buyer"])
            } finally { fresh.close() }
        } finally { db.close() }
    }

    @Test fun theMoneyComesBackInPaiseExactly() {
        val db = open("c.db")
        try {
            stock(db, "350600000000301")
            sell(db, "350600000000301", 1_800_000_000_000L)
            val before = (db.query("SELECT total FROM bills").first()["total"] as Number).toLong()

            val f = File(root, "c.pkh")
            Backup.writeFile(db, f, null)
            val fresh = open("d.db")
            try {
                Backup.readFile(fresh, f, null)
                val after = (fresh.query("SELECT total FROM bills").first()["total"] as Number).toLong()
                assertEquals(before, after, "a paisa is a paisa")
            } finally { fresh.close() }
        } finally { db.close() }
    }

    @Test fun anEncryptedFileStillOpensWithItsPassword() {
        val db = open("e.db")
        try {
            stock(db, "350600000000301")
            sell(db, "350600000000301", 1_800_000_000_000L)
            val f = File(root, "e.pkh")
            Backup.writeFile(db, f, "shop-secret")

            val fresh = open("f.db")
            try {
                Backup.readFile(fresh, f, "shop-secret")
                assertEquals(1, (fresh.query("SELECT COUNT(*) AS n FROM bills").first()["n"] as Number).toInt())
            } finally { fresh.close() }
        } finally { db.close() }
    }

    @Test fun aWrongPasswordIsRefusedNotHalfRestored() {
        val db = open("g.db")
        try {
            stock(db, "350600000000301")
            sell(db, "350600000000301", 1_800_000_000_000L)
            val f = File(root, "g.pkh")
            Backup.writeFile(db, f, "right")
            val fresh = open("h.db")
            try {
                var refused = false
                try { Backup.readFile(fresh, f, "wrong") } catch (e: Exception) { refused = true }
                assertTrue(refused, "the wrong password is refused")
                assertEquals(0, (fresh.query("SELECT COUNT(*) AS n FROM bills").first()["n"] as Number).toInt(),
                    "and nothing was half-written")
            } finally { fresh.close() }
        } finally { db.close() }
    }

    @Test fun aHalfWrittenFileIsNeverLeftBehind() {
        val db = open("i.db")
        try {
            stock(db, "350600000000301")
            sell(db, "350600000000301", 1_800_000_000_000L)
            val f = File(root, "i.pkh")
            Backup.writeFile(db, f, null)
            val size = f.length()
            Backup.writeFile(db, f, null)
            assertEquals(size, f.length(), "the second write replaced the first cleanly")
            val leftovers = root.listFiles()?.filter { it.name.contains(".building") } ?: emptyList()
            assertTrue(leftovers.isEmpty(), "no temporary file was left: " + leftovers.map { it.name })
        } finally { db.close() }
    }

    @Test fun aNameWithQuotesAndAccentsSurvives() {
        val db = open("j.db")
        try {
            stock(db, "350600000000301")
            sell(db, "350600000000301", 1_800_000_000_000L, "Ramesh \"Ramu\" Iyer \\ Co")
            val f = File(root, "j.pkh")
            Backup.writeFile(db, f, null)
            val fresh = open("k.db")
            try {
                Backup.readFile(fresh, f, null)
                val name = fresh.query("SELECT buyer FROM bills").first()["buyer"]
                assertEquals("Ramesh \"Ramu\" Iyer \\ Co", name, "quotes and backslashes are escaped, not lost")
            } finally { fresh.close() }
        } finally { db.close() }
    }

    @Test fun theStreamedFileHoldsTheSameTablesAsTheOldBuilder() {
        val db = open("m.db")
        try {
            stock(db, "350600000000301")
            sell(db, "350600000000301", 1_800_000_000_000L)
            val f = File(root, "m.pkh")
            Backup.writeFile(db, f, null)

            // read the file back and compare it with what the old in-memory builder produces
            val zip = java.util.zip.ZipInputStream(f.inputStream())
            val entry = zip.nextEntry
            val text = zip.readBytes().toString(Charsets.UTF_8)
            val streamed = org.json.JSONObject(text)
            val built = org.json.JSONObject(Backup.toJson(db))

            val problems = StringBuilder()
            for (k in built.keySet()) {
                if (!streamed.has(k)) { problems.append("missing key ").append(k).append("; "); continue }
                val a = built.opt(k); val b = streamed.opt(k)
                if (a is org.json.JSONArray && b is org.json.JSONArray) {
                    if (a.length() != b.length()) {
                        problems.append(k).append(": ").append(a.length()).append(" vs ").append(b.length()).append("; ")
                    } else if (a.length() > 0) {
                        val x = a.getJSONObject(0); val y = b.getJSONObject(0)
                        for (col in x.keySet()) {
                            val p1 = x.opt(col); val p2 = y.opt(col)
                            // a number is a number: 11800 and 11800.0 are the same rupee, and the
                            // reader parses both to a double. Only a different VALUE is a problem.
                            val same = if (p1 is Number && p2 is Number) {
                                Math.abs(p1.toDouble() - p2.toDouble()) < 0.005
                            } else {
                                p1.toString() == p2.toString()
                            }
                            if (!same) {
                                problems.append(k).append(".").append(col).append(": ")
                                    .append(p1).append(" vs ").append(p2).append("; ")
                            }
                        }
                    }
                }
            }
            if (problems.isNotEmpty()) java.io.File("build/data-failures.txt").appendText("streamed backup: " + problems + "\n")
            assertTrue(problems.isEmpty(), problems.toString())
        } finally { db.close() }
    }

    @Test fun thePeekStillReadsAStreamedFile() {
        val db = open("l.db")
        try {
            stock(db, "350600000000301")
            sell(db, "350600000000301", 1_800_000_000_000L)
            val f = File(root, "l.pkh")
            Backup.writeFile(db, f, null)
            val p = Backup.peek(f)
            assertTrue(p.ok, p.note)
            assertEquals(1, p.bills)
        } finally { db.close() }
    }
}
