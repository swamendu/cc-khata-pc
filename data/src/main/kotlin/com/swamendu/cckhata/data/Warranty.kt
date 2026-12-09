package com.swamendu.cckhata.data

data class WarrantyClaim(
    val id: Long,
    val outSerial: String,
    val outModel: String,
    val inSerial: String,
    val inModel: String,
    val brand: String,
    val customerName: String,
    val customerPhone: String,
    val claimNo: String,
    val ms: Long,
    val replenished: Boolean,
    val note: String
)

/**
 * A warranty replacement, ported from `saveWarrantyClaim`.
 *
 * A defective handset goes back to the brand and a replacement comes in. **No bill is raised**:
 * there is no revenue and no tax, only stock moving. The outgoing serial is marked out of stock
 * rather than erased, so its history survives; the replacement serial joins the shelf.
 */
object Warranty {

    fun claim(
        db: Db,
        outSerial: String,
        outModel: String = "",
        inSerial: String = "",
        inModel: String = "",
        brand: String = "",
        customerName: String = "",
        customerPhone: String = "",
        claimNo: String = "",
        note: String = "",
        branch: String = "S01",
        now: Long = System.currentTimeMillis()
    ): Long {
        require(outSerial.isNotBlank()) { "a warranty claim needs the defective unit's serial" }
        val out = outSerial.trim()
        val inn = inSerial.trim()

        if (inn.isNotBlank()) {
            require(inn != out) { "the replacement cannot be the same serial as the defective unit" }
            val already = db.query("SELECT id FROM units WHERE serial1 = ?", inn)
            require(already.isEmpty()) { "serial $inn is already in stock" }
        }

        return db.tx {
            // the defective unit leaves the shelf, but keeps its record
            db.update("UPDATE units SET status = 'WARRANTY' WHERE serial1 = ? AND IFNULL(status,'')='IN_STOCK'", out)

            // the replacement joins it, at the same cost as the unit it replaces
            if (inn.isNotBlank()) {
                val cost = (db.query("SELECT IFNULL(MAX(cost),0) AS c FROM units WHERE serial1 = ?", out)
                    .firstOrNull()?.get("c") as? Number)?.toLong() ?: 0L
                val model = outModel.ifBlank {
                    (db.query("SELECT sku FROM units WHERE serial1 = ?", out).firstOrNull()?.get("sku") as? String ?: "")
                }
                db.update(
                    "INSERT INTO units(sku, serial1, cost, dateIn, status, billMs, branch, mrp, qty) VALUES(?,?,?,?,'IN_STOCK',0,?,0,1)",
                    model.trim(), inn, cost, Billing.today(now), branch
                )
            }

            db.update(
                """INSERT INTO warranty_claims(outSerial, outModel, inSerial, inModel, brand, customerName,
                   customerPhone, claimNo, ms, replenished, note) VALUES(?,?,?,?,?,?,?,?,?,?,?)""",
                out, outModel.trim(), inn, inModel.trim(), brand.trim(), customerName.trim(),
                customerPhone.trim(), claimNo.trim(), now, if (inn.isNotBlank()) 1 else 0, note.trim()
            )
            (db.query("SELECT last_insert_rowid() AS id").firstOrNull()?.get("id") as? Number)?.toLong() ?: 0L
        }
    }

    fun list(db: Db, limit: Int = 100): List<WarrantyClaim> =
        db.query(
            """SELECT id, outSerial, outModel, inSerial, inModel, brand, customerName, customerPhone,
                      claimNo, ms, IFNULL(replenished,0) AS r, note FROM warranty_claims
               ORDER BY ms DESC LIMIT ?""", limit
        ).map {
            WarrantyClaim(
                id = (it["id"] as? Number)?.toLong() ?: 0L,
                outSerial = it["outSerial"] as? String ?: "",
                outModel = it["outModel"] as? String ?: "",
                inSerial = it["inSerial"] as? String ?: "",
                inModel = it["inModel"] as? String ?: "",
                brand = it["brand"] as? String ?: "",
                customerName = it["customerName"] as? String ?: "",
                customerPhone = it["customerPhone"] as? String ?: "",
                claimNo = it["claimNo"] as? String ?: "",
                ms = (it["ms"] as? Number)?.toLong() ?: 0L,
                replenished = ((it["r"] as? Number)?.toInt() ?: 0) != 0,
                note = it["note"] as? String ?: ""
            )
        }

    /** Units that have gone back to a brand - still on record, not on the shelf. */
    fun returnedCount(db: Db): Int =
        (db.query("SELECT COUNT(*) AS n FROM units WHERE IFNULL(status,'')='WARRANTY'")
            .firstOrNull()?.get("n") as? Number)?.toInt() ?: 0
}
