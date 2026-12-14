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
    val branch: String,
    /** "Second-hand" for a bought-back handset: it carries GST on the margin, not on the price. */
    val cls: String = ""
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
        val sql = "SELECT id, sku, serial1, cost, mrp, status, billMs, branch, IFNULL(cls,'') AS cls FROM units" +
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
                branch = it["branch"] as? String ?: "",
                cls = it["cls"] as? String ?: ""
            )
        }
    }

    /** What the stock rule checks against: only units still on the shelf. */
    fun entries(db: Db, branch: String? = null): List<StockEntry> {
        // a counted row carries its quantity: ten screen guards are ten, not one
        val sql = "SELECT IFNULL(sku,'') AS m, IFNULL(serial1,'') AS s, IFNULL(qty,1) AS q FROM units " +
            "WHERE IFNULL(status,'') NOT IN ('SOLD','ADJUSTED','WARRANTY','RETURNED')" +
            (if (branch.isNullOrBlank()) "" else " AND IFNULL(branch,'') = ?")
        val rows = if (branch.isNullOrBlank()) db.query(sql) else db.query(sql, branch)
        return rows.map {
            StockEntry(
                model = it["m"] as? String ?: "",
                imei = it["s"] as? String ?: "",
                qty = ((it["q"] as? Number)?.toDouble() ?: 1.0).coerceAtLeast(1.0),
                variant = ""
            )
        }
    }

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
