package com.swamendu.cckhata.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class CustomerBill(
    val inv: String,
    val ms: Long,
    val date: String,
    val totalPaise: Long,
    val payMode: String,
    val models: String,
    val cancelled: Boolean
)

data class CustomerProfile(
    val name: String,
    val phone: String,
    val address: String,
    val totalPaise: Long,
    val billCount: Int,
    val outstandingPaise: Long,
    val firstMs: Long,
    val lastMs: Long,
    val days: Int,
    val history: List<CustomerBill>
) {
    /** "26 bills over one day" - the shape of a customer, not just their total. */
    val pattern: String
        get() = when {
            billCount == 0 -> "No bills yet"
            days <= 1 -> billCount.toString() + (if (billCount == 1) " bill in one day" else " bills over one day")
            else -> billCount.toString() + " bills over " + days + " days"
        }

    val since: String get() = if (firstMs <= 0) "-" else monthOf(firstMs)
}

private fun monthOf(ms: Long): String =
    SimpleDateFormat("MMM yyyy", Locale.ENGLISH).format(Date(ms))

/**
 * One customer, read from their bills rather than from what the customer row claims.
 *
 * The phone number is the key when there is one; a name is only used when the phone is missing,
 * because two Rameshes are common and a phone number is not.
 */
object CustomerDetailOf {

    private val MODEL = Regex("\"model\":\"((?:[^\"\\\\]|\\\\.)*)\"")

    fun of(db: Db, phone: String, name: String = ""): CustomerProfile? {
        val p = phone.trim()
        val n = name.trim()
        if (p.isBlank() && n.isBlank()) return null

        val rows = if (p.isNotBlank()) {
            db.query("""SELECT inv, ms, date, total, payMode, lines, IFNULL(cancelled,0) AS c
                        FROM bills WHERE bphone = ? AND IFNULL(quote,0)=0 ORDER BY ms DESC""", p)
        } else {
            db.query("""SELECT inv, ms, date, total, payMode, lines, IFNULL(cancelled,0) AS c
                        FROM bills WHERE buyer = ? AND IFNULL(quote,0)=0 ORDER BY ms DESC""", n)
        }

        val history = rows.map { r ->
            val json = r["lines"] as? String ?: ""
            CustomerBill(
                inv = r["inv"] as? String ?: "",
                ms = (r["ms"] as? Number)?.toLong() ?: 0L,
                date = r["date"] as? String ?: "",
                totalPaise = (r["total"] as? Number)?.toLong() ?: 0L,
                payMode = r["payMode"] as? String ?: "",
                models = MODEL.findAll(json).map { it.groupValues[1] }.distinct().joinToString(", "),
                cancelled = ((r["c"] as? Number)?.toInt() ?: 0) != 0
            )
        }
        val customerRow = if (p.isNotBlank())
            db.query("SELECT name, phone FROM customers WHERE phone = ?", p).firstOrNull()
        else db.query("SELECT name, phone FROM customers WHERE name = ?", n).firstOrNull()

        // an unknown phone is nothing at all; a known customer with no bills is still a profile
        if (history.isEmpty() && customerRow == null) return null

        val live = history.filter { !it.cancelled }
        val total = live.sumOf { it.totalPaise }
        val firstMs = live.minOfOrNull { it.ms } ?: 0L
        val lastMs = live.maxOfOrNull { it.ms } ?: 0L
        // how many calendar days the buying spans, counting both ends
        val days = if (firstMs <= 0 || lastMs <= 0) 0 else daysBetween(firstMs, lastMs)

        val owed = Ledger.accounts(db).firstOrNull { a ->
            (p.isNotBlank() && a.party.isNotBlank()) || a.party.equals(n, true)
        }?.netPaise ?: 0L

        val fromBill = db.query("SELECT buyer FROM bills WHERE bphone = ? ORDER BY ms LIMIT 1", p)
            .firstOrNull()?.get("buyer") as? String ?: ""

        return CustomerProfile(
            name = (customerRow?.get("name") as? String)?.ifBlank { n.ifBlank { fromBill } }
                ?: n.ifBlank { fromBill },
            phone = p.ifBlank { customerRow?.get("phone") as? String ?: "" },
            address = "",
            totalPaise = total,
            billCount = live.size,
            outstandingPaise = owed,
            firstMs = firstMs,
            lastMs = lastMs,
            days = days,
            history = history
        )
    }

    private fun startOfDay(ms: Long): Long {
        val c = java.util.Calendar.getInstance()
        c.timeInMillis = ms
        c.set(java.util.Calendar.HOUR_OF_DAY, 0)
        c.set(java.util.Calendar.MINUTE, 0)
        c.set(java.util.Calendar.SECOND, 0)
        c.set(java.util.Calendar.MILLISECOND, 0)
        return c.timeInMillis
    }

    /** Whole calendar days from the first bill to the last, counting both ends. */
    private fun daysBetween(a: Long, b: Long): Int =
        ((startOfDay(b) - startOfDay(a)) / 86_400_000L).toInt() + 1
}
