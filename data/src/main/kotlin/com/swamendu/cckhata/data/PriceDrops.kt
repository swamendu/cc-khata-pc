package com.swamendu.cckhata.data

data class PriceDrop(
    val id: Long, val sku: String, val model: String, val oldDpPaise: Long, val newDpPaise: Long,
    val effectiveMs: Long, val heldUnits: Double, val claimPaise: Long, val note: String
)

/**
 * A brand cutting the dealer price, ported from the `price_drops` table.
 *
 * When the price falls, the shop is sitting on stock it bought dearer. The brand owes the
 * difference **on the units still held** - not on the units already sold, which were sold at the
 * old price and carried their own margin. So the claim is worked out once, at the moment the drop
 * is recorded, and the units held at that moment are what it is worked out on.
 */
object PriceDrops {

    fun record(
        db: Db,
        sku: String,
        model: String,
        oldDpRupees: Double,
        newDpRupees: Double,
        effectiveMs: Long,
        note: String = "",
        now: Long = System.currentTimeMillis()
    ): Long {
        require(sku.isNotBlank()) { "a price drop belongs to a model" }
        require(oldDpRupees >= 0 && newDpRupees >= 0) { "a price cannot be negative" }
        val held = heldUnits(db, sku)
        val difference = Math.round((oldDpRupees - newDpRupees) * 100)
        // a rise is not a claim; it is simply a new price
        val claim = if (difference > 0) difference * Math.round(held) else 0L
        db.update(
            """INSERT INTO price_drops(sku, model, oldDp, newDp, effectiveMs, heldUnits, claimAmt, note, createdMs)
               VALUES(?,?,?,?,?,?,?,?,?)""",
            sku.trim(), model.trim(), Math.round(oldDpRupees * 100), Math.round(newDpRupees * 100),
            effectiveMs, held, claim, note.trim(), now
        )
        return (db.query("SELECT last_insert_rowid() AS id").firstOrNull()?.get("id") as? Number)?.toLong() ?: 0L
    }

    /** What the shop still holds of one model. */
    fun heldUnits(db: Db, sku: String): Double =
        (db.query(
            """SELECT IFNULL(SUM(IFNULL(qty,1)),0) AS n FROM units
               WHERE sku = ? AND IFNULL(status,'') NOT IN ('SOLD','ADJUSTED','WARRANTY')""", sku.trim()
        ).firstOrNull()?.get("n") as? Number)?.toDouble() ?: 0.0

    fun list(db: Db, limit: Int = 100): List<PriceDrop> =
        db.query(
            """SELECT id, sku, model, oldDp, newDp, effectiveMs, heldUnits, claimAmt, note FROM price_drops
               ORDER BY effectiveMs DESC LIMIT ?""", limit
        ).map {
            PriceDrop(
                id = (it["id"] as? Number)?.toLong() ?: 0L,
                sku = it["sku"] as? String ?: "",
                model = it["model"] as? String ?: "",
                oldDpPaise = (it["oldDp"] as? Number)?.toLong() ?: 0L,
                newDpPaise = (it["newDp"] as? Number)?.toLong() ?: 0L,
                effectiveMs = (it["effectiveMs"] as? Number)?.toLong() ?: 0L,
                heldUnits = (it["heldUnits"] as? Number)?.toDouble() ?: 0.0,
                claimPaise = (it["claimAmt"] as? Number)?.toLong() ?: 0L,
                note = it["note"] as? String ?: ""
            )
        }

    fun totalClaimPaise(db: Db): Long =
        (db.query("SELECT IFNULL(SUM(claimAmt),0) AS n FROM price_drops").firstOrNull()?.get("n") as? Number)?.toLong() ?: 0L
}
