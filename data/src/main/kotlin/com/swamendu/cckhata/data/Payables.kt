package com.swamendu.cckhata.data

import com.swamendu.cckhata.domain.ageBucket
import com.swamendu.cckhata.domain.Paise

data class GrnRow(
    val id: Long,
    val no: String,
    val distributor: String,
    val date: String,
    val totalPaise: Long,
    val branch: String
)

data class DistributorOwed(
    val distributor: String,
    val billedPaise: Long,
    val paidPaise: Long,
    val oldestMs: Long,
    val days: Int,
    /** Stock sent back: money that is no longer owed, and needs a debit note to say so. */
    val returnedPaise: Long = 0L
) {
    /** Negative means the shop has paid more than it was billed - a credit, not a debt. */
    val balancePaise: Long get() = billedPaise - paidPaise - returnedPaise
    val bucket: String get() = ageBucket(days)
}

data class PaymentRow(
    val id: Long,
    val distributor: String,
    val ms: Long,
    val amountPaise: Long,
    val mode: String,
    val ref: String
)

/**
 * What the shop owes each distributor.
 *
 * The books are simple on purpose: everything received on a GRN is owed, every payment reduces
 * it. Nothing is netted off silently, and an overpayment shows as a negative balance rather than
 * disappearing.
 */
object Payables {

    fun register(db: Db, limit: Int = 200): List<GrnRow> =
        db.query("SELECT id, no, distributor, date, total, branch FROM grn ORDER BY id DESC LIMIT ?", limit)
            .map {
                GrnRow(
                    id = (it["id"] as? Number)?.toLong() ?: 0L,
                    no = it["no"] as? String ?: "",
                    distributor = it["distributor"] as? String ?: "",
                    date = it["date"] as? String ?: "",
                    totalPaise = (it["total"] as? Number)?.toLong() ?: 0L,
                    branch = it["branch"] as? String ?: ""
                )
            }

    fun outstanding(db: Db, now: Long = System.currentTimeMillis()): List<DistributorOwed> {
        val billed = LinkedHashMap<String, Long>()
        val oldest = LinkedHashMap<String, Long>()
        for (r in db.query("SELECT distributor, IFNULL(SUM(total),0) AS s, IFNULL(MIN(createdMs),0) AS o, IFNULL(MIN(id),0) AS f FROM grn GROUP BY distributor")) {
            val d = r["distributor"] as? String ?: ""
            billed[d] = (r["s"] as? Number)?.toLong() ?: 0L
            val o = (r["o"] as? Number)?.toLong() ?: 0L
            oldest[d] = if (o > 0) o else 0L
        }
        val paid = HashMap<String, Long>()
        for (r in db.query("SELECT distributor, IFNULL(SUM(amount),0) AS s FROM grn_payments GROUP BY distributor")) {
            paid[r["distributor"] as? String ?: ""] = (r["s"] as? Number)?.toLong() ?: 0L
        }
        // a phone that went back to the distributor is money no longer owed. Without this the
        // shop pays for stock it returned.
        val returned = HashMap<String, Long>()
        for (r in db.query("SELECT distributor, IFNULL(SUM(total),0) AS s FROM debit_notes GROUP BY distributor")) {
            returned[r["distributor"] as? String ?: ""] = (r["s"] as? Number)?.toLong() ?: 0L
        }
        return billed.map { (d, b) ->
            val o = oldest[d] ?: 0L
            val days = if (o <= 0) 0 else ((now - o) / 86_400_000L).toInt().coerceAtLeast(0)
            DistributorOwed(d, b, paid[d] ?: 0L, o, days, returned[d] ?: 0L)
        }.sortedByDescending { it.balancePaise }
    }

    fun recordPayment(
        db: Db,
        distributor: String,
        amountRupees: Double,
        mode: String = "NEFT",
        ref: String = "",
        note: String = "",
        now: Long = System.currentTimeMillis()
    ): Long {
        require(distributor.isNotBlank()) { "a payment needs a distributor" }
        require(amountRupees > 0) { "a payment must be more than zero" }
        db.update(
            "INSERT INTO grn_payments(distributor, ms, amount, mode, ref, note, kind) VALUES(?,?,?,?,?,?,'PAYMENT')",
            distributor.trim(), now, Math.round(amountRupees * 100), mode.trim(), ref.trim(), note.trim()
        )
        return (db.query("SELECT last_insert_rowid() AS id").firstOrNull()?.get("id") as? Number)?.toLong() ?: 0L
    }

    fun payments(db: Db, limit: Int = 100): List<PaymentRow> =
        db.query("SELECT id, distributor, ms, amount, mode, ref FROM grn_payments ORDER BY ms DESC LIMIT ?", limit)
            .map {
                PaymentRow(
                    (it["id"] as? Number)?.toLong() ?: 0L,
                    it["distributor"] as? String ?: "",
                    (it["ms"] as? Number)?.toLong() ?: 0L,
                    (it["amount"] as? Number)?.toLong() ?: 0L,
                    it["mode"] as? String ?: "",
                    it["ref"] as? String ?: ""
                )
            }

    fun totalOwedPaise(db: Db): Long = outstanding(db).sumOf { it.balancePaise }

    fun asPaise(v: Long): Paise = Paise(v)
}
