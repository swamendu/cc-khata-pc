package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Putting the books back in order: customers rebuilt from bills, the daily totals rebuilt, and the
 * tax on a bill that lost it recomputed through the same engine that made it.
 */
class RepairTest {

    private val file: File = File.createTempFile("cckhata-repair", ".db")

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
        Master.addModel(db, "SAMSUNG", "mobile", "GALAXY A57", hsn = "85171300")
        Purchase.receive(db, GrnDraft(distributor = "D", invoiceNo = "1", branch = "S01",
            lines = listOf(GrnLine(model = "GALAXY A57", qty = 3.0, costRupees = 10000.0,
                hsn = "85171300",
                serials = "350600000000301\n350600000000302\n350600000000303"))))
        return db
    }

    private fun sell(db: Db, serial: String, buyer: String = "Ramesh", phone: String = "9820000001") =
        Billing.saveBill(db, "S01", NewBill(
            buyerName = buyer, buyerPhone = phone, buyerState = "21", buyerAddr1 = "College Square",
            cash = 11800.0,
            lines = listOf(NewBillLine(model = "GALAXY A57", qty = 1.0, rate = 11800.0, cost = 10000.0,
                serial = serial, brand = "SAMSUNG", hsn = "85171300"))))

    @Test fun customersAreRebuiltFromTheBills() {
        val db = open()
        try {
            sell(db, "350600000000301", "Ramesh", "9820000001")
            sell(db, "350600000000302", "Ramesh Das", "9820000001")
            sell(db, "350600000000303", "Sita", "9820000002")
            db.update("DELETE FROM customers")

            val done = Repair.customers(db)
            assertEquals(2, done.changed, "two people bought")
            val rows = db.query("SELECT phone, bills FROM customers ORDER BY phone")
            assertEquals("9820000001", rows[0]["phone"])
            assertEquals(2, (rows[0]["bills"] as Number).toInt(), "the first number bought twice")
        } finally { db.close() }
    }

    @Test fun theEarliestNameSticks() {
        val db = open()
        try {
            sell(db, "350600000000301", "Ramesh", "9820000001")
            sell(db, "350600000000302", "Ramesh Das", "9820000001")
            db.update("DELETE FROM customers")
            Repair.customers(db)
            val name = db.query("SELECT name FROM customers WHERE phone = '9820000001'").first()["name"]
            assertEquals("Ramesh", name, "the first name the shop recorded is the one that stays")
        } finally { db.close() }
    }

    @Test fun aBillWithNoTaxHasItRecomputedFromItsLines() {
        val db = open()
        try {
            sell(db, "350600000000301")
            db.update("UPDATE bills SET tax = 0")
            val done = Repair.taxFromLines(db)
            assertEquals(1, done.changed)
            val tax = (db.query("SELECT tax FROM bills").first()["tax"] as Number).toDouble()
            // 11,800 inclusive of 18% carries 1,800 of tax
            assertEquals(1800.0, tax, 0.02)
        } finally { db.close() }
    }

    @Test fun aBillWhoseLinesAreGoneIsLeftAloneAndCounted() {
        val db = open()
        try {
            sell(db, "350600000000301")
            db.update("UPDATE bills SET tax = 0, lines = '[]'")
            val done = Repair.taxFromLines(db)
            assertEquals(0, done.changed)
            assertTrue(done.note.contains("left alone"), done.note)
            assertEquals(0.0, (db.query("SELECT tax FROM bills").first()["tax"] as Number).toDouble(),
                "guessing would be worse than saying nothing")
        } finally { db.close() }
    }

    @Test fun theSalesDayTotalsAreRebuilt() {
        val db = open()
        try {
            sell(db, "350600000000301")
            db.update("DELETE FROM sales_day")
            val done = Repair.salesDay(db)
            assertTrue(done.changed > 0, "the day row comes back")
            assertEquals(1, (db.query("SELECT COUNT(*) AS n FROM sales_day").first()["n"] as Number).toInt())
        } finally { db.close() }
    }

    @Test fun everyToolSaysWhatItDid() {
        val db = open()
        try {
            sell(db, "350600000000301")
            val all = Repair.all(db)
            assertEquals(3, all.size)
            all.forEach { assertTrue(it.tool.isNotBlank() && it.note.isNotBlank(), it.toString()) }
        } finally { db.close() }
    }

    @Test fun repairingTwiceChangesNothingTheSecondTime() {
        val db = open()
        try {
            sell(db, "350600000000301")
            Repair.customers(db)
            val second = Repair.customers(db)
            assertEquals(0, second.changed, "nothing left to fix")
        } finally { db.close() }
    }
}
