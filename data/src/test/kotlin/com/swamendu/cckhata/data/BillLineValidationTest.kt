package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A bill is a list of things that were sold, and each of them has a name.
 *
 * Found by driving the bill form: a line with no product in it saved happily, because the stock
 * guard skipped it - it had neither a serial nor a model to check - and the invoice went out with
 * a blank row on it.
 */
class BillLineValidationTest {

    private val file: File = File.createTempFile("cckhata-line", ".db")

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
            lines = listOf(GrnLine(model = "GALAXY A57", qty = 1.0, costRupees = 10000.0,
                hsn = "85171300", serials = "350600000000301"))))
        return db
    }

    private fun bills(db: Db) =
        (db.query("SELECT COUNT(*) AS n FROM bills").firstOrNull()?.get("n") as? Number)?.toInt() ?: 0

    @Test fun aLineWithNoProductNameIsRefused() {
        val db = open()
        try {
            var message = ""
            try {
                Billing.saveBill(db, "S01", NewBill(
                    buyerName = "Ramesh", buyerState = "21", buyerAddr1 = "College Square", cash = 11800.0,
                    lines = listOf(NewBillLine(model = "", qty = 1.0, rate = 11800.0, cost = 10000.0,
                        serial = "", brand = "", hsn = ""))))
            } catch (e: IllegalStateException) { message = e.message ?: "" }
            assertTrue(message.contains("no product name"), "it says what is wrong: $message")
            assertEquals(0, bills(db), "and nothing is written")
        } finally { db.close() }
    }

    @Test fun theMessageNamesWhichLine() {
        val db = open()
        try {
            var message = ""
            try {
                Billing.saveBill(db, "S01", NewBill(
                    buyerName = "Ramesh", buyerState = "21", buyerAddr1 = "College Square", cash = 23600.0,
                    lines = listOf(
                        NewBillLine(model = "GALAXY A57", qty = 1.0, rate = 11800.0, cost = 10000.0,
                            serial = "350600000000301", brand = "SAMSUNG", hsn = "85171300"),
                        NewBillLine(model = "", qty = 1.0, rate = 11800.0, cost = 0.0,
                            serial = "", brand = "", hsn = "")
                    )))
            } catch (e: IllegalStateException) { message = e.message ?: "" }
            assertTrue(message.contains("line 2"), "the second line is the blank one: $message")
            assertEquals(0, bills(db))
        } finally { db.close() }
    }

    @Test fun aNamedLineStillSaves() {
        val db = open()
        try {
            val saved = Billing.saveBill(db, "S01", NewBill(
                buyerName = "Ramesh", buyerState = "21", buyerAddr1 = "College Square", cash = 11800.0,
                lines = listOf(NewBillLine(model = "GALAXY A57", qty = 1.0, rate = 11800.0, cost = 10000.0,
                    serial = "350600000000301", brand = "SAMSUNG", hsn = "85171300"))))
            assertEquals(1, bills(db))
            assertEquals(1_180_000L, saved.totals.grand.value)
        } finally { db.close() }
    }

    @Test fun aBlankLineIsRefusedEvenWhenAnotherLineIsFine() {
        val db = open()
        try {
            var threw = false
            try {
                Billing.saveBill(db, "S01", NewBill(
                    buyerName = "Ramesh", buyerState = "21", buyerAddr1 = "College Square", cash = 0.0,
                    lines = listOf(
                        NewBillLine(model = "GALAXY A57", qty = 1.0, rate = 11800.0, cost = 10000.0,
                            serial = "350600000000301", brand = "SAMSUNG", hsn = "85171300"),
                        NewBillLine(model = "   ", qty = 1.0, rate = 0.0, cost = 0.0)
                    )))
            } catch (e: Exception) { threw = true }
            assertTrue(threw, "a line of spaces is a blank line")
            assertEquals(0, bills(db), "the whole bill is refused, not just the line")
        } finally { db.close() }
    }
}
