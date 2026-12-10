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

    private const val IN_HAND = "IFNULL(status,'') NOT IN ('SOLD', 'ADJUSTED', 'WARRANTY', 'RETURNED')"

    private fun gstOf(db: Db): Map<String, Double> =
        Master.models(db).associate { it.name.trim().uppercase() to it.gstRate }

    fun summary(db: Db): StockSummary {
        val gst = gstOf(db)
        val rows = db.query(
            "SELECT IFNULL(sku,'') AS s, IFNULL(cost,0) AS c, IFNULL(mrp,0) AS m, IFNULL(serial1,'') AS ser, IFNULL(status,'') AS st, IFNULL(qty,1) AS q FROM units WHERE $IN_HAND"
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
            val q = ((r["q"] as? Number)?.toInt() ?: 1).coerceAtLeast(1)
            val rate = gst[model] ?: 18.0
            units += q
            cost += c * q
            taxable += Math.round(c * q / (1.0 + rate / 100.0))
            mrp += m * q
            perModel[model] = (perModel[model] ?: 0) + q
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
        db.query("SELECT IFNULL(sku,'') AS s, IFNULL(cost,0) AS c, IFNULL(qty,1) AS q FROM units WHERE $IN_HAND").forEach { r ->
            val model = (r["s"] as? String ?: "").trim().uppercase()
            val brand = catalogue[model]?.ifBlank { null } ?: "UNBRANDED"
            val q = ((r["q"] as? Number)?.toInt() ?: 1).coerceAtLeast(1)
            val c = ((r["c"] as? Number)?.toLong() ?: 0L) * q
            val prev = acc[brand] ?: (0 to 0L)
            acc[brand] = (prev.first + q) to (prev.second + c)
        }
        return acc.map { (b, v) -> BrandStock(b, v.first, v.second) }.sortedByDescending { it.costPaise }
    }

    fun models(db: Db): List<StockModelRow> {
        val catalogue = Master.models(db).associate { it.name.trim().uppercase() to it.brand }
        val acc = HashMap<String, Triple<Int, Long, Long>>()
        db.query("SELECT IFNULL(sku,'') AS s, IFNULL(cost,0) AS c, IFNULL(mrp,0) AS m, IFNULL(qty,1) AS q FROM units WHERE $IN_HAND").forEach { r ->
            val model = (r["s"] as? String ?: "").trim().uppercase()
            val q = ((r["q"] as? Number)?.toInt() ?: 1).coerceAtLeast(1)
            val c = ((r["c"] as? Number)?.toLong() ?: 0L) * q
            val m = ((r["m"] as? Number)?.toLong() ?: 0L) * q
            val prev = acc[model] ?: Triple(0, 0L, 0L)
            acc[model] = Triple(prev.first + q, prev.second + c, prev.third + m)
        }
        return acc.map { (m, v) ->
            StockModelRow(m, catalogue[m] ?: "UNBRANDED", v.first, v.second, v.third)
        }.sortedByDescending { it.costPaise }
    }

    /** Days since the unit was received, not the distributor's credit period. */
    fun ageing(db: Db, now: Long = System.currentTimeMillis()): List<AgeBucket> {
        val labels = listOf("0-30" to (0L..30L), "31-60" to (31L..60L), "61-90" to (61L..90L), "90+" to (91L..100_000L))
        val acc = HashMap<String, Pair<Int, Long>>()
        db.query("SELECT IFNULL(dateIn,'') AS d, IFNULL(cost,0) AS c, IFNULL(qty,1) AS q FROM units WHERE $IN_HAND").forEach { r ->
            val q = ((r["q"] as? Number)?.toInt() ?: 1).coerceAtLeast(1)
            val cost = ((r["c"] as? Number)?.toLong() ?: 0L) * q
            val days = daysSince((r["d"] as? String ?: "").trim(), now)
            val label = labels.firstOrNull { days in it.second }?.first ?: "90+"
            val prev = acc[label] ?: (0 to 0L)
            acc[label] = (prev.first + q) to (prev.second + cost)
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

data class StockAdjustment(
    val ms: Long, val model: String, val brand: String, val delta: Int,
    val reason: String, val by: String
)

/**
 * Correcting a count, ported from `adjustStock` in the Android app.
 *
 * A shop miscounts: a phone is damaged, a serial was entered twice, a unit went back to the
 * distributor. The count must be correctable, but never silently - every change carries a reason
 * and the name of the person who made it, and is written to its own table.
 */
object StockAdjust {

    /** The reasons the Android dialog offers. Free text is allowed, but these are the ones a shop uses. */
    val REASONS = listOf("Damage", "Count error", "Returned to distributor", "Sample / demo", "Other")

    fun apply(
        db: Db,
        model: String,
        delta: Int,
        reason: String,
        who: String = "",
        branch: String = "S01",
        now: Long = System.currentTimeMillis()
    ): Int {
        require(model.isNotBlank()) { "say which model is being adjusted" }
        require(delta != 0) { "an adjustment must move the count" }
        require(reason.isNotBlank()) { "pick a reason - a silent correction is how a stock file rots" }

        val sku = model.trim().uppercase()
        val inHand = db.query(
            "SELECT id, IFNULL(serial1,'') AS ser, IFNULL(qty,1) AS q FROM units WHERE IFNULL(status,'')='IN_STOCK' AND UPPER(sku)=? ORDER BY (serial1 IS NULL OR serial1='') DESC, id DESC",
            sku
        )
        val available = inHand.sumOf { ((it["q"] as? Number)?.toInt() ?: 1).coerceAtLeast(1) }
        if (delta < 0) {
            require(inHand.isNotEmpty()) { "there is no $sku in stock to take away" }
            require(available >= -delta) { "only $available of $sku in stock" }
        }

        val brand = Master.models(db).firstOrNull { it.name.equals(model.trim(), true) }?.brand ?: ""

        db.tx {
            var taken = 0
            var rowIdx = 0
            while (taken < -delta && delta < 0 && rowIdx < inHand.size) {
                val row = inHand[rowIdx]
                val id = (row["id"] as? Number)?.toLong() ?: 0L
                val serial = (row["ser"] as? String ?: "").trim()
                val have = ((row["q"] as? Number)?.toInt() ?: 1).coerceAtLeast(1)
                val need = -delta - taken
                if (serial.isBlank()) {
                    // a counted row loses as many as it can, and goes when it reaches zero
                    if (have <= need) { db.update("DELETE FROM units WHERE id = ?", id); taken += have }
                    else { db.update("UPDATE units SET qty = qty - ? WHERE id = ?", need, id); taken += need }
                } else {
                    // a handset keeps its serial history; it is marked out, never erased
                    db.update("UPDATE units SET status = 'ADJUSTED' WHERE id = ?", id)
                    taken += 1
                }
                rowIdx++
            }
            repeat(if (delta > 0) delta else 0) { _ ->
                    val lastCost = (db.query("SELECT IFNULL(MAX(cost),0) AS c FROM units WHERE UPPER(sku)=?", sku)
                        .firstOrNull()?.get("c") as? Number)?.toLong() ?: 0L
                    db.update(
                        "INSERT INTO units(sku, serial1, cost, dateIn, status, billMs, branch, mrp) VALUES(?,'',?,?,'IN_STOCK',0,?,0)",
                        sku, lastCost, Billing.today(now), branch
                    )
            }
            db.update(
                "INSERT INTO stock_adjust(ms, model, brand, delta, reason, by, branch) VALUES(?,?,?,?,?,?,?)",
                now, sku, brand, delta, reason.trim(), who.trim(), branch
            )
        }
        return Math.abs(delta)
    }

    fun history(db: Db, limit: Int = 100): List<StockAdjustment> =
        db.query("SELECT ms, model, brand, delta, reason, by FROM stock_adjust ORDER BY ms DESC, id DESC LIMIT ?", limit)
            .map {
                StockAdjustment(
                    ms = (it["ms"] as? Number)?.toLong() ?: 0L,
                    model = it["model"] as? String ?: "",
                    brand = it["brand"] as? String ?: "",
                    delta = (it["delta"] as? Number)?.toInt() ?: 0,
                    reason = it["reason"] as? String ?: "",
                    by = it["by"] as? String ?: ""
                )
            }
}
