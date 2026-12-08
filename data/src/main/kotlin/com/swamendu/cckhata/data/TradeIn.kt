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
    val branch: String
)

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
        now: Long = System.currentTimeMillis()
    ): Long {
        require(model.isNotBlank()) { "the model is needed" }
        require(imei.isNotBlank()) { "the IMEI is needed" }
        require(buybackRupees >= 0) { "a negative buyback makes no sense" }

        return db.tx {
            db.update(
                """INSERT INTO trade_ins(imei, model, buyback, sellerName, sellerPhone, condition,
                   ms, branch) VALUES(?,?,?,?,?,?,?,?)""",
                imei.trim(), model.trim(), Math.round(buybackRupees * 100),
                sellerName.trim(), sellerPhone.trim(), condition.trim(), now, branch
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

    fun list(db: Db, limit: Int = 100): List<TradeInRow> =
        db.query("SELECT id, imei, model, buyback, sellerName, sellerPhone, condition, ms, branch FROM trade_ins ORDER BY ms DESC LIMIT ?", limit)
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
                    branch = it["branch"] as? String ?: ""
                )
            }
}
