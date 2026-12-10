package com.swamendu.cckhata.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class DayBrand(val day: String, val brand: String, val units: Double, val valuePaise: Long)

/**
 * Sales per day per brand, ported from the `sales_day` rebuild in the Android app.
 *
 * It is a **derived** table: thrown away and rebuilt from the bills, never written to by hand. A
 * bill carries the brands on its lines, and the bill's cost is apportioned across those brands by
 * their share of the amount - so a bill of one phone and one guard does not put the whole cost on
 * the phone.
 */
object SalesDay {

    fun dayOf(ms: Long): String =
        SimpleDateFormat("dd/MM/yyyy", Locale.ENGLISH).format(Date(ms))

    /** Rebuilds the whole table from the bills. Returns the number of rows written. */
    fun rebuild(db: Db): Int {
        val rows = db.query(
            """SELECT ms, IFNULL(lines,'') AS l, IFNULL(cogs,0) AS c FROM bills
               WHERE IFNULL(quote,0)=0 AND IFNULL(cancelled,0)=0 ORDER BY ms"""
        )
        // day|brand -> [units, value, cogs, bills]
        val agg = LinkedHashMap<String, DoubleArray>()
        val msOfDay = HashMap<String, Long>()
        for (r in rows) {
            val ms = (r["ms"] as? Number)?.toLong() ?: 0L
            val json = r["l"] as? String ?: ""
            val cogsPaise = ((r["c"] as? Number)?.toLong() ?: 0L).toDouble()
            val day = dayOf(ms)
            msOfDay[day] = maxOf(msOfDay[day] ?: 0L, ms)

            val units = HashMap<String, Double>()
            val amount = HashMap<String, Double>()
            for (o in com.swamendu.cckhata.data.BillView.splitObjects(json)) {
                val brand = com.swamendu.cckhata.data.BillView.field(o, "brand").ifBlank { "UNBRANDED" }.uppercase()
                val qty = com.swamendu.cckhata.data.BillView.numberField(o, "qty").let { if (it <= 0.0) 1.0 else it }
                val rate = com.swamendu.cckhata.data.BillView.numberField(o, "rate")
                units[brand] = (units[brand] ?: 0.0) + qty
                amount[brand] = (amount[brand] ?: 0.0) + qty * rate * 100.0
            }
            val sum = amount.values.sum()
            for (b in units.keys) {
                val key = day + "|" + b
                val row = agg.getOrPut(key) { DoubleArray(4) }
                row[0] += units[b] ?: 0.0
                row[1] += amount[b] ?: 0.0
                row[2] += cogsPaise * (if (sum > 0) (amount[b] ?: 0.0) / sum else 0.0)
                row[3] += 1.0
            }
        }

        db.tx {
            db.update("DELETE FROM sales_day")
            for ((k, v) in agg) {
                val parts = k.split("|")
                if (parts.size < 2) continue
                // the day is stored as a number too: "31/12/2026" sorted as text comes after
                // "01/01/2027", so a date range compared as strings silently reads the wrong days
                db.update(
                    "INSERT OR REPLACE INTO sales_day(day, brand, units, value, cogs, bills, ms) VALUES(?,?,?,?,?,?,?)",
                    parts[0], parts[1], v[0], Math.round(v[1]), Math.round(v[2]), v[3].toInt(),
                    msOfDay.getOrDefault(parts[0], 0L)
                )
            }
        }
        return agg.size
    }

    /** Rows between two instants. Compared as numbers, never as text. */
    fun between(db: Db, fromMs: Long, toMs: Long): List<DayBrand> =
        db.query(
            """SELECT day, brand, IFNULL(units,0) AS u, IFNULL(value,0) AS v FROM sales_day
               WHERE ms >= ? AND ms < ? ORDER BY ms DESC, v DESC""", fromMs, toMs
        ).map {
            DayBrand(
                day = it["day"] as? String ?: "",
                brand = it["brand"] as? String ?: "",
                units = (it["u"] as? Number)?.toDouble() ?: 0.0,
                valuePaise = (it["v"] as? Number)?.toLong() ?: 0L
            )
        }

    fun isEmpty(db: Db): Boolean =
        ((db.query("SELECT COUNT(*) AS n FROM sales_day").firstOrNull()?.get("n") as? Number)?.toInt() ?: 0) == 0

    /** Brand totals for a period, heaviest first. */
    fun byBrand(db: Db, fromMs: Long, toMs: Long): List<Pair<String, Pair<Double, Long>>> {
        val acc = LinkedHashMap<String, Pair<Double, Long>>()
        for (r in between(db, fromMs, toMs)) {
            val prev = acc[r.brand] ?: (0.0 to 0L)
            acc[r.brand] = (prev.first + r.units) to (prev.second + r.valuePaise)
        }
        return acc.entries.map { it.key to it.value }.sortedByDescending { it.second.second }
    }
}
