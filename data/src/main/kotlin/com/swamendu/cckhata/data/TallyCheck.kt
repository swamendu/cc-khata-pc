package com.swamendu.cckhata.data

/**
 * A Tally voucher is a balanced set of ledger legs, and Tally refuses the whole import if one
 * voucher does not balance. The shop finds out at the CA's desk, three weeks later.
 *
 * This checks the bills before anything is written: for each sale, the party leg plus the tax legs
 * plus the round-off leg must come to exactly the invoice total, and the tax must equal the sum of
 * its three parts. It returns every bill that would be rejected rather than stopping at the first.
 */
object TallyCheck {

    data class Problem(val inv: String, val what: String)

    /**
     * The same arithmetic the export writes, read back. A bill that fails here would fail in Tally,
     * so the export refuses to write rather than hand over a file that half-imports.
     */
    fun sales(db: Db, fromMs: Long, toMs: Long): List<Problem> {
        val out = mutableListOf<Problem>()
        db.each(
            """SELECT IFNULL(inv,'') AS i, IFNULL(taxable,0) AS tx, IFNULL(cgst,0) AS c,
                      IFNULL(sgst,0) AS s, IFNULL(igst,0) AS ig, IFNULL(total,0) AS t,
                      IFNULL(tax,0) AS tax
               FROM bills
               WHERE ms >= ? AND ms < ? AND IFNULL(quote,0)=0 AND IFNULL(cancelled,0)=0
               ORDER BY ms""", fromMs, toMs
        ) { r ->
            val inv = r.string("i")
            val total = r.long("t")
            val taxable = r.long("tx")
            val cgst = r.long("c"); val sgst = r.long("s"); val igst = r.long("ig")
            val tax = cgst + sgst + igst
            if (tax != r.long("tax")) {
                out.add(Problem(inv, "the tax parts add to " + (tax / 100.0) +
                    " but the bill says " + (r.long("tax") / 100.0)))
            }
            // the round-off leg is what makes the voucher balance; if it is missing the voucher is short
            val diff = total - (taxable + tax)
            if (total <= 0L) out.add(Problem(inv, "the invoice total is zero"))
            if (taxable <= 0L) out.add(Problem(inv, "the taxable value is zero, so Sales would be blank"))
            if (diff != 0L && Math.abs(diff) > 100L) {
                // more than a rupee out is not rounding, it is a bill whose parts do not add up
                out.add(Problem(inv, "the legs are " + (diff / 100.0) + " short of the invoice total"))
            }
        }
        return out
    }

    /** Purchases: the distributor leg must equal purchase plus input tax, and only invoices count. */
    fun purchases(db: Db, fromMs: Long, toMs: Long): List<Problem> {
        val out = mutableListOf<Problem>()
        db.each(
            """SELECT IFNULL(no,'') AS n, IFNULL(taxable,0) AS tx, IFNULL(gst,0) AS g,
                      IFNULL(total,0) AS t, IFNULL(docType,'INVOICE') AS k
               FROM grn WHERE IFNULL(createdMs,0) >= ? AND IFNULL(createdMs,0) < ? ORDER BY id""",
            fromMs, toMs
        ) { r ->
            if (r.string("k") == "CHALLAN") return@each   // not a purchase, not exported as one
            val total = r.long("t")
            val parts = r.long("tx") + r.long("g")
            if (total != parts && Math.abs(total - parts) > 100L) {
                out.add(Problem(r.string("n"),
                    "the challan total " + (total / 100.0) + " is not purchase " + (r.long("tx") / 100.0) +
                        " plus tax " + (r.long("g") / 100.0)))
            }
        }
        return out
    }

    /** Everything that would stop Tally accepting the file, in one list. */
    fun all(db: Db, fromMs: Long, toMs: Long): List<Problem> =
        sales(db, fromMs, toMs) + purchases(db, fromMs, toMs)

    /** Refuse to write a file that Tally will reject halfway through. */
    fun requireClean(db: Db, fromMs: Long, toMs: Long) {
        val problems = all(db, fromMs, toMs)
        if (problems.isNotEmpty()) {
            val first = problems.take(3).joinToString("; ") { it.inv + ": " + it.what }
            throw IllegalStateException("the export would not import: " + problems.size +
                " bill(s) do not balance - " + first)
        }
    }
}
