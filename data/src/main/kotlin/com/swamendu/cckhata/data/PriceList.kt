package com.swamendu.cckhata.data

import com.swamendu.cckhata.domain.Paise
import com.swamendu.cckhata.domain.PriceRow
import com.swamendu.cckhata.domain.parsePriceRow

data class SkuPrice(
    val sku: String,
    val brand: String,
    val model: String,
    val variant: String,
    val hsn: String,
    val gstRate: Double,
    val mrpPaise: Long,
    val dpPaise: Long,
    val mopPaise: Long,
    val cashPaise: Long,
    val cardPaise: Long,
    val financePaise: Long
) {
    val label: String get() = (model + (if (variant.isBlank()) "" else " " + variant)).trim()
}

/**
 * The landing prices. When a mode has no price of its own the MOP applies - a missing finance
 * price must never read as zero, or the bill gives the phone away.
 */
object PriceList {

    fun skuOf(model: String, variant: String = ""): String =
        (model.trim() + (if (variant.isBlank()) "" else " " + variant.trim())).uppercase()

    fun upsert(
        db: Db,
        model: String,
        brand: String = "",
        variant: String = "",
        hsn: String = "",
        gstRate: Double = 18.0,
        mrpRupees: Double = 0.0,
        dpRupees: Double = 0.0,
        mopRupees: Double = 0.0,
        cashRupees: Double = 0.0,
        cardRupees: Double = 0.0,
        financeRupees: Double = 0.0
    ): String {
        require(model.isNotBlank()) { "a price needs a model" }
        val sku = skuOf(model, variant)
        // the dated record first, so the price list keeps its history
        PriceHistory.record(db, sku, brand, dpRupees, mopRupees, cashRupees, cardRupees, financeRupees,
            source = "manual")
        db.update(
            """INSERT OR REPLACE INTO skus(sku, brand, category, model, variant, hsn, gstRate, mrp,
               dp, mop, cashPrice, cardPrice, financePrice)
               VALUES(?,?, '', ?,?,?,?,?,?,?,?,?,?)""",
            sku, brand.trim().uppercase(), model.trim(), variant.trim(), hsn.trim(), gstRate,
            Math.round(mrpRupees * 100), Math.round(dpRupees * 100), Math.round(mopRupees * 100),
            Math.round(cashRupees * 100), Math.round(cardRupees * 100), Math.round(financeRupees * 100)
        )
        return sku
    }

    private fun row(it: Map<String, Any?>) = SkuPrice(
        sku = it["sku"] as? String ?: "",
        brand = it["brand"] as? String ?: "",
        model = it["model"] as? String ?: "",
        variant = it["variant"] as? String ?: "",
        hsn = it["hsn"] as? String ?: "",
        gstRate = (it["gstRate"] as? Number)?.toDouble() ?: 18.0,
        mrpPaise = (it["mrp"] as? Number)?.toLong() ?: 0L,
        dpPaise = (it["dp"] as? Number)?.toLong() ?: 0L,
        mopPaise = (it["mop"] as? Number)?.toLong() ?: 0L,
        cashPaise = (it["cashPrice"] as? Number)?.toLong() ?: 0L,
        cardPaise = (it["cardPrice"] as? Number)?.toLong() ?: 0L,
        financePaise = (it["financePrice"] as? Number)?.toLong() ?: 0L
    )

    fun list(db: Db): List<SkuPrice> =
        db.query("SELECT sku, brand, model, variant, hsn, gstRate, mrp, dp, mop, cashPrice, cardPrice, financePrice FROM skus ORDER BY brand, model")
            .map { row(it) }

    fun byModel(db: Db, model: String, variant: String = ""): SkuPrice? {
        if (model.isBlank()) return null
        val sku = skuOf(model, variant)
        val r = db.query("SELECT sku, brand, model, variant, hsn, gstRate, mrp, dp, mop, cashPrice, cardPrice, financePrice FROM skus WHERE sku = ?", sku)
            .firstOrNull() ?: return null
        return row(r)
    }

    /**
     * The price to charge when the cashier has not typed one: the landing price for that mode.
     *
     * The dated history is asked first, so a bill raised for a past date carries the price that
     * was in force then, not today's.
     */
    fun sellingPrice(db: Db, model: String, mode: String = "cash", atMs: Long = System.currentTimeMillis()): Paise? {
        PriceHistory.priceOn(db, skuOf(model), atMs)?.let { h ->
            val v = when (mode.lowercase()) {
                "card" -> h.cardPaise
                "finance" -> h.financePaise
                "mop" -> h.mopPaise
                else -> if (h.cashPaise > 0) h.cashPaise else h.mopPaise
            }
            if (v > 0) return Paise(v)
        }
        val s = byModel(db, model) ?: return null
        val r: PriceRow = parsePriceRow(
            s.dpPaise / 100.0, s.mopPaise / 100.0, s.cashPaise / 100.0, s.cardPaise / 100.0, s.financePaise / 100.0
        )
        val v = when (mode.lowercase()) {
            "card" -> r.card
            "finance" -> r.finance
            else -> r.cash
        }
        return if (v <= 0) null else Paise.of(v)
    }
}
