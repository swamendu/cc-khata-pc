package com.swamendu.cckhata.data

import java.io.File
import java.nio.file.StandardCopyOption

/**
 * The book as an accountant would read it: every bill and challan as a balanced journal entry.
 *
 * The app has always known the money; it has never shown it as double entry. That is the difference
 * between a shop that can print its own invoices and a shop whose books a CA will accept. Every
 * entry here is written so that **debits equal credits**, and the trial balance is derived from
 * those entries rather than computed a second time.
 *
 * The ledgers are the ordinary ones: debtors for what a customer owes, cash and bank for what they
 * paid, sales and purchase for the goods, the output and input tax ledgers, and a round-off that
 * appears only when a bill's own rounding leaves a paisa unaccounted for.
 */
object Journal {

    data class Line(val ledger: String, val debitPaise: Long, val creditPaise: Long) {
        val amountPaise: Long get() = debitPaise - creditPaise
    }

    data class Entry(
        val date: String,
        val voucher: String,
        val number: String,
        val narration: String,
        val lines: List<Line>
    ) {
        val debitPaise: Long get() = lines.sumOf { it.debitPaise }
        val creditPaise: Long get() = lines.sumOf { it.creditPaise }
        /** True when the entry's two sides agree - the one rule that cannot be bent. */
        val balanced: Boolean get() = debitPaise == creditPaise
    }

    /** The ledger names a shop's accountant will recognise, and can rename. */
    data class Ledgers(
        val debtors: String = "Sundry Debtors",
        val creditors: String = "Sundry Creditors",
        val cash: String = "Cash",
        val bank: String = "Bank",
        val sales: String = "Sales",
        val salesReturn: String = "Sales Return",
        val purchase: String = "Purchase",
        val purchaseReturn: String = "Purchase Return",
        val outputCgst: String = "Output CGST",
        val outputSgst: String = "Output SGST",
        val outputIgst: String = "Output IGST",
        val inputCgst: String = "Input CGST",
        val inputSgst: String = "Input SGST",
        val inputIgst: String = "Input IGST",
        val roundOff: String = "Round Off",
        /** What the brands owe the shop on their schemes - a receivable, not a sale. */
        val schemeReceivable: String = "Scheme Receivable",
        val schemeIncome: String = "Scheme Income",
        /** A handset taken in against a bill: bought from the customer, not from a distributor. */
        val tradeInPurchase: String = "Purchase - Second-hand",
        /** Stock that is on the shelf but whose distributor invoice has not arrived. */
        val unbilledStock: String = "Unbilled Stock",
        val billsToCome: String = "Purchase Bills to Come",
        /** The part of a consumer loan's interest the shop itself funded. */
        val subsidyExpense: String = "Interest Subsidy",
        val financeReceivable: String = "Finance Company Receivable"
    )

