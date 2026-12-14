package com.swamendu.cckhata.data

import com.swamendu.cckhata.domain.trueMargin

data class MarginTotals(
    val sales: Double,
    val cogs: Double,
    val scheme: Double,
    val dealerShare: Double,
    val subsidy: Double,
    val noCost: Int,
    /** GST collected from customers on these sales. */
    val outTax: Double = 0.0,
    /** GST paid to distributors inside the cost - a credit, not a cost. */
    val inTax: Double = 0.0,
    /** Sales credited back in this period: a credit note undoes the sale it corrects. */
    val credited: Double = 0.0,
    /** The tax on those credited sales, reversed with them. */
    val creditedTax: Double = 0.0,
    /** How many credit notes were issued in the period. */
    val creditNotes: Int = 0,
    /** The cost of the goods that came back with those notes - it is not spent after all. */
    val returnedCost: Double = 0.0
) {
    val gross: Double get() = sales - cogs
    val net: Double get() = trueMargin(sales, cogs, scheme, dealerShare, subsidy)
    /** What is left to pay the government for the month. */
    val netGst: Double get() = outTax - inTax
    /** Sales after the credit notes: what the shop actually kept. */
    val salesAfterCredit: Double get() = sales - credited
    /**
     * The margin once the credited sales are taken out - and this is where Tally's distinction
     * matters.
     *
     * A **sales return** puts the goods back on the shelf, so the cost comes back with them: the
     * margin falls by the credited value less that cost, which is exactly the margin that sale made.
     * A **post-sale discount** or a **price correction** moves no goods: the cost stays spent, so the
     * margin falls by the whole credited value.
     *
     * Treating both the same would either overstate the loss on a return or flatter a discount.
     */
    val netAfterCredit: Double get() = net - (credited - returnedCost)
}

private const val BILLS_IN = "FROM bills WHERE ms >= ? AND ms < ? AND IFNULL(quote,0)=0 AND IFNULL(cancelled,0)=0"

/** One brand's contribution for a period. */
data class BrandMargin(
    val brand: String,
    val sales: Double,
    val cogs: Double,
    val scheme: Double,
    val dealerShare: Double,
    val subsidy: Double,
    val outTax: Double,
    val inTax: Double
) {
    val gross: Double get() = sales - cogs
    val net: Double get() = trueMargin(sales, cogs, scheme, dealerShare, subsidy)
}

/**
 * Expenses are not caused by a brand - rent is rent. They are shared in proportion to what each
 * brand sold, and the screen calls the result a fair share, not a cost. Ported from `expenseShare`.
 */
fun expenseShare(totalExpense: Double, brandSales: Double, allSales: Double): Double =
    if (allSales <= 0.0 || totalExpense <= 0.0) 0.0 else totalExpense * (brandSales / allSales)

/** What the shop spent in the period, rent and power and wages together. */
fun expensesIn(db: Db, fromMs: Long, toMs: Long): Double =
    (db.query("SELECT IFNULL(SUM(amount),0)/100.0 AS v FROM expenses WHERE ms >= ? AND ms < ?", fromMs, toMs)
        .firstOrNull()?.get("v") as? Number)?.toDouble() ?: 0.0

/**
 * The margin, brand by brand. This is the single place the figures are worked out; `marginTotals`
 * is nothing more than the sum of these lines, so the two screens can never disagree.
 */
