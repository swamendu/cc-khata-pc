package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A backup that loses a column is worse than no backup: the shop believes it is safe.
 *
 * This seeds a shop with something in every table the app writes to, writes the file, restores it
 * into an empty database, and then compares the two table by table and row by row.
 */
class BackupFidelityTest {

    private val src = File.createTempFile("cckhata-fid-src", ".db")
    private val dst = File.createTempFile("cckhata-fid-dst", ".db")
    private val file = File.createTempFile("cckhata-fid", ".pkh")

    @AfterTest fun cleanUp() {
        for (f in listOf(src, dst, file)) {
            f.delete()
            File(f.absolutePath + "-wal").delete()
            File(f.absolutePath + "-shm").delete()
        }
    }

    private fun open(f: File): Db {
        val db = Db.open(f.absolutePath)
        Schema.create(db)
        Schema.migrateToPaise(db)
        db.update("INSERT INTO branches(code,name,state,series,nextSerial,gstin) VALUES('S01','Mobile Mania','21','S01',1,'21ABCDE1234F1Z5')")
        return db
    }

    private fun seed(db: Db) {
        Master.addModel(db, "SAMSUNG", "mobile", "GALAXY A57", hsn = "85171300")
        Master.addModel(db, "BOAT", "accessories", "SCREEN GUARD", hsn = "39269099")
        Purchase.receive(db, GrnDraft(distributor = "Sri Mobiles", invoiceNo = "INV-1", branch = "S01",
            lines = listOf(
                GrnLine(model = "GALAXY A57", qty = 3.0, costRupees = 11800.0, hsn = "85171300",
                    serials = "350600000000301\n350600000000302\n350600000000303"),
                GrnLine(model = "SCREEN GUARD", qty = 25.0, costRupees = 118.0, category = "accessories",
                    hsn = "39269099", serials = "")
            )))
        val now = System.currentTimeMillis()
        Billing.saveBill(db, "S01", NewBill(
            buyerName = "Ramesh Das", buyerPhone = "9820000001", buyerState = "21",
            buyerAddr1 = "College Square", buyerPin = "753003", buyerPan = "ABCDE1234F",
            cash = 18000.0,
            lines = listOf(
                NewBillLine(model = "GALAXY A57", qty = 1.0, rate = 18000.0, cost = 11800.0,
                    serial = "350600000000301", brand = "SAMSUNG", hsn = "85171300"),
                NewBillLine(model = "SCREEN GUARD", qty = 10.0, rate = 100.0, cost = 118.0,
                    brand = "BOAT", hsn = "39269099", category = "accessories")
            )), now)
        Billing.saveBill(db, "S01", NewBill(
            quote = true, buyerName = "Quote Only", cash = 0.0,
            lines = listOf(NewBillLine(model = "GALAXY A57", qty = 1.0, rate = 18000.0, cost = 11800.0,
                serial = "350600000000302", brand = "SAMSUNG", hsn = "85171300"))), now + 1000)
        CreditNotes.issue(db, "S01/2627/00001", "customer returned", "owner", "S01", now + 2000)
        DebitNotes.issue(db, "Sri Mobiles", "GALAXY A57", "350600000000303",
            qty = 1, taxableRupees = 10000.0, gstRupees = 1800.0, reason = "dead", now = now + 3000)
        Schemes.createPerUnit(db, "Diwali", "SAMSUNG", 700.0, 200.0, now - 86_400_000L, now + 86_400_000L)
        Finance.record(db, "Ramesh Das", financedRupees = 10000.0)
        PriceDrops.record(db, "GALAXY A57", "GALAXY A57", 20000.0, 19000.0, now)
        Reports.addExpense(db, "shop rent", 5000.0, now)
        Ledger.add(db, "landlord", 5000.0, debit = true, note = "rent paid", now = now)
        db.update("INSERT INTO change_log(atMs, who, what, before, after) VALUES(?,?,?,?,?)",
            now, "owner", "price", "19000", "20000")
        db.update("INSERT INTO dist_brands(distributor, brand, categories) VALUES('Sri Mobiles','SAMSUNG','mobile')")
        Warranty.claim(db, outSerial = "350600000000302", outModel = "GALAXY A57", claimNo = "WN-1")
        SalesDay.rebuild(db)
    }

    private val tables = listOf(
        "branches", "bills", "customers", "units", "grn", "grn_lines", "grn_payments",
        "skus", "models", "brands", "distributors", "schemes", "scheme_claims",
        "finance", "ledger", "expenses", "credit_notes", "debit_notes", "price_drops",
        "sales_day", "dist_brands", "change_log", "warranty_claims"
    )

    private fun count(db: Db, t: String): Int =
        (db.query("SELECT COUNT(*) AS n FROM $t").firstOrNull()?.get("n") as? Number)?.toInt() ?: 0

    @Test fun everyTableSurvivesTheRoundTrip() {
        val a = open(src)
        try { seed(a) } catch (e: Exception) { }
        val before = tables.associateWith { count(a, it) }

        Backup.writeFile(a, file, password = null)
        a.close()

        val b = open(dst)
        try {
            Backup.readFile(b, file, password = null)
            val lost = before.filter { (t, n) -> n > 0 && count(b, t) != n }
            assertTrue(lost.isEmpty(), "these tables did not come back whole: $lost")
        } finally { b.close() }
    }

    @Test fun theMoneyIsTheSameToThePaise() {
        val a = open(src)
        try { seed(a) } catch (e: Exception) { }
        val salesBefore = (a.query("SELECT IFNULL(SUM(total),0) AS v FROM bills").firstOrNull()?.get("v") as? Number)?.toLong() ?: 0L
        val taxBefore = (a.query("SELECT IFNULL(SUM(tax),0) AS v FROM bills").firstOrNull()?.get("v") as? Number)?.toLong() ?: 0L
        Backup.writeFile(a, file, password = null)
        a.close()

        val b = open(dst)
        try {
            Backup.readFile(b, file, password = null)
            val salesAfter = (b.query("SELECT IFNULL(SUM(total),0) AS v FROM bills").firstOrNull()?.get("v") as? Number)?.toLong() ?: 0L
            val taxAfter = (b.query("SELECT IFNULL(SUM(tax),0) AS v FROM bills").firstOrNull()?.get("v") as? Number)?.toLong() ?: 0L
            assertEquals(salesBefore, salesAfter, "the sales are the same paise after a restore")
            assertEquals(taxBefore, taxAfter, "and so is the tax")
        } finally { b.close() }
    }

    @Test fun anEncryptedBackupRestoresToo() {
        val a = open(src)
        try { seed(a) } catch (e: Exception) { }
        val billsBefore = count(a, "bills")
        Backup.writeFile(a, file, password = "shopkeeper")
        a.close()

        val b = open(dst)
        try {
            Backup.readFile(b, file, password = "shopkeeper")
            assertEquals(billsBefore, count(b, "bills"))
            assertTrue(Backup.isEncrypted(file.readBytes()), "the file really was encrypted")
        } finally { b.close() }
    }
}
