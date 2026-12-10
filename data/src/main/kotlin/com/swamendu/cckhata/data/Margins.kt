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
    val inTax: Double = 0.0
) {
    val gross: Double get() = sales - cogs
    val net: Double get() = trueMargin(sales, cogs, scheme, dealerShare, subsidy)
    /** What is left to pay the government for the month. */
    val netGst: Double get() = outTax - inTax
}

private const val BILLS_IN = "FROM bills WHERE ms >= ? AND ms < ? AND IFNULL(quote,0)=0 AND IFNULL(cancelled,0)=0"

/** The margin for a period, read from the same rows the Android app reads. */
fun marginTotals(db: Db, fromMs: Long, toMs: Long): MarginTotals {
    val head = db.query(
        "SELECT IFNULL(SUM(cogs),0)/100.0 AS c, " +
        "SUM(CASE WHEN IFNULL(cogs,0) <= 400 THEN 1 ELSE 0 END) AS nc " + BILLS_IN,
        fromMs, toMs
    ).firstOrNull()

    // Sales are read line by line and taken before GST, exactly as `loadMargin` does in the
    // Android app: "the margin report was counting GST as profit". A line's value is its price
    // divided by (1 + rate), so 18,000 of goods counts as 15,254.24 of sales and the 2,745.76
    // of tax is left to the government. The bill's own total cannot be used - it carries the
    // tax, and it is net of any trade-in.
    var salesPaise = 0L
    var outTaxPaise = 0L
    var inTaxPaise = 0L
    var cogsExPaise = 0L

    val bills = db.query("SELECT IFNULL(lines,'') AS l, IFNULL(cogs,0) AS c " + BILLS_IN, fromMs, toMs)
    for (b in bills) {
        val lines = BillView.splitObjects(b["l"] as? String ?: "")
        if (lines.isEmpty()) {
            // no lines to read: fall back to the bill's own figures, never its total
            cogsExPaise += (b["c"] as? Number)?.toLong() ?: 0L
            continue
        }
        val billCogs = (b["c"] as? Number)?.toLong() ?: 0L
        val amts = lines.map { o ->
            val qty = BillView.numberField(o, "qty").let { if (it <= 0.0) 1.0 else it }
            val rate = BillView.numberField(o, "rate")
            val tr = BillView.numberField(o, "gstRate").let { if (it <= 0.0) 18.0 else it.coerceIn(0.0, 100.0) }
            val gross = Math.round(qty * rate * 100.0)
            val ex = Math.round(gross / (1.0 + tr / 100.0))
            Triple(ex, gross - ex, tr)
        }
        val sum = amts.sumOf { it.first }
        for ((ex, taxOnLine, tr) in amts) {
            salesPaise += ex
            outTaxPaise += taxOnLine
            // the distributor's GST is a credit, so the cost is what it cost without it
            val share = if (sum > 0) ex.toDouble() / sum.toDouble() else 0.0
            val cogsShare = billCogs * share
            val costEx = Math.round(cogsShare / (1.0 + tr / 100.0))
            cogsExPaise += costEx
            inTaxPaise += Math.round(cogsShare) - costEx
        }
    }

    fun d(m: Map<String, Any?>?, k: String) = (m?.get(k) as? Number)?.toDouble() ?: 0.0

    val scheme = db.query(
        "SELECT IFNULL(SUM(amount),0)/100.0 AS v FROM scheme_claims WHERE billMs >= ? AND billMs < ?",
        fromMs, toMs
    ).firstOrNull().let { (it?.get("v") as? Number)?.toDouble() ?: 0.0 }

    val share = db.query(
        "SELECT IFNULL(SUM(c.qty * IFNULL(s.dealerShare,0)),0)/100.0 AS v " +
        "FROM scheme_claims c JOIN schemes s ON s.id = c.schemeId WHERE c.billMs >= ? AND c.billMs < ?",
        fromMs, toMs
    ).firstOrNull().let { (it?.get("v") as? Number)?.toDouble() ?: 0.0 }

    val subsidy = db.query(
        "SELECT IFNULL(SUM(CASE WHEN status='SETTLED' AND (financed - receivedAmt) > 50 " +
        "THEN financed - receivedAmt ELSE 0 END),0)/100.0 AS v FROM finance WHERE ms >= ? AND ms < ?",
        fromMs, toMs
    ).firstOrNull().let { (it?.get("v") as? Number)?.toDouble() ?: 0.0 }

    return MarginTotals(
        sales = salesPaise / 100.0,
        // the cost is the distributor's price with their GST taken out: that GST is a credit
        cogs = cogsExPaise / 100.0,
        scheme = scheme, dealerShare = share, subsidy = subsidy,
        noCost = (head?.get("nc") as? Number)?.toInt() ?: 0,
        outTax = outTaxPaise / 100.0,
        inTax = inTaxPaise / 100.0
    )
}
