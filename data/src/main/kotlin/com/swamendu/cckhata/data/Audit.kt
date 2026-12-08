package com.swamendu.cckhata.data

data class AuditLineRow(
    val id: Long,
    val model: String,
    val bookQty: Double,
    val countedQty: Double
) {
    val variance: Double get() = countedQty - bookQty
}

data class AuditRow(val id: Long, val date: String, val branch: String, val countedBy: String, val note: String)

/**
 * A stock audit is a count, not a correction. The variance is recorded and reported; nothing is
 * quietly adjusted, because a shop needs to know what walked out of the door.
 */
object Audit {

    fun start(db: Db, branch: String, countedBy: String, note: String = "", now: Long = System.currentTimeMillis()): Long {
        require(branch.isNotBlank()) { "the outlet is needed" }
        db.update(
            "INSERT INTO audits(ms, date, branch, countedBy, note) VALUES(?,?,?,?,?)",
            now, Billing.today(now), branch, countedBy.trim(), note.trim()
        )
        return (db.query("SELECT last_insert_rowid() AS id").firstOrNull()?.get("id") as? Number)?.toLong() ?: 0L
    }

    /** Book quantity is what the shelf should hold: units still marked in stock. */
    fun addLine(db: Db, auditId: Long, model: String, countedQty: Double, branch: String): Long {
        val book = (db.query(
            "SELECT COUNT(*) AS n FROM units WHERE sku = ? AND branch = ? AND status <> 'SOLD'",
            model, branch
        ).firstOrNull()?.get("n") as? Number)?.toInt() ?: 0
        db.update(
            "INSERT INTO audit_lines(auditId, model, bookQty, countedQty, cost) VALUES(?,?,?,?,0)",
            auditId, model.trim(), book.toDouble(), countedQty
        )
        return (db.query("SELECT last_insert_rowid() AS id").firstOrNull()?.get("id") as? Number)?.toLong() ?: 0L
    }

    fun lines(db: Db, auditId: Long): List<AuditLineRow> =
        db.query("SELECT id, model, bookQty, countedQty FROM audit_lines WHERE auditId = ? ORDER BY model", auditId)
            .map {
                AuditLineRow(
                    id = (it["id"] as? Number)?.toLong() ?: 0L,
                    model = it["model"] as? String ?: "",
                    bookQty = (it["bookQty"] as? Number)?.toDouble() ?: 0.0,
                    countedQty = (it["countedQty"] as? Number)?.toDouble() ?: 0.0
                )
            }

    fun list(db: Db): List<AuditRow> =
        db.query("SELECT id, date, branch, countedBy, note FROM audits ORDER BY ms DESC LIMIT 50")
            .map {
                AuditRow(
                    (it["id"] as? Number)?.toLong() ?: 0L,
                    it["date"] as? String ?: "",
                    it["branch"] as? String ?: "",
                    it["countedBy"] as? String ?: "",
                    it["note"] as? String ?: ""
                )
            }
}
