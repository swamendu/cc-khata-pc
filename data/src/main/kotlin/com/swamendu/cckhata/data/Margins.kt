package com.swamendu.cckhata.data

import com.swamendu.cckhata.domain.trueMargin

data class MarginTotals(
    val sales: Double,
    val cogs: Double,
    val scheme: Double,
    val dealerShare: Double,
    val subsidy: Double,
    val noCost: Int
) {
    val gross: Double get() = sales - cogs
    val net: Double get() = trueMargin(sales, cogs, scheme, dealerShare, subsidy)
}

private const val BILLS_IN = "FROM bills WHERE ms >= ? AND ms < ? AND IFNULL(quote,0)=0 AND IFNULL(cancelled,0)=0"

/** The margin for a period, read from the same rows the Android app reads. */
fun marginTotals(db: Db, fromMs: Long, toMs: Long): MarginTotals {
    val head = db.query(
        // Sales are before GST: what the shop sold, not what it collected for the government.
        // Ported from PP-8.1-8.3 in the Android app - "the margin report was counting GST as profit".
        "SELECT IFNULL(SUM(IFNULL(taxable,0)+IFNULL(cgst,0)+IFNULL(sgst,0)+IFNULL(igst,0)),0)/100.0 AS s, " +
            "IFNULL(SUM(cogs),0)/100.0 AS c, " +
        "SUM(CASE WHEN IFNULL(cogs,0) <= 400 THEN 1 ELSE 0 END) AS nc " + BILLS_IN,
        fromMs, toMs
    ).firstOrNull()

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

    return MarginTotals(d(head, "s"), d(head, "c"), scheme, share, subsidy,
        (head?.get("nc") as? Number)?.toInt() ?: 0)
}
