package com.swamendu.cckhata.data

data class TradeInRow(
    val id: Long,
    val imei: String,
    val model: String,
    val buybackPaise: Long,
    val sellerName: String,
    val sellerPhone: String,
    val condition: String,
    val ms: Long,
    val branch: String,
    /** The second-hand dealer the handset goes to, and what he quoted for it. */
    val vendor: String = "",
    val vendorRatePaise: Long = 0L,
    /** When the handset left for the vendor. Zero means it is still on the shelf. */
    val resaleMs: Long = 0L
) {
    val handedOver: Boolean get() = resaleMs > 0L
    /** What the shop keeps: the vendor's quote less what the customer was given. */
    val spreadPaise: Long get() = vendorRatePaise - buybackPaise
}

/**
 * A phone taken in trade enters stock marked second-hand and margin-eligible.
 *
 * It was never purchased with GST, so no input credit can be claimed on it and its resale is
 * taxed on the margin alone. If it entered as ordinary stock it would be treated as a taxed
 * purchase that never happened.
 */
object TradeIn {

    fun record(
        db: Db,
        model: String,
        imei: String,
        buybackRupees: Double,
        condition: String,
        sellerName: String,
        sellerPhone: String,
        branch: String,
        now: Long = System.currentTimeMillis(),
        vendor: String = "",
        vendorRateRupees: Double = 0.0
    ): Long {
        require(model.isNotBlank()) { "the model is needed" }
        require(imei.isNotBlank()) { "the IMEI is needed" }
        require(buybackRupees >= 0) { "a negative buyback makes no sense" }

        return db.tx {
            db.update(
                """INSERT INTO trade_ins(imei, model, buyback, sellerName, sellerPhone, condition,
                   ms, branch, vendor, vendorRate) VALUES(?,?,?,?,?,?,?,?,?,?)""",
                imei.trim(), model.trim(), Math.round(buybackRupees * 100),
                sellerName.trim(), sellerPhone.trim(), condition.trim(), now, branch,
                vendor.trim(), Math.round(vendorRateRupees * 100)
            )
            val id = (db.query("SELECT last_insert_rowid() AS id").firstOrNull()?.get("id") as? Number)?.toLong() ?: 0L
            db.update(
                """INSERT INTO units(sku, serial1, cost, dateIn, status, billMs, branch, mrp, cls)
                   VALUES(?,?,?,?,'IN_STOCK',0,?,0,'Second-hand')""",
                model.trim(), imei.trim(), Math.round(buybackRupees * 100), Billing.today(now), branch
            )
            id
        }
    }

    /**
     * The handset leaves for the vendor.
     *
     * Until now the phone sat on the shelf as second-hand stock, which it never really was - it was
     * passing through. Handing it over takes it off the shelf at the vendor's quote and stamps the
     * date, so the shelf and the book agree and the spread is no longer theoretical.
     */
    fun handOff(db: Db, tradeInId: Long, atMs: Long = System.currentTimeMillis()): Long {
        val row = db.query("SELECT imei, buyback, IFNULL(vendorRate,0) AS vr, IFNULL(vendor,'') AS v, " +
                           "IFNULL(resaleMs,0) AS rm FROM trade_ins WHERE id = ?", tradeInId)
            .firstOrNull() ?: throw IllegalArgumentException("no such trade-in")
        if ((row["rm"] as? Number)?.toLong() ?: 0L > 0L) {
            throw IllegalStateException("this handset was already handed over")
        }
        val quote = (row["vr"] as? Number)?.toLong() ?: 0L
        if (quote <= 0L) throw IllegalStateException("no vendor quote: nothing to hand over at")
        val imei = row["imei"] as? String ?: ""
        val spread = quote - ((row["buyback"] as? Number)?.toLong() ?: 0L)

        db.tx {
            db.update("UPDATE trade_ins SET resaleMs = ?, resalePrice = ? WHERE id = ?", atMs, quote, tradeInId)
            // out of the shop, at the vendor's price - the same status a sold unit carries, so the
            // shelf count stops including a phone that is no longer here
            db.update("UPDATE units SET status = 'SOLD', billMs = ? WHERE serial1 = ?", atMs, imei)
        }
        return spread
    }

    fun list(db: Db, limit: Int = 100): List<TradeInRow> =
        db.query("SELECT id, imei, model, buyback, sellerName, sellerPhone, condition, ms, branch, " +
                 "IFNULL(vendor,'') AS vendor, IFNULL(vendorRate,0) AS vr, IFNULL(resaleMs,0) AS rm FROM trade_ins ORDER BY ms DESC LIMIT ?", limit)
            .map {
                TradeInRow(
                    id = (it["id"] as? Number)?.toLong() ?: 0L,
                    imei = it["imei"] as? String ?: "",
                    model = it["model"] as? String ?: "",
                    buybackPaise = (it["buyback"] as? Number)?.toLong() ?: 0L,
                    sellerName = it["sellerName"] as? String ?: "",
                    sellerPhone = it["sellerPhone"] as? String ?: "",
                    condition = it["condition"] as? String ?: "",
                    ms = (it["ms"] as? Number)?.toLong() ?: 0L,
                    branch = it["branch"] as? String ?: "",
                    vendor = it["vendor"] as? String ?: "",
                    vendorRatePaise = (it["vr"] as? Number)?.toLong() ?: 0L,
                    resaleMs = (it["rm"] as? Number)?.toLong() ?: 0L
                )
            }
}
