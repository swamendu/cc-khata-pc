package com.swamendu.cckhata.data

import com.swamendu.cckhata.domain.initialOf
import com.swamendu.cckhata.domain.recencyBand
import com.swamendu.cckhata.domain.spendBand

data class CrmCustomer(
    val name: String,
    val phone: String,
    val spendPaise: Long,
    val bills: Int,
    val lastMs: Long,
    val days: Int
) {
    val letter: String get() = initialOf(name)
    val spendBand: Int get() = spendBand(spendPaise / 100.0)
    val recencyBand: Int get() = recencyBand(days)
}

/** How many customers sit in each of the 25 cells. */
data class CrmMatrix(val cells: List<Int>) {
    fun at(spend: Int, recency: Int): Int = cells[spend * 5 + recency]
}

object Crm {

    fun customers(db: Db, now: Long = System.currentTimeMillis()): List<CrmCustomer> =
        db.query("SELECT phone, name, lastMs, bills FROM customers ORDER BY name")
            .map { r ->
                val phone = r["phone"] as? String ?: ""
                val lastMs = (r["lastMs"] as? Number)?.toLong() ?: 0L
                val spend = (db.query(
                    // a bill may hold the number in any format, so compare the last ten digits -
                    // stripped of spaces, dashes and a leading plus, and nothing else
                    "SELECT IFNULL(SUM(total),0) AS s, COUNT(*) AS n FROM bills " +
                        "WHERE substr(REPLACE(REPLACE(REPLACE(bphone,' ',''),'-',''),'+',''), -10) = ? " +
                        "AND IFNULL(quote,0)=0 AND IFNULL(cancelled,0)=0",
                    phone
                ).firstOrNull())
                val spendPaise = (spend?.get("s") as? Number)?.toLong() ?: 0L
                val bills = (spend?.get("n") as? Number)?.toInt() ?: 0
                val days = if (lastMs <= 0) 9999 else ((now - lastMs) / 86_400_000L).toInt().coerceAtLeast(0)
                CrmCustomer(r["name"] as? String ?: "", phone, spendPaise, bills, lastMs, days)
            }

    fun matrix(db: Db, now: Long = System.currentTimeMillis()): CrmMatrix {
        val cells = IntArray(25)
        customers(db, now).forEach { c -> cells[c.spendBand * 5 + c.recencyBand]++ }
        return CrmMatrix(cells.toList())
    }

    fun search(db: Db, q: String, now: Long = System.currentTimeMillis()): List<CrmCustomer> {
        val s = q.trim()
        if (s.isBlank()) return customers(db, now)
        return customers(db, now).filter {
            it.name.contains(s, true) || it.phone.contains(s)
        }
    }
}
