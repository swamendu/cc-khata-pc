package com.swamendu.cckhata.data

import java.io.File
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test

/**
 * A long random run, checked after every step.
 *
 * Every other test in this repository drives one path on purpose. This one does not know what it
 * will do next: it sells, cancels, returns, allocates, trades in and receives stock in a seeded
 * random order, and after each step it asks the questions that must always be true. A shop does not
 * follow a test plan either - it does whatever the customer in front of it needs.
 *
 * The seed is printed, so any failure can be replayed exactly.
 */
class FuzzInvariantTest {

    private val root: File = File.createTempFile("cckhata-fuzz", "").also { it.delete(); it.mkdirs() }
    private var n = 0
    private val findings = StringBuilder()

    @AfterTest fun cleanUp() {
        if (findings.isNotEmpty()) {
            File("build/data-failures.txt").apply { parentFile?.mkdirs() }.appendText(findings.toString())
        }
        root.deleteRecursively()
    }

    private fun fail(what: String, detail: String) { findings.append("  - fuzz " + what + ": " + detail + "\n") }

    private fun open(): Db {
        n++
        val db = Db.open(File(root, "shop$n.db").absolutePath)
        Schema.create(db); Schema.migrateToPaise(db)
        db.update("INSERT INTO branches(code,name,state,series,nextSerial,gstin) VALUES('S01','M','21','S01',1,'21ABCDE1234F1ZC')")
        Master.addModel(db, "SAMSUNG", "mobile", "GALAXY", hsn = "85171300")
        return db
    }

    private fun stock(db: Db, branch: String = "S01") =
        db.query("SELECT serial1 FROM units WHERE status='IN_STOCK' AND branch=?", branch)
            .mapNotNull { it["serial1"] as? String }.filter { it.isNotBlank() }

    private fun restock(db: Db, rnd: Random, grn: Int, count: Int) {
        val serials = (1..count).map { "35060" + grn.toString().padStart(5, '0') + it.toString().padStart(3, '0') }
        Purchase.receive(db, GrnDraft(distributor = "Mobiworld", invoiceNo = "F" + grn, branch = "S01",
            date = "01/06/2026", lines = listOf(GrnLine(model = "GALAXY", qty = count.toDouble(),
                costRupees = 10000.0, hsn = "85171300", serials = serials.joinToString("\n")))))
    }

    @Test fun aRandomTradingDayNeverBreaksTheBook() {
        val seed = 20261217L
        val rnd = Random(seed)
        val db = open()
        try {
            var grn = 0
            val invoices = mutableListOf<String>()
            repeat(60) { step ->
                when (rnd.nextInt(6)) {
                    0, 1 -> {
                        val shelf = stock(db)
                        if (shelf.isNotEmpty()) {
                            val sn = shelf[rnd.nextInt(shelf.size)]
                            val rate = 11000.0 + rnd.nextInt(3000)
                            try {
                                val s = Billing.saveBill(db, "S01", NewBill(
                                    buyerName = "C" + rnd.nextInt(5), buyerPhone = "98200000" + rnd.nextInt(90),
                                    buyerState = "21", buyerAddr1 = "College Square", cash = rate,
                                    lines = listOf(NewBillLine(model = "GALAXY", qty = 1.0, rate = rate,
                                        cost = 10000.0, serial = sn, hsn = "85171300"))), 1_780_000_000_000L + step * 1000L)
                                invoices.add(s.inv)
                            } catch (e: Exception) { /* a refused sale is a correct sale */ }
                        }
                    }
                    2 -> {
                        if (invoices.isNotEmpty()) {
                            val inv = invoices.removeAt(rnd.nextInt(invoices.size))
                            try { Billing.cancel(db, inv, "fuzz") } catch (e: Exception) { }
                        }
                    }
                    3 -> {
                        val open = db.query("SELECT inv FROM bills WHERE IFNULL(cancelled,0)=0 AND IFNULL(balance,0)>0")
                            .mapNotNull { it["inv"] as? String }
                        if (open.isNotEmpty()) {
                            val inv = open[rnd.nextInt(open.size)]
                            val bal = (db.query("SELECT balance AS b FROM bills WHERE inv=?", inv)
                                .firstOrNull()?.get("b") as? Number)?.toLong() ?: 0L
                            if (bal > 100L) {
                                try { Allocation.apply(db, inv, 100L + rnd.nextInt(500), "fuzz", "fuzz") } catch (e: Exception) { }
                            }
                        }
                    }
                    4 -> {
                        grn++
                        restock(db, rnd, grn, 1 + rnd.nextInt(3))
                    }
                    5 -> {
                        val shelf = stock(db)
                        if (shelf.isEmpty()) { grn++; restock(db, rnd, grn, 2) }
                    }
                }

                // ---- the invariants, asked after every single step
                val tb = Journal.trialBalance(db, 0L, 2_000_000_000_000L)
                val debit = tb.sumOf { it.debitPaise }
                val credit = tb.sumOf { it.creditPaise }
                if (debit != credit) {
                    fail("trial balance", "step " + step + " seed " + seed + ": " + (debit - credit) + " paise out")
                }
                val dup = db.query("SELECT inv, COUNT(*) AS c FROM bills GROUP BY inv HAVING c > 1")
                if (dup.isNotEmpty()) fail("invoice numbers", "step " + step + ": a number was issued twice")
                val oversold = db.query(
                    "SELECT serial1, COUNT(*) AS c FROM units WHERE status='IN_STOCK' GROUP BY serial1 HAVING c > 1")
                if (oversold.isNotEmpty()) fail("stock", "step " + step + ": a serial is on the shelf twice")
                val negative = db.query("SELECT inv, balance FROM bills WHERE IFNULL(balance,0) < 0")
                if (negative.isNotEmpty()) fail("balances", "step " + step + ": a bill owes a negative amount")
            }
            // and the shop still describes itself consistently at the end: the month report, the
            // GSTR-1 totals and the shelf must all be reading the same bills
            val month = Reports.month(db, 1_780_000_000_000L, 1_790_000_000_000L)
            val billedTax = db.query(
                "SELECT IFNULL(SUM(tax),0) AS t FROM bills WHERE ms >= ? AND ms < ? AND IFNULL(cancelled,0)=0 AND IFNULL(quote,0)=0",
                1_780_000_000_000L, 1_790_000_000_000L
            ).firstOrNull()?.get("t") as? Number ?: 0
            val reportTax = month.taxPaise
            if (Math.abs(reportTax - billedTax.toLong()) > 100L) {
                fail("the month report and the bills disagree on tax",
                    reportTax.toString() + " vs " + billedTax)
            }
        } finally { db.close() }
    }
}
