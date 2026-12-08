package com.swamendu.cckhata.data

data class FinanceRow(
    val ms: Long,
    val inv: String,
    val date: String,
    val buyer: String,
    val phone: String,
    val lender: String,
    val tenure: Int,
    val loanId: String,
    val financedPaise: Long,
    val disbursedPaise: Long,
    val receivedPaise: Long,
    val status: String,
    val note: String
) {
    val settled: Boolean get() = status == "SETTLED"
    /** What the shop actually bore: the loan minus what the lender finally paid. */
    val subsidyPaise: Long get() = if (settled && financedPaise - receivedPaise > 50) financedPaise - receivedPaise else 0L
}

data class FinanceSummary(
    val count: Int,
    val financedPaise: Long,
    val disbursedPaise: Long,
    val receivedPaise: Long,
    val subsidyPaise: Long,
    val pendingPaise: Long
)

/**
 * A financed sale. The shop does not get the money on the day; the lender pays later, sometimes
 * short, and that shortfall is a cost the shop bears - which is why the margin screen subtracts it.
 */
object Finance {

    fun list(db: Db): List<FinanceRow> =
        db.query(
            """SELECT ms, inv, date, buyer, phone, lender, tenure, loanId, financed, disbursed,
                      receivedAmt, status, note FROM finance ORDER BY ms DESC"""
        ).map { r(it) }

    private fun r(m: Map<String, Any?>) = FinanceRow(
        ms = (m["ms"] as? Number)?.toLong() ?: 0L,
        inv = m["inv"] as? String ?: "",
        date = m["date"] as? String ?: "",
        buyer = m["buyer"] as? String ?: "",
        phone = m["phone"] as? String ?: "",
        lender = m["lender"] as? String ?: "",
        tenure = (m["tenure"] as? Number)?.toInt() ?: 0,
        loanId = m["loanId"] as? String ?: "",
        financedPaise = (m["financed"] as? Number)?.toLong() ?: 0L,
        disbursedPaise = (m["disbursed"] as? Number)?.toLong() ?: 0L,
        receivedPaise = (m["receivedAmt"] as? Number)?.toLong() ?: 0L,
        status = m["status"] as? String ?: "PENDING",
        note = m["note"] as? String ?: ""
    )

    fun record(
        db: Db,
        inv: String,
        buyer: String = "",
        phone: String = "",
        lender: String = "",
        tenure: Int = 0,
        loanId: String = "",
        financedRupees: Double = 0.0,
        disbursedRupees: Double = 0.0,
        note: String = "",
        now: Long = System.currentTimeMillis()
    ): Long {
        require(inv.isNotBlank()) { "a finance line belongs to an invoice" }
        require(financedRupees > 0) { "a finance line needs an amount" }
        // ms is the key: two lines saved in the same millisecond must not overwrite each other
        val lastMs = (db.query("SELECT IFNULL(MAX(ms),0) AS m FROM finance")
            .firstOrNull()?.get("m") as? Number)?.toLong() ?: 0L
        val stamp = maxOf(now, lastMs + 1)
        db.update(
            """INSERT OR REPLACE INTO finance(ms, inv, date, buyer, phone, lender, tenure, loanId,
               financed, disbursed, receivedAmt, status, note)
               VALUES(?,?,?,?,?,?,?,?,?,?,0,'PENDING',?)""",
            stamp, inv.trim(), Billing.today(stamp), buyer.trim(), phone.trim(), lender.trim(),
            tenure, loanId.trim(), Math.round(financedRupees * 100), Math.round(disbursedRupees * 100),
            note.trim()
        )
        return stamp
    }

    /** The lender has paid, and paid this much. Anything short is the shop's cost. */
    fun settle(db: Db, ms: Long, receivedRupees: Double, note: String = "") {
        require(receivedRupees >= 0) { "a settlement cannot be negative" }
        db.update(
            "UPDATE finance SET status = 'SETTLED', receivedAmt = ?, note = CASE WHEN ? = '' THEN note ELSE ? END WHERE ms = ?",
            Math.round(receivedRupees * 100), note.trim(), note.trim(), ms
        )
    }

    fun summary(db: Db): FinanceSummary {
        val rows = list(db)
        return FinanceSummary(
            count = rows.size,
            financedPaise = rows.sumOf { it.financedPaise },
            disbursedPaise = rows.sumOf { it.disbursedPaise },
            receivedPaise = rows.sumOf { it.receivedPaise },
            subsidyPaise = rows.sumOf { it.subsidyPaise },
            pendingPaise = rows.filter { !it.settled }.sumOf { it.financedPaise }
        )
    }
}
