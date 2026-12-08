package com.swamendu.cckhata.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class SalesSummary(
    val bills: Int,
    val salesPaise: Long,
    val taxablePaise: Long,
    val cgstPaise: Long,
    val sgstPaise: Long,
    val igstPaise: Long,
    val cashPaise: Long,
    val upiPaise: Long,
    val cardPaise: Long,
    val discountPaise: Long
) {
    val taxPaise: Long get() = cgstPaise + sgstPaise + igstPaise
    val averagePaise: Long get() = if (bills == 0) 0L else salesPaise / bills
}

data class DayRow(val day: String, val bills: Int, val salesPaise: Long, val taxPaise: Long)

/**
 * What the shop sold in a period.
 *
 * Cancelled bills and quotes are excluded everywhere, because a quote is not a sale and a
 * cancelled bill never happened. Everything is summed in paise and only turned into rupees for
 * the screen.
 */
object SalesReport {

    private const val WHERE = " WHERE ms >= ? AND ms < ? AND IFNULL(quote,0)=0 AND IFNULL(cancelled,0)=0"

    fun summary(db: Db, fromMs: Long, toMs: Long): SalesSummary {
        val r = db.query(
            """SELECT COUNT(*) AS n, IFNULL(SUM(total),0) AS s, IFNULL(SUM(taxable),0) AS tx,
                      IFNULL(SUM(cgst),0) AS c, IFNULL(SUM(sgst),0) AS sg, IFNULL(SUM(igst),0) AS ig,
                      IFNULL(SUM(cash),0) AS ca, IFNULL(SUM(upi),0) AS up, IFNULL(SUM(card),0) AS cd,
                      IFNULL(SUM(bd),0) AS bd
               FROM bills$WHERE""", fromMs, toMs
        ).firstOrNull()
        fun l(k: String) = (r?.get(k) as? Number)?.toLong() ?: 0L
        return SalesSummary(
            bills = l("n").toInt(),
            salesPaise = l("s"),
            taxablePaise = l("tx"),
            cgstPaise = l("c"),
            sgstPaise = l("sg"),
            igstPaise = l("ig"),
            cashPaise = l("ca"),
            upiPaise = l("up"),
            cardPaise = l("cd"),
            discountPaise = l("bd")
        )
    }

    fun byDay(db: Db, fromMs: Long, toMs: Long): List<DayRow> {
        val fmt = SimpleDateFormat("dd/MM/yyyy", Locale.ENGLISH)
        val days = LinkedHashMap<String, Triple<Int, Long, Long>>()
        db.query("SELECT ms, total, tax FROM bills$WHERE ORDER BY ms", fromMs, toMs).forEach { r ->
            val ms = (r["ms"] as? Number)?.toLong() ?: 0L
            val day = fmt.format(Date(ms))
            val total = (r["total"] as? Number)?.toLong() ?: 0L
            val tax = (r["tax"] as? Number)?.toLong() ?: 0L
            val cur = days[day] ?: Triple(0, 0L, 0L)
            days[day] = Triple(cur.first + 1, cur.second + total, cur.third + tax)
        }
        return days.map { (d, v) -> DayRow(d, v.first, v.second, v.third) }
    }

    /** The payment mix, so the drawer can be counted against it. */
    fun paymentMix(s: SalesSummary): List<Pair<String, Long>> = listOf(
        "Cash" to s.cashPaise,
        "UPI" to s.upiPaise,
        "Card" to s.cardPaise
    )
}
