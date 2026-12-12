package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The book as an accountant reads it.
 *
 * One rule cannot be bent: every entry's debits must equal its credits, and the trial balance must
 * net to zero. A book that fails that is not a book a CA will accept, whatever the invoices look
 * like.
 */
class JournalTest {

    private val root: File = File.createTempFile("cckhata-journal", "").also { it.delete(); it.mkdirs() }

    @AfterTest fun cleanUp() { root.deleteRecursively() }

    private fun open(): Db {
        val db = Db.open(File(root, "shop.db").absolutePath)
        Schema.create(db)
        Schema.migrateToPaise(db)
        db.update("INSERT INTO branches(code,name,state,series,nextSerial,gstin) VALUES('S01','M','21','S01',1,'21X')")
        Master.addModel(db, "SAMSUNG", "mobile", "GALAXY", hsn = "85171300")
        return db
    }

    private fun stock(db: Db, serials: String, cost: Double = 10000.0) = Purchase.receive(db, GrnDraft(
        distributor = "Mobiworld", invoiceNo = "G1", branch = "S01", date = "01/06/2026",
        lines = listOf(GrnLine(model = "GALAXY", qty = serials.lines().size.toDouble(),
            costRupees = cost, hsn = "85171300", serials = serials))))

    private fun sell(db: Db, serial: String, now: Long, cash: Double = 11800.0) =
        Billing.saveBill(db, "S01", NewBill(
            buyerName = "Ramesh", buyerPhone = "9820000001", buyerState = "21",
            buyerAddr1 = "College Square", cash = cash,
            lines = listOf(NewBillLine(model = "GALAXY", qty = 1.0, rate = 11800.0, cost = 10000.0,
                serial = serial, brand = "SAMSUNG", hsn = "85171300"))), now)

    private fun fy(ms: Long): Pair<Long, Long> {
        val f = FiscalYear.of(ms)
        return FiscalYear.start(f) to FiscalYear.end(f)
    }

    @Test fun aCashSaleIsBalancedAndCreditsTheSalesLedger() {
        val db = open()
        try {
            stock(db, "350600000000301")
            val now = 1_800_000_000_000L
            sell(db, "350600000000301", now)
            val (from, to) = fy(now)
            val e = Journal.entries(db, from, to).first { it.voucher == "Sales" }

            assertTrue(e.balanced, "debits " + e.debitPaise + " against credits " + e.creditPaise)
            assertEquals(1_180_000L, e.debitPaise)
            assertTrue(e.lines.any { it.ledger == "Cash" && it.debitPaise == 1_180_000L }, "cash debited")
            assertTrue(e.lines.any { it.ledger == "Sales" && it.creditPaise == 1_000_000L }, "sales credited")
            assertTrue(e.lines.any { it.ledger == "Output CGST" && it.creditPaise == 90_000L })
            assertTrue(e.lines.any { it.ledger == "Output SGST" && it.creditPaise == 90_000L })
        } finally { db.close() }
    }

    @Test fun aPartlyPaidSaleSplitsBetweenCashAndTheCustomer() {
        val db = open()
        try {
            stock(db, "350600000000301")
            val now = 1_800_000_000_000L
            sell(db, "350600000000301", now, cash = 5000.0)
            val (from, to) = fy(now)
            val e = Journal.entries(db, from, to).first { it.voucher == "Sales" }
            assertTrue(e.balanced, "still balances")
            val cash = e.lines.first { it.ledger == "Cash" }.debitPaise
            val debtor = e.lines.first { it.ledger.startsWith("Sundry Debtors") }.debitPaise
            assertEquals(500_000L, cash)
            assertEquals(680_000L, debtor, "the rest is owed by the customer")
            assertEquals(1_180_000L, cash + debtor)
        } finally { db.close() }
    }

    @Test fun aChallanDebitsPurchaseAndInputTax() {
        val db = open()
        try {
            stock(db, "350600000000301")
            val now = 1_800_000_000_000L
            val (from, to) = fy(now)
            val e = Journal.entries(db, from, to).first { it.voucher == "Purchase" }
            assertTrue(e.balanced, "debits " + e.debitPaise + " against credits " + e.creditPaise)
            assertTrue(e.lines.any { it.ledger == "Purchase" && it.debitPaise > 0 })
            assertTrue(e.lines.any { it.ledger == "Input CGST" && it.debitPaise > 0 }, "input credit debited")
            assertTrue(e.lines.any { it.ledger.startsWith("Sundry Creditors") && it.creditPaise > 0 })
        } finally { db.close() }
    }

    @Test fun aCreditNoteReversesTheSale() {
        val db = open()
        try {
            stock(db, "350600000000301")
            val now = 1_800_000_000_000L
            val b = sell(db, "350600000000301", now)
            CreditNotes.issue(db, b.inv, "price came down", who = "owner", now = now + 1000)
            val (from, to) = fy(now)
            val e = Journal.entries(db, from, to).first { it.voucher == "Credit Note" }
            assertTrue(e.balanced)
            assertTrue(e.lines.any { it.ledger == "Sales Return" && it.debitPaise > 0 }, "the return is debited")
            assertTrue(e.lines.any { it.ledger == "Output CGST" && it.debitPaise > 0 }, "and the tax reversed")
        } finally { db.close() }
    }

    @Test fun everyEntryInTheYearBalances() {
        val db = open()
        try {
            stock(db, "350600000000301\n350600000000302")
            val now = 1_800_000_000_000L
            sell(db, "350600000000301", now)
            sell(db, "350600000000302", now + 1000, cash = 2000.0)
            val (from, to) = fy(now)
            val entries = Journal.entries(db, from, to)
            assertTrue(entries.isNotEmpty())
            for (e in entries) {
                assertEquals(e.debitPaise, e.creditPaise, e.voucher + " " + e.number + " does not balance")
            }
        } finally { db.close() }
    }

    @Test fun theTrialBalanceNetsToZero() {
        val db = open()
        try {
            stock(db, "350600000000301\n350600000000302")
            val now = 1_800_000_000_000L
            sell(db, "350600000000301", now)
            sell(db, "350600000000302", now + 1000, cash = 3000.0)
            val (from, to) = fy(now)
            val tb = Journal.trialBalance(db, from, to)
            assertTrue(tb.isNotEmpty())
            assertEquals(0L, tb.sumOf { it.netPaise }, "debits and credits agree across the whole book")
            assertTrue(Journal.balances(db, from, to))
        } finally { db.close() }
    }

    @Test fun aCancelledBillIsNotInTheJournal() {
        val db = open()
        try {
            stock(db, "350600000000301")
            val now = 1_800_000_000_000L
            val b = sell(db, "350600000000301", now)
            Billing.cancel(db, b.inv, "customer changed their mind")
            val (from, to) = fy(now)
            assertTrue(Journal.entries(db, from, to).none { it.voucher == "Sales" },
                "a cancelled sale never happened")
        } finally { db.close() }
    }

    @Test fun theCsvHasOneRowPerLine() {
        val db = open()
        try {
            stock(db, "350600000000301")
            val now = 1_800_000_000_000L
            sell(db, "350600000000301", now)
            val (from, to) = fy(now)
            val f = File(root, "journal.csv")
            Journal.writeCsv(db, f, from, to)
            val lines = f.readLines().filter { it.isNotBlank() }
            assertTrue(lines.first().contains("Ledger,Debit,Credit"))
            assertTrue(lines.size >= 5, "a header and at least the sale and purchase lines")
        } finally { db.close() }
    }
}