fun brandMargins(db: Db, fromMs: Long, toMs: Long): List<BrandMargin> {
    fun d(m: Map<String, Any?>?, k: String) = (m?.get(k) as? Number)?.toDouble() ?: 0.0

    val schemeByBill = HashMap<Long, Pair<Double, Double>>()
    db.query(
        "SELECT c.billMs AS ms, IFNULL(SUM(c.amount),0) AS a, " +
        "IFNULL(SUM(c.qty * IFNULL(s.dealerShare,0)),0) AS sh " +
        "FROM scheme_claims c JOIN schemes s ON s.id = c.schemeId GROUP BY c.billMs"
    ).forEach { schemeByBill[(it["ms"] as? Number)?.toLong() ?: 0L] = d(it, "a") to d(it, "sh") }

    val subsidyByBill = HashMap<Long, Double>()
    db.query(
        "SELECT ms, IFNULL(financed,0) AS f, IFNULL(receivedAmt,0) AS r, IFNULL(status,'PENDING') AS st FROM finance"
    ).forEach {
        if ((it["st"] as? String ?: "PENDING") == "SETTLED") {
            val gap = d(it, "f") - d(it, "r")
            if (gap > 0.5) subsidyByBill[(it["ms"] as? Number)?.toLong() ?: 0L] = gap
        }
    }

    // sales, cogs, scheme, dealerShare, subsidy, outTax, inTax
    val acc = LinkedHashMap<String, DoubleArray>()

    for (b in db.query("SELECT ms, IFNULL(lines,'') AS l, IFNULL(cogs,0) AS c " + BILLS_IN, fromMs, toMs)) {
        val ms = (b["ms"] as? Number)?.toLong() ?: 0L
        val billCogs = (b["c"] as? Number)?.toLong() ?: 0L
        val lines = BillView.splitObjects(b["l"] as? String ?: "")
        if (lines.isEmpty()) {
            // no lines to read: the bill's own cost, and whatever the scheme and the lender
            // contributed - they do not depend on reading the lines
            val sch0 = schemeByBill[ms] ?: (0.0 to 0.0)
            val row = acc.getOrPut("OTHER") { DoubleArray(7) }
            row[1] += billCogs / 100.0
            row[2] += sch0.first / 100.0
            row[3] += sch0.second / 100.0
            row[4] += (subsidyByBill[ms] ?: 0.0) / 100.0
            continue
        }
        val parsed = lines.map { o ->
            val qty = BillView.numberField(o, "qty").let { if (it <= 0.0) 1.0 else it }
            val rate = BillView.numberField(o, "rate")
            val tr = BillView.numberField(o, "gstRate").let { if (it <= 0.0) 18.0 else it.coerceIn(0.0, 100.0) }
            val gross = Math.round(qty * rate * 100.0)
            val ex = Math.round(gross / (1.0 + tr / 100.0))
            val brand = BillView.field(o, "brand").ifBlank { "OTHER" }.uppercase()
            Triple(brand, ex, gross - ex) to tr
        }
        val sum = parsed.sumOf { it.first.second }
        val sch = schemeByBill[ms] ?: (0.0 to 0.0)
        val sub = subsidyByBill[ms] ?: 0.0
        for ((triple, tr) in parsed) {
            val (brand, ex, taxOnLine) = triple
            val share = if (sum > 0) ex.toDouble() / sum.toDouble() else 0.0
            val cogsShare = billCogs * share
            val costEx = Math.round(cogsShare / (1.0 + tr / 100.0))
            val row = acc.getOrPut(brand) { DoubleArray(7) }
            row[0] += ex / 100.0
            row[1] += costEx / 100.0
            // paise in, rupees out - the row is in rupees, and all three of these arrive in paise
            row[2] += sch.first * share / 100.0
            row[3] += sch.second * share / 100.0
            row[4] += sub * share / 100.0
            row[5] += taxOnLine / 100.0
            row[6] += (Math.round(cogsShare) - costEx) / 100.0
        }
    }

    return acc.map { (brand, v) ->
        BrandMargin(brand, v[0], v[1], v[2], v[3], v[4], v[5], v[6])
    }.sortedByDescending { it.sales }
}

