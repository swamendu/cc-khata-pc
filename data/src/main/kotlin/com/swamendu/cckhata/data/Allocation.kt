package com.swamendu.cckhata.data

/**
 * Which bill does a customer's money settle?
 *
 * The law answers in order (Indian Contract Act sections 59 to 61): if the customer names a bill the
 * shop must apply it there; if he says nothing the shop may choose, but must tell him; only when
 * neither chooses does it fall back to oldest first.
 *
 * So this never allocates silently. The screen suggests the oldest bill, the operator confirms, and
 * every application is written to an append-only log - because six months later the question is not
 * "what is the balance", it is "which bill did he pay, and who said so".
 */
object Allocation {

    data class OpenBill(val inv: String, val ms: Long, val date: String, val totalPaise: Long,
                        val paidPaise: Long, val balancePaise: Long) {
        val ageDays: Int get() = ((System.currentTimeMillis() - ms) / 86_400_000L).toInt()
    }

    /** Every bill of this party that still has something owing, oldest first. */
    fun openBills(db: Db, party: String): List<OpenBill> =
        db.query(
            """SELECT inv, ms, IFNULL(date,'') AS date, IFNULL(total,0) AS t,
                      IFNULL(paid,0) AS p, IFNULL(balance,0) AS b
               FROM bills
               WHERE IFNULL(cancelled,0)=0 AND IFNULL(quote,0)=0 AND IFNULL(balance,0) > 0
                 AND (LOWER(IFNULL(buyer,'')) = LOWER(?) OR IFNULL(bphone,'') = ?)
               ORDER BY ms""", party.trim(), party.trim()
        ).map {
            OpenBill(
                inv = it["inv"] as? String ?: "",
                ms = (it["ms"] as? Number)?.toLong() ?: 0L,
                date = it["date"] as? String ?: "",
                totalPaise = (it["t"] as? Number)?.toLong() ?: 0L,
                paidPaise = (it["p"] as? Number)?.toLong() ?: 0L,
                balancePaise = (it["b"] as? Number)?.toLong() ?: 0L
            )
        }

    /** The oldest bill with something owing - the suggestion, never the action. */
    fun suggestOldest(db: Db, party: String): OpenBill? = openBills(db, party).firstOrNull()

    /**
     * Apply money to one named bill.
     *
     * Refuses to take more than the bill owes, because an over-payment is an advance and belongs
     * somewhere else - quietly crediting it here would hide it.
     */
    fun apply(db: Db, inv: String, amountPaise: Long, operator: String = "",
              reason: String = "Payment received"): OpenBill {
        require(amountPaise > 0) { "an allocation of nothing is not an allocation" }
        val bill = db.query(
            "SELECT IFNULL(paid,0) AS p, IFNULL(balance,0) AS b, ms FROM bills WHERE inv = ? AND IFNULL(cancelled,0)=0",
            inv
        ).firstOrNull() ?: throw IllegalArgumentException("no such bill: " + inv)
        val balance = (bill["b"] as? Number)?.toLong() ?: 0L
        if (balance <= 0L) throw IllegalStateException(inv + " is already settled")
        if (amountPaise > balance) {
            throw IllegalArgumentException("that is more than " + inv + " owes; the rest is an advance")
        }
        val paid = (bill["p"] as? Number)?.toLong() ?: 0L
        val newPaid = paid + amountPaise
        val newBalance = balance - amountPaise

        db.tx {
            db.update("UPDATE bills SET paid = ?, balance = ? WHERE inv = ?", newPaid, newBalance, inv)
            db.update(
                """INSERT INTO allocation_events(inv, ms, amount, kind, operator, reason)
                   VALUES(?,?,?,'APPLIED',?,?)""",
                inv, System.currentTimeMillis(), amountPaise, operator.trim(), reason.trim()
            )
        }
        return openBills(db, "").firstOrNull { it.inv == inv }
            ?: OpenBill(inv, (bill["ms"] as? Number)?.toLong() ?: 0L, "", newPaid + newBalance,
                newPaid, newBalance)
    }

    /** The history of a bill's allocations, oldest first - what proves the choice was made. */
    fun events(db: Db, inv: String): List<String> =
        db.query("SELECT ms, amount, kind, operator, reason FROM allocation_events WHERE inv = ? ORDER BY id", inv)
            .map {
                Period.iso((it["ms"] as? Number)?.toLong() ?: 0L) + "  " + (it["kind"] as? String ?: "") +
                    "  " + (((it["amount"] as? Number)?.toLong() ?: 0L) / 100.0) +
                    "  " + (it["operator"] as? String ?: "") + "  " + (it["reason"] as? String ?: "")
            }
}
