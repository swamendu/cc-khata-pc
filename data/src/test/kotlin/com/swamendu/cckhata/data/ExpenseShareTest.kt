package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ExpenseShareTest {

    private val file: File = File.createTempFile("cckhata-exp", ".db")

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
        Master.addModel(db, "BOAT", "accessories", "SCREEN GUARD", hsn = "39269099")
        Purchase.receive(db, GrnDraft(distributor = "D", invoiceNo = "1", branch = "S01",
            lines = listOf(
                GrnLine(model = "GALAXY A57", qty = 1.0, costRupees = 11800.0, hsn = "85171300",
                    serials = "350600000000301"),
                GrnLine(model = "SCREEN GUARD", qty = 10.0, costRupees = 118.0, category = "accessories",
                    hsn = "39269099", serials = "")
            )))
        return db
    }

    @Test fun theShareIsProportionalToWhatTheBrandSold() {
        assertEquals(300.0, expenseShare(1_000.0, 3_000.0, 10_000.0), 0.01)
        assertEquals(700.0, expenseShare(1_000.0, 7_000.0, 10_000.0), 0.01)
    }

    @Test fun theSharesAddUpToTheWholeExpense() {
        val a = expenseShare(1_000.0, 3_000.0, 10_000.0)
        val b = expenseShare(1_000.0, 7_000.0, 10_000.0)
        assertEquals(1_000.0, a + b, 0.01, "the brands between them carry the rent")
    }

    @Test fun noSalesMeansNoShareRatherThanADivisionByZero() {
        assertEquals(0.0, expenseShare(1_000.0, 0.0, 0.0), 0.0)
        assertEquals(0.0, expenseShare(0.0, 500.0, 1_000.0), 0.0)
    }

    @Test fun theMarginIsSplitByBrand() {
        val db = open()
        try {
            val now = System.currentTimeMillis()
            Billing.saveBill(db, "S01", NewBill(
                buyerName = "Ramesh", buyerState = "21", buyerAddr1 = "College Square", cash = 19000.0,
                lines = listOf(
                    NewBillLine(model = "GALAXY A57", qty = 1.0, rate = 18000.0, cost = 11800.0,
                        serial = "350600000000301", brand = "SAMSUNG", hsn = "85171300"),
                    NewBillLine(model = "SCREEN GUARD", qty = 10.0, rate = 100.0, cost = 118.0,
                        brand = "BOAT", hsn = "39269099", category = "accessories")
                )), now)
            val lines = brandMargins(db, now - 86_400_000L, now + 86_400_000L)
            assertEquals(2, lines.size, "two brands on one bill")
            assertEquals("SAMSUNG", lines.first().brand, "the bigger brand comes first")
            assertTrue(lines.first().sales > lines.last().sales)
        } finally { db.close() }
    }

    @Test fun theTotalsAreTheSumOfTheBrandLines() {
        val db = open()
        try {
            val now = System.currentTimeMillis()
            Billing.saveBill(db, "S01", NewBill(
                buyerName = "Ramesh", buyerState = "21", buyerAddr1 = "College Square", cash = 19000.0,
                lines = listOf(
                    NewBillLine(model = "GALAXY A57", qty = 1.0, rate = 18000.0, cost = 11800.0,
                        serial = "350600000000301", brand = "SAMSUNG", hsn = "85171300"),
                    NewBillLine(model = "SCREEN GUARD", qty = 10.0, rate = 100.0, cost = 118.0,
                        brand = "BOAT", hsn = "39269099", category = "accessories")
                )), now)
            val from = now - 86_400_000L; val to = now + 86_400_000L
            val lines = brandMargins(db, from, to)
            val t = marginTotals(db, from, to)
            assertEquals(lines.sumOf { it.sales }, t.sales, 0.01)
            assertEquals(lines.sumOf { it.cogs }, t.cogs, 0.01)
            assertEquals(lines.sumOf { it.net }, t.net, 0.01, "the screen and the total cannot disagree")
        } finally { db.close() }
    }

    @Test fun theExpensesForThePeriodAreReadFromTheBooks() {
        val db = open()
        try {
            val now = System.currentTimeMillis()
            db.update("INSERT INTO expenses(ms, kind, amount, note) VALUES(?, 'RENT', 500000, 'December rent')", now)
            db.update("INSERT INTO expenses(ms, kind, amount, note) VALUES(?, 'POWER', 100000, 'electricity')", now)
            assertEquals(6_000.0, expensesIn(db, now - 86_400_000L, now + 86_400_000L), 0.01)
            assertEquals(0.0, expensesIn(db, now + 86_400_000L, now + 172_800_000L), 0.01)
        } finally { db.close() }
    }
}
