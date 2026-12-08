package com.swamendu.cckhata.data

import com.swamendu.cckhata.domain.StockEntry

data class UnitRow(
    val id: Long,
    val model: String,
    val serial: String,
    val costPaise: Long,
    val mrpPaise: Long,
    val status: String,
    val billMs: Long,
    val branch: String
)

/**
 * Units, not quantities. A phone is one row with one IMEI, so the same handset cannot be sold
 * twice and a serial that was never received cannot be billed.
 */
object Stock {

    /** Receive one unit into the shop. The serial is the identity, so it is unique chain-wide. */
    fun receive(
        db: Db,
        model: String,
        serial: String,
        costRupees: Double,
        mrpRupees: Double,
        branch: String,
        dateIn: String = Billing.today()
    ): Long {
        require(model.isNotBlank()) { "the model is needed" }
        require(serial.isNotBlank()) { "the serial is needed" }
        db.update(
            "INSERT INTO units(sku, serial1, cost, dateIn, status, billMs, branch) VALUES(?,?,?,?,'IN_STOCK',0,?)",
            model.trim(), serial.trim(), Math.round(costRupees * 100), dateIn, branch
        )
        return (db.query("SELECT last_insert_rowid() AS id").firstOrNull()?.get("id") as? Number)?.toLong() ?: 0L
    }

    fun units(db: Db, branch: String? = null): List<UnitRow> {
        val sql = "SELECT id, sku, serial1, cost, mrp, status, billMs, branch FROM units" +
            (if (branch != null) " WHERE branch = ?" else "") + " ORDER BY status, sku"
        val rows = if (branch != null) db.query(sql, branch) else db.query(sql)
        return rows.map {
            UnitRow(
                id = (it["id"] as? Number)?.toLong() ?: 0L,
                model = it["sku"] as? String ?: "",
                serial = it["serial1"] as? String ?: "",
                costPaise = (it["cost"] as? Number)?.toLong() ?: 0L,
                mrpPaise = (it["mrp"] as? Number)?.toLong() ?: 0L,
                status = it["status"] as? String ?: "",
                billMs = (it["billMs"] as? Number)?.toLong() ?: 0L,
                branch = it["branch"] as? String ?: ""
            )
        }
    }

    /** What the stock rule checks against: only units still on the shelf. */
    fun entries(db: Db, branch: String? = null): List<StockEntry> =
        units(db, branch).filter { it.status != "SOLD" }
            .map { StockEntry(it.model, it.serial, 1.0, "") }

    /** Mark the serials of a saved bill as sold, in the same transaction as the bill. */
    fun markSold(db: Db, serials: List<String>, billMs: Long): Int {
        var n = 0
        for (s in serials) {
            if (s.isBlank()) continue
            n += db.update(
                "UPDATE units SET status = 'SOLD', billMs = ? WHERE serial1 = ? AND status <> 'SOLD'",
                billMs, s.trim()
            )
        }
        return n
    }
}
