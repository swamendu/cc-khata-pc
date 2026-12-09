package com.swamendu.cckhata.data

import com.swamendu.cckhata.domain.Paise

data class Settlement(
    val utr: String, val bank: String, val date: String, val amountPaise: Long,
    val mode: String, val note: String, val createdMs: Long
)

/**
 * Money arriving from a lender, ported from the settle dialog in the Android Finance screen.
 *
 * Two rules come straight from that code:
 *  - **A UTR is needed to mark money as received.** Money without a reference is not evidence.
 *  - **A batch credit must match the loans it covers.** A single transfer covering five loans is
 *    fine; a transfer that does not add up to those loans is refused.
 */
object Settlements {

    /**
     * Settles one loan, or a batch of them, against one bank credit.
     *
     * Returns null on success, or a sentence saying what is wrong - the same contract the Android
     * dialog uses when it refuses.
     */
    fun settle(
        db: Db,
        financeMs: List<Long>,
        utr: String,
        bank: String,
        date: String,
        creditedRupees: Double,
        note: String = "",
        now: Long = System.currentTimeMillis()
    ): String? {
        val ref = utr.trim()
        if (ref.isBlank()) return "A UTR is needed to mark money as received"
        if (financeMs.isEmpty()) return "Pick at least one loan to settle"
        if (creditedRupees <= 0) return "The credited amount must be more than zero"

        val rows = db.query(
            "SELECT ms, inv, financed FROM finance WHERE ms IN (" + financeMs.joinToString(",") { "?" } + ")",
            *financeMs.toTypedArray()
        )
        if (rows.size != financeMs.size) return "One of those loans no longer exists"

        val allocatedPaise = rows.sumOf { (it["financed"] as? Number)?.toLong() ?: 0L }
        val creditedPaise = Math.round(creditedRupees * 100)
        val batch = financeMs.size > 1
        if (batch && Math.abs(allocatedPaise - creditedPaise) > 50) {
            return "The credit does not match the loans it covers: " +
                Paise(allocatedPaise).format() + " of loans against " + Paise(creditedPaise).format() + " received"
        }

        db.tx {
            db.update(
                """INSERT OR REPLACE INTO settlements(utr, bank, date, amount, mode, note, createdMs)
                   VALUES(?,?,?,?,?,?,?)""",
                ref, bank.trim(), date.trim(), creditedPaise, if (batch) "TA" else "SINGLE",
                note.trim(), now
            )
            for (r in rows) {
                val ms = (r["ms"] as? Number)?.toLong() ?: 0L
                db.update(
                    "UPDATE finance SET status = 'SETTLED', settlementUtr = ?, receivedAmt = ?, settledDate = ? WHERE ms = ?",
                    ref, creditedPaise, date.trim(), ms
                )
            }
        }
        return null
    }

    fun list(db: Db, limit: Int = 100): List<Settlement> =
        db.query("SELECT utr, bank, date, amount, mode, note, createdMs FROM settlements ORDER BY createdMs DESC LIMIT ?", limit)
            .map {
                Settlement(
                    utr = it["utr"] as? String ?: "",
                    bank = it["bank"] as? String ?: "",
                    date = it["date"] as? String ?: "",
                    amountPaise = (it["amount"] as? Number)?.toLong() ?: 0L,
                    mode = it["mode"] as? String ?: "SINGLE",
                    note = it["note"] as? String ?: "",
                    createdMs = (it["createdMs"] as? Number)?.toLong() ?: 0L
                )
            }

    fun forLoan(db: Db, financeMs: Long): String? =
        db.query("SELECT settlementUtr FROM finance WHERE ms = ?", financeMs)
            .firstOrNull()?.get("settlementUtr") as? String
}
