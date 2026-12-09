package com.swamendu.cckhata.data

import java.text.SimpleDateFormat
import java.util.Locale

data class StockSummary(
    val models: Int,
    val units: Int,
    val costPaise: Long,
    val taxablePaise: Long,
    val mrpPaise: Long,
    val lowCount: Int,
    val awaitingSerials: Int
)

data class BrandStock(val brand: String, val qty: Int, val costPaise: Long)

data class AgeBucket(val label: String, val units: Int, val costPaise: Long)

data class StockModelRow(
    val model: String,
    val brand: String,
    val qty: Int,
    val costPaise: Long,
    val mrpPaise: Long
)

/**
 * What is actually on the shelf.
 *
 * Ported from `StockScreen` in the Android app: cost value, taxable value, MRP value, low stock,
 * units awaiting a serial, brand-wise totals and ageing by days since the unit was received.
 *
 * The Android screen prints the same figure for "cost value" and "taxable value". Here the
 * taxable value is the cost less GST at the model's own rate, because a shop reading its stock
 * value against a return needs the ex-GST number, not a copy of the cost.
 */
object StockReport {

    private const val IN_HAND = "IFNULL(status,'') <> 'SOLD'"

    private fun gstOf(db: Db): Map<String, Double> =
        Master.models(db).associate { it.name.trim().uppercase() to it.gstRate }

    fun summary(db: Db): StockSummary {
        val gst = gstOf(db)
        val rows = db.query(
            "SELECT IFNULL(sku,'') AS s, IFNULL(cost,0) AS c, IFNULL(mrp,0) AS m, IFNULL(serial1,'') AS ser, IFNULL(status,'') AS st FROM units WHERE $IN_HAND"
        )
        var units = 0
        var cost = 0L
        var taxable = 0L
        var mrp = 0L
        var awaiting = 0
        val perModel = HashMap<String, Int>()
        rows.forEach { r ->
            val model = (r["s"] as? String ?: "").trim().uppercase()
            val c = (r["c"] as? Number)?.toLong() ?: 0L
            val m = (r["m"] as? Number)?.toLong() ?: 0L
            val rate = gst[model] ?: 18.0
            units++
            cost += c
            taxable += Math.round(c / (1.0 + rate / 100.0))
            mrp += m
            perModel[model] = (perModel[model] ?: 0) + 1
            val ser = (r["ser"] as? String ?: "").trim()
            if (ser.isBlank() || (r["st"] as? String) == "PENDING") awaiting++
        }
        return StockSummary(
            models = perModel.size,
            units = units,
            costPaise = cost,
            taxablePaise = taxable,
            mrpPaise = mrp,
            lowCount = perModel.values.count { it <= 1 },
            awaitingSerials = awaiting
        )
    }

    fun byBrand(db: Db): List<BrandStock> {
        val gst = gstOf(db)
        val catalogue = Master.models(db).associate { it.name.trim().uppercase() to it.brand }
        val acc = HashMap<String, Pair<Int, Long>>()
        db.query("SELECT IFNULL(sku,'') AS s, IFNULL(cost,0) AS c FROM units WHERE $IN_HAND").forEach { r ->
            val model = (r["s"] as? String ?: "").trim().uppercase()
            val brand = catalogue[model]?.ifBlank { null } ?: "UNBRANDED"
            val c = (r["c"] as? Number)?.toLong() ?: 0L
            val prev = acc[brand] ?: (0 to 0L)
            acc[brand] = (prev.first + 1) to (prev.second + c)
        }
        return acc.map { (b, v) -> BrandStock(b, v.first, v.second) }.sortedByDescending { it.costPaise }
    }

    fun models(db: Db): List<StockModelRow> {
        val catalogue = Master.models(db).associate { it.name.trim().uppercase() to it.brand }
        val acc = HashMap<String, Triple<Int, Long, Long>>()
        db.query("SELECT IFNULL(sku,'') AS s, IFNULL(cost,0) AS c, IFNULL(mrp,0) AS m FROM units WHERE $IN_HAND").forEach { r ->
            val model = (r["s"] as? String ?: "").trim().uppercase()
            val c = (r["c"] as? Number)?.toLong() ?: 0L
            val m = (r["m"] as? Number)?.toLong() ?: 0L
            val prev = acc[model] ?: Triple(0, 0L, 0L)
            acc[model] = Triple(prev.first + 1, prev.second + c, prev.third + m)
        }
        return acc.map { (m, v) ->
            StockModelRow(m, catalogue[m] ?: "UNBRANDED", v.first, v.second, v.third)
        }.sortedByDescending { it.costPaise }
    }

    /** Days since the unit was received, not the distributor's credit period. */
    fun ageing(db: Db, now: Long = System.currentTimeMillis()): List<AgeBucket> {
        val labels = listOf("0-30" to (0L..30L), "31-60" to (31L..60L), "61-90" to (61L..90L), "90+" to (91L..100_000L))
        val acc = HashMap<String, Pair<Int, Long>>()
        db.query("SELECT IFNULL(dateIn,'') AS d, IFNULL(cost,0) AS c FROM units WHERE $IN_HAND").forEach { r ->
            val cost = (r["c"] as? Number)?.toLong() ?: 0L
            val days = daysSince((r["d"] as? String ?: "").trim(), now)
            val label = labels.firstOrNull { days in it.second }?.first ?: "90+"
            val prev = acc[label] ?: (0 to 0L)
            acc[label] = (prev.first + 1) to (prev.second + cost)
        }
        return labels.map { (l, _) -> AgeBucket(l, acc[l]?.first ?: 0, acc[l]?.second ?: 0L) }
    }

    /** An unreadable date counts as today rather than as ancient, so a bad row never inflates 90+. */
    private fun daysSince(date: String, now: Long): Long {
        if (date.isBlank()) return 0L
        for (pattern in listOf("dd/MM/yyyy", "dd-MMM-yyyy", "yyyy-MM-dd")) {
            try {
                val d = SimpleDateFormat(pattern, Locale.ENGLISH).parse(date) ?: continue
                return ((now - d.time) / 86_400_000L).coerceAtLeast(0L)
            } catch (e: Exception) { }
        }
        return 0L
    }
}
