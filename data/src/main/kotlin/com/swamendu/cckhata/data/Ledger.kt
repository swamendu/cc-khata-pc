package com.swamendu.cckhata.data

data class LedgerEntry(
    val id: Long,
    val ms: Long,
    val date: String,
    val party: String,
    val type: String,
    val amtPaise: Long,
    val note: String
) {
    val debit: Boolean get() = type == "DEBIT"
}

data class LedgerAccount(
    val party: String,
    val billsPaise: Long,
    val khataPaise: Long
) {
    /** What the party still owes. A negative figure means the shop owes them. */
    val netPaise: Long get() = billsPaise + khataPaise
}

/**
 * The khata.
 *
 * Two things feed it: a bill that was not paid in full, and a manual entry. DEBIT is what the
 * party owes the shop, CREDIT is what they have paid. Nothing is netted off silently, and a
 * party the shop owes shows as a negative - which is the truth, not an error.
 */
object Ledger {

    fun add(
        db: Db,
        party: String,
        amountRupees: Double,
        debit: Boolean,
        note: String = "",
        now: Long = System.currentTimeMillis()
    ): Long {
        require(party.isNotBlank()) { "an entry needs a party" }
        require(amountRupees > 0) { "an entry must be more than zero" }
        db.update(
            "INSERT INTO ledger(ms, date, party, type, amt, descr) VALUES(?,?,?,?,?,?)",
            now, Billing.today(now), party.trim(), if (debit) "DEBIT" else "CREDIT",
            Math.round(amountRupees * 100), note.trim()
        )
        return (db.query("SELECT last_insert_rowid() AS id").firstOrNull()?.get("id") as? Number)?.toLong() ?: 0L
    }

    fun remove(db: Db, id: Long) {
        db.update("DELETE FROM ledger WHERE id = ?", id)
    }

    fun entries(db: Db, limit: Int = 500): List<LedgerEntry> =
        db.query("SELECT id, ms, date, party, type, amt, descr FROM ledger ORDER BY ms DESC, id DESC LIMIT ?", limit)
            .map {
                LedgerEntry(
                    id = (it["id"] as? Number)?.toLong() ?: 0L,
                    ms = (it["ms"] as? Number)?.toLong() ?: 0L,
                    date = it["date"] as? String ?: "",
                    party = it["party"] as? String ?: "",
                    type = it["type"] as? String ?: "DEBIT",
                    amtPaise = (it["amt"] as? Number)?.toLong() ?: 0L,
                    note = it["descr"] as? String ?: ""
                )
            }

    /** Every party with a bill unpaid or a khata entry, and what they owe. */
    fun accounts(db: Db): List<LedgerAccount> {
        val bills = HashMap<String, Long>()
        db.query(
            """SELECT buyer, IFNULL(SUM(total - IFNULL(paid,0)),0) AS d FROM bills
               WHERE IFNULL(quote,0)=0 AND IFNULL(cancelled,0)=0 GROUP BY buyer"""
        ).forEach { r ->
            val name = (r["buyer"] as? String ?: "").trim()
            val due = (r["d"] as? Number)?.toLong() ?: 0L
            if (name.isNotBlank() && due != 0L) bills[name] = (bills[name] ?: 0L) + due
        }
        val khata = HashMap<String, Long>()
        db.query("SELECT party, type, IFNULL(SUM(amt),0) AS a FROM ledger GROUP BY party, type").forEach { r ->
            val name = (r["party"] as? String ?: "").trim()
            val amt = (r["a"] as? Number)?.toLong() ?: 0L
            val signed = if ((r["type"] as? String) == "DEBIT") amt else -amt
            khata[name] = (khata[name] ?: 0L) + signed
        }
        val names = (bills.keys + khata.keys).filter { it.isNotBlank() }.toSet()
        return names.map { LedgerAccount(it, bills[it] ?: 0L, khata[it] ?: 0L) }
            .sortedByDescending { it.netPaise }
    }

    /** Everything still owed to the shop, bills and khata together. Negative means the shop owes. */
    fun totalReceivablePaise(db: Db): Long = accounts(db).sumOf { it.netPaise }

    fun dayBook(db: Db, limit: Int = 200): List<LedgerEntry> = entries(db, limit)
}
