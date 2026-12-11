package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A restore replaces the shop's whole book, so it has to be safe in three places: a copy of what was
 * there first, a look at what the file holds before anything is touched, and a check afterwards.
 */
class RestoreSafetyTest {

    private val file: File = File.createTempFile("cckhata-safety", ".db")
    private val root: File = File.createTempFile("cckhata-safety-root", "").also { it.delete(); it.mkdirs() }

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
        Master.addModel(db, "SAMSUNG", "mobile", "GALAXY A57", hsn = "85171300")
        Purchase.receive(db, GrnDraft(distributor = "D", invoiceNo = "1", branch = "S01",
            lines = listOf(GrnLine(model = "GALAXY A57", qty = 1.0, costRupees = 10000.0,
                hsn = "85171300", serials = "350600000000301"))))
        Billing.saveBill(db, "S01", NewBill(
            buyerName = "Ramesh", buyerPhone = "9820000001", buyerState = "21",
            buyerAddr1 = "College Square", cash = 11800.0,
            lines = listOf(NewBillLine(model = "GALAXY A57", qty = 1.0, rate = 11800.0, cost = 10000.0,
                serial = "350600000000301", brand = "SAMSUNG", hsn = "85171300"))))
        return db
    }

    @Test fun theFileSaysWhatItHoldsBeforeAnythingIsTouched() {
        val db = open()
        try {
            val f = File(root, "b.pkh")
            Backup.writeFile(db, f, null)
            val p = Backup.peek(f)
            assertTrue(p.ok, p.note)
            assertEquals(1, p.bills, "one bill")
            assertEquals(1, p.units, "one unit")
            assertTrue(p.rows > 0, "and it counts its rows")
            assertTrue(p.made.isNotBlank(), "with the moment it was made")
            assertTrue(Backup.describe(p).contains("1 bills"), Backup.describe(p))
        } finally { db.close() }
    }

    @Test fun readingTheFileChangesNothing() {
        val db = open()
        try {
            val f = File(root, "b.pkh")
            Backup.writeFile(db, f, null)
            val before = db.query("SELECT COUNT(*) AS n FROM bills").first()["n"] as Number
            Backup.peek(f)
            val after = db.query("SELECT COUNT(*) AS n FROM bills").first()["n"] as Number
            assertEquals(before, after, "a look is only a look")
        } finally { db.close() }
    }

    @Test fun aFileThatIsNotABackupSaysSo() {
        val f = File(root, "nonsense.pkh")
        f.writeText("hello")
        val p = Backup.peek(f)
        assertTrue(!p.ok)
        assertTrue(p.note.contains("not a cc khata backup"), p.note)
    }

    @Test fun anEncryptedFileNeedsItsPasswordToBeLookedAt() {
        val db = open()
        try {
            val f = File(root, "enc.pkh")
            Backup.writeFile(db, f, "secret")
            val p = Backup.peek(f, null)
            assertTrue(!p.ok)
            assertTrue(p.note.contains("password"), p.note)
            assertTrue(Backup.peek(f, "secret").ok, "with the password it reads")
        } finally { db.close() }
    }

    @Test fun aCopyIsTakenBeforeTheRestoreReplacesAnything() {
        val db = open()
        try {
            val f = File(root, "b.pkh")
            Backup.writeFile(db, f, null)
            val snap = AutoBackup.run(db, root)
            assertTrue(snap != null && snap.exists(), "the shop's own data is kept first")
            assertTrue(snap!!.length() > 0)
        } finally { db.close() }
    }

    @Test fun theCopyCanBeRestoredIfTheWrongFileWasPicked() {
        val db = open()
        try {
            val snap = AutoBackup.run(db, root)!!
            // the shop restores an empty backup by mistake
            val empty = File(root, "empty.pkh")
            val emptyDb = Db.open(File(root, "empty.db").absolutePath)
            Schema.create(emptyDb); Schema.migrateToPaise(emptyDb)
            Backup.writeFile(emptyDb, empty, null)
            emptyDb.close()

            Backup.readFile(db, empty, null)
            assertEquals(0, (db.query("SELECT COUNT(*) AS n FROM bills").first()["n"] as Number).toInt())

            // and goes back to the copy taken before
            Backup.readFile(db, snap, null)
            assertEquals(1, (db.query("SELECT COUNT(*) AS n FROM bills").first()["n"] as Number).toInt(),
                "the copy taken before the restore brings the book back")
        } finally { db.close() }
    }

    @Test fun theBooksAreCheckedAfterARestore() {
        val db = open()
        try {
            val f = File(root, "b.pkh")
            Backup.writeFile(db, f, null)
            Backup.readFile(db, f, null)
            val report = HealthCheck.run(db, file.absolutePath, "1.0.0", "PP12.4b")
            assertTrue(report.checks.isNotEmpty(), "the self-test has something to say")
            assertEquals(0, report.failed, "and the books add up: " +
                report.checks.filter { !it.ok && !it.warnOnly }.joinToString { it.name + " - " + it.detail })
        } finally { db.close() }
    }
}
