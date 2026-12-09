package com.swamendu.cckhata.data

data class PriceOn(
    val dpPaise: Long, val mopPaise: Long, val cashPaise: Long,
    val cardPaise: Long, val financePaise: Long, val fromMs: Long
)

data class PricePeriod(
    val dpPaise: Long, val mopPaise: Long, val cashPaise: Long, val cardPaise: Long,
    val financePaise: Long, val validFrom: Long, val validTo: Long, val source: String
) {
    val open: Boolean get() = validTo == 0L
}

/**
 * The price in force on a given day, ported from `priceOn` and `recordPrice` in the Android app.
 *
 * A new price never overwrites an old one: the row in force is closed the day before the change
 * and a new row is opened. So a question asked six months later - what did this cost in
 * October - still has an answer, which is the whole point of keeping a price list at all.
 */
object PriceHistory {

    fun record(
        db: Db,
        sku: String,
        brand: String = "",
        dpRupees: Double = 0.0,
        mopRupees: Double = 0.0,
        cashRupees: Double = 0.0,
        cardRupees: Double = 0.0,
        financeRupees: Double = 0.0,
        effectiveMs: Long = System.currentTimeMillis(),
        source: String = ""
    ) {
        require(sku.isNotBlank()) { "a price needs a sku" }
        db.tx {
            // close whatever is in force, the day before the new price starts
            db.update("UPDATE sku_price_history SET validTo = ? WHERE sku = ? AND validTo = 0",
                effectiveMs - 1, sku.trim())
            db.update(
                """INSERT INTO sku_price_history(sku, brand, dp, mop, cashPrice, cardPrice, financePrice,
                   validFrom, validTo, source) VALUES(?,?,?,?,?,?,?,?,0,?)""",
                sku.trim(), brand.trim(), Math.round(dpRupees * 100), Math.round(mopRupees * 100),
                Math.round(cashRupees * 100), Math.round(cardRupees * 100),
                Math.round(financeRupees * 100), effectiveMs, source.trim()
            )
        }
    }

    /** The price in force at that moment, or null when the catalogue has no dated price for it. */
    fun priceOn(db: Db, sku: String, ms: Long = System.currentTimeMillis()): PriceOn? =
        db.query(
            """SELECT dp, mop, cashPrice, cardPrice, financePrice, validFrom FROM sku_price_history
               WHERE sku = ? AND validFrom <= ? AND (validTo = 0 OR validTo >= ?)
               ORDER BY validFrom DESC LIMIT 1""",
            sku.trim(), ms, ms
        ).firstOrNull()?.let {
            PriceOn(
                dpPaise = (it["dp"] as? Number)?.toLong() ?: 0L,
                mopPaise = (it["mop"] as? Number)?.toLong() ?: 0L,
                cashPaise = (it["cashPrice"] as? Number)?.toLong() ?: 0L,
                cardPaise = (it["cardPrice"] as? Number)?.toLong() ?: 0L,
                financePaise = (it["financePrice"] as? Number)?.toLong() ?: 0L,
                fromMs = (it["validFrom"] as? Number)?.toLong() ?: 0L
            )
        }

    /** Every period this sku has had a price, newest first. */
    fun history(db: Db, sku: String): List<PricePeriod> =
        db.query(
            """SELECT dp, mop, cashPrice, cardPrice, financePrice, validFrom, validTo, source
               FROM sku_price_history WHERE sku = ? ORDER BY validFrom DESC""", sku.trim()
        ).map {
            PricePeriod(
                dpPaise = (it["dp"] as? Number)?.toLong() ?: 0L,
                mopPaise = (it["mop"] as? Number)?.toLong() ?: 0L,
                cashPaise = (it["cashPrice"] as? Number)?.toLong() ?: 0L,
                cardPaise = (it["cardPrice"] as? Number)?.toLong() ?: 0L,
                financePaise = (it["financePrice"] as? Number)?.toLong() ?: 0L,
                validFrom = (it["validFrom"] as? Number)?.toLong() ?: 0L,
                validTo = (it["validTo"] as? Number)?.toLong() ?: 0L,
                source = it["source"] as? String ?: ""
            )
        }
}
