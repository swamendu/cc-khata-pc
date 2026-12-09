package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MaintenanceTest {

    private val file: File = File.createTempFile("cckhata-maint", ".db")

    @AfterTest fun cleanUp() {
        file.delete()
        File(file.absolutePath + "-wal").delete()
        File(file.absolutePath + "-shm").delete()
    }

    private fun open(): Db {
        val db = Db.open(file.absolutePath)
        Schema.create(db)
        Schema.migrateToPaise(db)
        db.update("INSERT INTO branches(code,name,state,series,nextSerial,gstin) VALUES('S01','M','21','S01',1,'21X')")
        db.update("INSERT INTO customers(phone,name,lastMs,bills) VALUES('9820000001','Ramesh',0,1)")
        db.update("INSERT INTO users(name,pinHash,salt,role,active) VALUES('Owner','x','y','OWNER',1)")
        Master.addModel(db, "SAMSUNG", "mobile", "A57", hsn = "8517")
        Purchase.receive(db, GrnDraft(distributor = "D", invoiceNo = "1", branch = "S01",
            lines = listOf(GrnLine(model = "A57", qty = 1.0, costRupees = 10000.0, serials = "350600000000301"))))
        Billing.saveBill(db, "S01", NewBill(cash = 11800.0, lines = listOf(
            NewBillLine(model = "A57", qty = 1.0, rate = 11800.0, cost = 10000.0,
                serial = "350600000000301", brand = "SAMSUNG", hsn = "8517"))))
        return db
    }

    private fun count(db: Db, t: String): Int =
        (db.query("SELECT COUNT(*) AS n FROM " + t).firstOrNull()?.get("n") as? Number)?.toInt() ?: 0

    @Test fun aWipeNeedsTheWordTyped() {
        val db = open()
        try {
            var threw = false
            try { Maintenance.wipeTransactions(db, "", "yes") } catch (e: Exception) { threw = true }
            assertTrue(threw, "a reset must not run on a stray click")
            assertEquals(1, count(db, "bills"), "and nothing is deleted")
        } finally { db.close() }
    }

    @Test fun wipingTransactionsKeepsTheShopAndTheCatalogue() {
        val db = open()
        try {
            Maintenance.wipeTransactions(db, "Ramesh", "DELETE")
            assertEquals(0, count(db, "bills"))
            assertEquals(0, count(db, "units"), "stock goes with the transactions")
            assertEquals(0, count(db, "grn"))
            assertEquals(1, count(db, "branches"), "the shop stays")
            assertEquals(1, count(db, "users"), "the people stay")
            assertEquals(1, count(db, "models"), "the catalogue stays")
            assertEquals(1, count(db, "customers"), "customers stay - they are people, not transactions")
        } finally { db.close() }
    }

    @Test fun wipingTransactionsIsRecorded() {
        val db = open()
        try {
            Maintenance.wipeTransactions(db, "Ramesh", "DELETE")
            val log = ShopSettings.changes(db)
            assertTrue(log.any { it.action == "wipe-transactions" }, "a destructive act is written down")
        } finally { db.close() }
    }

    @Test fun theNumberSeriesSurvivesAWipe() {
        val db = open()
        try {
            val before = (db.query("SELECT nextSerial FROM branches").firstOrNull()?.get("nextSerial") as? Number)?.toInt()
            Maintenance.wipeTransactions(db, "Ramesh", "DELETE")
            val after = (db.query("SELECT nextSerial FROM branches").firstOrNull()?.get("nextSerial") as? Number)?.toInt()
            assertEquals(before, after, "a wiped period never reissues an invoice number")
        } finally { db.close() }
    }

    @Test fun aTotalWipeNeedsItsOwnWord() {
        val db = open()
        try {
            var threw = false
            try { Maintenance.wipeEverything(db, "", "DELETE") } catch (e: Exception) { threw = true }
            assertTrue(threw, "DELETE alone must not wipe everything")
            assertEquals(1, count(db, "branches"))
        } finally { db.close() }
    }

    @Test fun aTotalWipeLeavesNothing() {
        val db = open()
        try {
            Maintenance.wipeEverything(db, "Ramesh", "DELETE EVERYTHING")
            listOf("bills", "units", "branches", "users", "models", "customers", "change_log").forEach {
                assertEquals(0, count(db, it), it + " should be empty")
            }
        } finally { db.close() }
    }

    @Test fun theDiagnosticsReportTheTruth() {
        val db = open()
        try {
            val d = Maintenance.diagnostics(db, file.absolutePath, "1.0.0", "PP7.9")
            assertEquals("PP7.9", d.stage)
            assertEquals(1, d.counts.toMap()["bills"])
            assertTrue(d.dbBytes > 0, "a real database has a size")
            assertTrue(d.os.isNotBlank())
        } finally { db.close() }
    }
}