/** The margin for a period - the sum of the brand lines, so nothing can drift. */
fun marginTotals(db: Db, fromMs: Long, toMs: Long): MarginTotals {
    val lines = brandMargins(db, fromMs, toMs)
    val noCost = (db.query(
        "SELECT SUM(CASE WHEN IFNULL(cogs,0) <= 400 THEN 1 ELSE 0 END) AS nc " + BILLS_IN, fromMs, toMs
    ).firstOrNull()?.get("nc") as? Number)?.toInt() ?: 0

    // The scheme and the lender's shortfall are counted over the period, from the claims and the
    // loans themselves. Reading them off the bills would lose any claim whose billMs does not sit
    // inside the period - and a claim is money owed whether or not its bill can be found.
    fun v(sql: String) = (db.query(sql, fromMs, toMs).firstOrNull()?.get("v") as? Number)?.toDouble() ?: 0.0
    val scheme = v("SELECT IFNULL(SUM(amount),0)/100.0 AS v FROM scheme_claims WHERE billMs >= ? AND billMs < ?")
    val dealerShare = v(
        "SELECT IFNULL(SUM(c.qty * IFNULL(s.dealerShare,0)),0)/100.0 AS v " +
        "FROM scheme_claims c JOIN schemes s ON s.id = c.schemeId WHERE c.billMs >= ? AND c.billMs < ?")
    val subsidy = v(
        "SELECT IFNULL(SUM(CASE WHEN status='SETTLED' AND (financed - receivedAmt) > 50 " +
        "THEN financed - receivedAmt ELSE 0 END),0)/100.0 AS v FROM finance WHERE ms >= ? AND ms < ?")

    // a credit note issued in this period undoes part of what was sold in it
    val (noteCount, creditedPaise, creditedTaxPaise) = creditedIn(db, fromMs, toMs)
    val returnedCost = costReturned(db, fromMs, toMs)

    return MarginTotals(
        sales = lines.sumOf { it.sales },
        cogs = lines.sumOf { it.cogs },
        scheme = scheme,
        dealerShare = dealerShare,
        subsidy = subsidy,
        noCost = noCost,
        outTax = lines.sumOf { it.outTax },
        // Section 16: credit is claimed when the goods are received, not when they are sold. The
        // old line summed the tax inside the cost of what was sold, so a month that bought stock and
        // did not sell it showed no credit at all - and "GST to pay" disagreed with the trial balance.
        inTax = v("SELECT IFNULL(SUM(gst),0)/100.0 AS v FROM grn WHERE IFNULL(createdMs, 0) >= ? AND IFNULL(createdMs, 0) < ?"),
        credited = creditedPaise / 100.0,
        creditedTax = creditedTaxPaise / 100.0,
        creditNotes = noteCount,
        returnedCost = returnedCost / 100.0
    )
}

/** The credit notes issued in a period: how many, and what they credited back. */
fun creditedIn(db: Db, fromMs: Long, toMs: Long): Triple<Int, Long, Long> {
    val r = db.query(
        "SELECT COUNT(*) AS n, IFNULL(SUM(taxable),0) AS t, IFNULL(SUM(tax),0) AS x " +
            "FROM credit_notes WHERE ms >= ? AND ms < ?", fromMs, toMs
    ).firstOrNull()
    return Triple(
        (r?.get("n") as? Number)?.toInt() ?: 0,
        (r?.get("t") as? Number)?.toLong() ?: 0L,
        (r?.get("x") as? Number)?.toLong() ?: 0L
    )
}

/**
 * The cost of the goods that came back with a sales return.
 *
 * This is the distinction Tally gets right and a plain total gets wrong: a **return** puts the
 * goods back on the shelf, so the cost is not spent after all. A **discount** or a **correction**
 * moves nothing, so its cost stays spent.
 */
fun costReturned(db: Db, fromMs: Long, toMs: Long): Long {
    val invoices = db.query(
        "SELECT IFNULL(billInv,'') AS inv FROM credit_notes " +
            "WHERE ms >= ? AND ms < ? AND IFNULL(nature,'RETURN') = 'RETURN'", fromMs, toMs
    ).map { it["inv"] as? String ?: "" }.filter { it.isNotBlank() }

    var total = 0L
    for (inv in invoices) {
        val bill = BillView.byInv(db, inv) ?: continue
        for (line in bill.lines) {
            if (line.serial.isBlank()) continue
            val row = db.query("SELECT IFNULL(cost,0) AS c FROM units WHERE serial1 = ?", line.serial).firstOrNull()
            val unitCost = (row?.get("c") as? Number)?.toLong() ?: 0L
            total += Math.round(line.qty * unitCost)
        }
    }
    return total
}