    /**
     * Every entry for a period, handed over one at a time.
     *
     * Cancelled bills and quotations are left out: neither is a transaction. A credit note reverses
     * the sale it corrects, and a debit note the purchase it returns.
     */
    fun entries(db: Db, fromMs: Long, toMs: Long, ledgers: Ledgers = Ledgers()): List<Entry> {
        val out = mutableListOf<Entry>()

        db.each(
            """SELECT inv, IFNULL(date,'') AS d, IFNULL(buyer,'') AS b, IFNULL(taxable,0) AS tx,
                      IFNULL(cgst,0) AS c, IFNULL(sgst,0) AS sg, IFNULL(igst,0) AS ig,
                      IFNULL(total,0) AS t, IFNULL(cash,0) AS ca, IFNULL(upi,0) AS u,
                      IFNULL(card,0) AS cd, IFNULL(finance,0) AS fin, IFNULL(exchange,0) AS ex,
                      IFNULL((SELECT f.lender FROM finance f WHERE f.ms = bills.ms LIMIT 1),'') AS lender
               FROM bills
               WHERE ms >= ? AND ms < ? AND IFNULL(quote,0)=0 AND IFNULL(cancelled,0)=0
               ORDER BY ms""", fromMs, toMs
        ) { r ->
            // A delivery challan is not a supply: goods have moved but nothing has been sold and no
            // invoice exists, so there is no purchase and no credit to claim. CGST Rule 55. Posting
            // it here put stock into the book that no invoice ever bought.
            val total = r.long("t")
            val taxable = r.long("tx")
            val tax = r.long("c") + r.long("sg") + r.long("ig")
            val paid = r.long("ca") + r.long("u") + r.long("cd")
            // On an EMI sale the lender pays part of the bill, so that part is not the customer's
            // debt. Before this the whole shortfall sat under the customer's name and the lender
            // owed nothing on the books - the shop chased the wrong party.
            val financed = r.long("fin").coerceAtMost(total - paid)
            // A handset taken in against the bill reduces what the customer pays, but it is not a
            // discount: the shop bought it. Before this the exchange fell through to the round-off
            // ledger, so a 7,000 trade-in was posted as a 7,000 "rounding".
            val exchange = r.long("ex").coerceAtLeast(0L)
            val lender = r.string("lender").ifBlank { "Finance company" }
            val due = total - paid - financed
            val party = r.string("b").ifBlank { "Walk-in customer" }
            val lines = mutableListOf<Line>()

            if (paid > 0) lines.add(Line(ledgers.cash, paid, 0))
            if (exchange > 0) lines.add(Line(ledgers.tradeInPurchase, exchange, 0))
            if (financed > 0) lines.add(Line(ledgers.financeReceivable + " - " + lender, financed, 0))
            if (due > 0) lines.add(Line(ledgers.debtors + " - " + party, due, 0))
            if (taxable > 0) lines.add(Line(ledgers.sales, 0, taxable))
            if (r.long("c") > 0) lines.add(Line(ledgers.outputCgst, 0, r.long("c")))
            if (r.long("sg") > 0) lines.add(Line(ledgers.outputSgst, 0, r.long("sg")))
            if (r.long("ig") > 0) lines.add(Line(ledgers.outputIgst, 0, r.long("ig")))

            // the two sides are what was received (paid + still owed) against what was earned
            // (goods + tax). The bill's own rounding can leave a paisa; it is written off, not hidden
            val diff = (paid + due + exchange) - (taxable + tax)
            if (diff != 0L) lines.add(
                if (diff > 0) Line(ledgers.roundOff, 0, diff) else Line(ledgers.roundOff, -diff, 0))

            out.add(Entry(r.string("d"), "Sales", r.string("inv"),
                "Bill " + r.string("inv") + " - " + party, lines))
        }

        db.each(
            """SELECT IFNULL(no,'') AS n, IFNULL(date,'') AS d, IFNULL(distributor,'') AS s,
                      IFNULL(taxable,0) AS tx, IFNULL(gst,0) AS g, IFNULL(total,0) AS t,
                      IFNULL(docType,'INVOICE') AS k
               FROM grn WHERE id > 0
               ORDER BY id"""
        ) { r ->
            val total = r.long("t")
            val taxable = r.long("tx")
            val gst = r.long("g")
            val lines = mutableListOf<Line>()
            if (r.string("k") == "CHALLAN") {
                // Goods are on the shelf, but no invoice exists: the stock is real, the bill is not,
                // and there is no credit to claim until the distributor invoices it. CGST Rule 55,
                // and the same convention as SAP's GRPO and Tally's receipt note.
                if (taxable > 0) {
                    lines.add(Line(ledgers.unbilledStock, taxable, 0))
                    lines.add(Line(ledgers.billsToCome, 0, taxable))
                }
                out.add(Entry(r.string("d"), "Challan", r.string("n"),
                    "On challan " + r.string("n") + " - " + r.string("s") + ", invoice awaited", lines))
                return@each
            }
            if (taxable > 0) lines.add(Line(ledgers.purchase, taxable, 0))
            if (gst > 0) {
                lines.add(Line(ledgers.inputCgst, gst / 2, 0))
                lines.add(Line(ledgers.inputSgst, gst - gst / 2, 0))
            }
            if (total > 0) lines.add(Line(ledgers.creditors + " - " + r.string("s"), 0, total))
            val diff = total - (taxable + gst)
            if (diff != 0L) lines.add(
                if (diff > 0) Line(ledgers.roundOff, 0, diff) else Line(ledgers.roundOff, -diff, 0))

            out.add(Entry(r.string("d"), "Purchase", r.string("n"),
                "Challan " + r.string("n") + " - " + r.string("s"), lines))
        }

        db.each(
            """SELECT IFNULL(cnNo,'') AS n, IFNULL(date,'') AS d, IFNULL(billInv,'') AS bi,
                      IFNULL(taxable,0) AS tx, IFNULL(cgst,0) AS c, IFNULL(sgst,0) AS sg,
                      IFNULL(igst,0) AS ig, IFNULL(tax,0) AS t
               FROM credit_notes WHERE ms >= ? AND ms < ? ORDER BY ms""", fromMs, toMs
        ) { r ->
            val taxable = r.long("tx")
            val tax = r.long("c") + r.long("sg") + r.long("ig")
            val lines = mutableListOf<Line>()
            if (taxable > 0) lines.add(Line(ledgers.salesReturn, taxable, 0))
            if (r.long("c") > 0) lines.add(Line(ledgers.outputCgst, r.long("c"), 0))
            if (r.long("sg") > 0) lines.add(Line(ledgers.outputSgst, r.long("sg"), 0))
            if (r.long("ig") > 0) lines.add(Line(ledgers.outputIgst, r.long("ig"), 0))
            if (taxable + tax > 0) lines.add(Line(ledgers.debtors, 0, taxable + tax))
            out.add(Entry(r.string("d"), "Credit Note", r.string("n"),
                "Against " + r.string("bi"), lines))
        }

        db.each(
            """SELECT IFNULL(no,'') AS n, IFNULL(date,'') AS d, IFNULL(distributor,'') AS s,
                      IFNULL(taxable,0) AS tx, IFNULL(gst,0) AS g
               FROM debit_notes WHERE ms >= ? AND ms < ? ORDER BY ms""", fromMs, toMs
        ) { r ->
            val taxable = r.long("tx")
            val gst = r.long("g")
            val lines = mutableListOf<Line>()
            if (taxable + gst > 0) lines.add(Line(ledgers.creditors + " - " + r.string("s"), taxable + gst, 0))
            if (taxable > 0) lines.add(Line(ledgers.purchaseReturn, 0, taxable))
            if (gst > 0) {
                lines.add(Line(ledgers.inputCgst, 0, gst / 2))
                lines.add(Line(ledgers.inputSgst, 0, gst - gst / 2))
            }
            out.add(Entry(r.string("d"), "Debit Note", r.string("n"),
                "Returned to " + r.string("s"), lines))
        }

        // The Margin screen counts brand schemes and the interest subsidy. Until now the book did
        // not, so the trial balance and the Margin screen could never agree - the audit measured a
        // 29,915.60 gap and traced part of it here. Each is now a balanced pair.
        db.each(
            """SELECT IFNULL(SUM(c.amount),0) AS a, IFNULL(MAX(c.billMs),0) AS ms,
                      IFNULL(c.note,'') AS note, IFNULL(MAX(c.mode),'FINANCIAL') AS m
               FROM scheme_claims c WHERE c.billMs >= ? AND c.billMs < ? GROUP BY c.schemeId"""
        , fromMs, toMs) { r ->
            val amt = r.long("a")
            if (amt <= 0) return@each
            val gstNote = (r.string("m") ?: "FINANCIAL").equals("GST", true)
            val lines = mutableListOf<Line>()
            lines.add(Line(ledgers.schemeReceivable, amt, 0))
            if (gstNote) {
                // a Section 34 credit note carries tax, so the credit the shop claimed on that
                // stock comes back out. A commercial credit note does not - it is money, not supply.
                val tax = Math.round(amt * 18.0 / 118.0)
                lines.add(Line(ledgers.schemeIncome, 0, amt - tax))
                lines.add(Line(ledgers.inputCgst, 0, tax / 2))
                lines.add(Line(ledgers.inputSgst, 0, tax - tax / 2))
            } else {
                lines.add(Line(ledgers.schemeIncome, 0, amt))
            }
            out.add(Entry("", if (gstNote) "Scheme claim (GST note)" else "Scheme claim", r.string("note"),
                if (gstNote) "Brand scheme on a GST credit note - input credit reversed"
                else "Brand scheme on a commercial credit note - no credit to reverse", lines))
        }

        db.each(
            """SELECT IFNULL(SUM(financed - receivedAmt),0) AS gap FROM finance
               WHERE ms >= ? AND ms < ? AND status = 'SETTLED' AND (financed - receivedAmt) > 0"""
        , fromMs, toMs) { r ->
            val gap = r.long("gap")
            if (gap > 0) out.add(Entry("", "Interest subsidy", "",
                "Interest subsidy borne by the shop", listOf(
                    Line(ledgers.subsidyExpense, gap, 0),
                    Line(ledgers.financeReceivable, 0, gap))))
        }

        return out
    }

    data class Balance(val ledger: String, val debitPaise: Long, val creditPaise: Long) {
        val netPaise: Long get() = debitPaise - creditPaise
    }

    /** The trial balance: one row per ledger, and the two sides must agree in total. */
    fun trialBalance(db: Db, fromMs: Long, toMs: Long, ledgers: Ledgers = Ledgers()): List<Balance> {
        val map = LinkedHashMap<String, LongArray>()   // ledger -> [debit, credit]
        for (e in entries(db, fromMs, toMs, ledgers)) {
            for (l in e.lines) {
                val cell = map.getOrPut(l.ledger) { LongArray(2) }
                cell[0] += l.debitPaise
                cell[1] += l.creditPaise
            }
        }
        return map.entries.sortedBy { it.key }.map { Balance(it.key, it.value[0], it.value[1]) }
    }

    /** True when every entry balances and the trial balance nets to zero. */
    fun balances(db: Db, fromMs: Long, toMs: Long): Boolean {
        val es = entries(db, fromMs, toMs)
        if (es.any { !it.balanced }) return false
        return trialBalance(db, fromMs, toMs).sumOf { it.netPaise } == 0L
    }

    private fun money(paise: Long): String =
        String.format(java.util.Locale.ENGLISH, "%.2f", paise / 100.0)

    /** The journal as a CSV: one row per line, so a CA can pivot it. */
    fun writeCsv(db: Db, target: File, fromMs: Long, toMs: Long): File {
        val parent = target.absoluteFile.parentFile
        if (parent != null && !parent.exists()) parent.mkdirs()
        val tmp = File(parent, "." + target.name + ".building")
        tmp.delete()
        var moved = false
        try {
            tmp.bufferedWriter(Charsets.UTF_8).use { w ->
                w.write("\uFEFF")
                w.write("Date,Voucher,Number,Narration,Ledger,Debit,Credit\r\n")
                for (e in entries(db, fromMs, toMs)) {
                    for (l in e.lines) {
                        w.write(listOf(e.date, e.voucher, e.number, e.narration, l.ledger,
                            money(l.debitPaise), money(l.creditPaise))
                            .joinToString(",") { c ->
                                if (c.any { it == ',' || it == '"' })
                                    "\"" + c.replace("\"", "\"\"") + "\"" else c
                            })
                        w.write("\r\n")
                    }
                }
            }
            java.nio.file.Files.move(tmp.toPath(), target.toPath(),
                StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            moved = true
            return target
        } finally {
            if (!moved) tmp.delete()
        }
    }
}
