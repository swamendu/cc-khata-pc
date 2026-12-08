package com.swamendu.cckhata.data

data class SerialHit(
    val serial: String,
    val model: String,
    val status: String,
    val branch: String,
    val costPaise: Long,
    val mrpPaise: Long,
    val billMs: Long,
    val inv: String,
    val buyer: String,
    val phone: String,
    val billDate: String
) {
    val sold: Boolean get() = status == "SOLD"
}

/**
 * Who bought this handset.
 *
 * A serial is the one thing a customer brings back, so the answer must be exact: the unit, the
 * bill it left on, and the buyer on that bill. Nothing here guesses - an unknown serial is null.
 */
object Serials {

    private const val SELECT = """
        SELECT u.serial1 AS serial, u.sku AS model, u.status AS status, u.branch AS branch,
               u.cost AS cost, u.mrp AS mrp, u.billMs AS billMs,
               IFNULL(b.inv,'') AS inv, IFNULL(b.buyer,'') AS buyer,
               IFNULL(b.bphone,'') AS phone, IFNULL(b.date,'') AS billDate
        FROM units u LEFT JOIN bills b ON b.ms = u.billMs
    """

    private fun row(m: Map<String, Any?>) = SerialHit(
        serial = m["serial"] as? String ?: "",
        model = m["model"] as? String ?: "",
        status = m["status"] as? String ?: "",
        branch = m["branch"] as? String ?: "",
        costPaise = (m["cost"] as? Number)?.toLong() ?: 0L,
        mrpPaise = (m["mrp"] as? Number)?.toLong() ?: 0L,
        billMs = (m["billMs"] as? Number)?.toLong() ?: 0L,
        inv = m["inv"] as? String ?: "",
        buyer = m["buyer"] as? String ?: "",
        phone = m["phone"] as? String ?: "",
        billDate = m["billDate"] as? String ?: ""
    )

    fun find(db: Db, serial: String): SerialHit? {
        val s = serial.trim()
        if (s.isBlank()) return null
        return db.query(SELECT + " WHERE u.serial1 = ?", s).firstOrNull()?.let { row(it) }
    }

    /** The same search when the customer reads out only the last few digits. */
    fun findLoose(db: Db, serial: String): List<SerialHit> {
        val s = serial.trim()
        if (s.length < 4) return emptyList()
        return db.query(SELECT + " WHERE u.serial1 LIKE ? ORDER BY u.id DESC LIMIT 20", "%" + s)
            .map { row(it) }
    }

    fun recent(db: Db, limit: Int = 50): List<SerialHit> =
        db.query(SELECT + " ORDER BY u.id DESC LIMIT ?", limit).map { row(it) }

    /**
     * The month the warranty runs out, from the model's warranty months and the day it was sold.
     * Nothing sold means nothing to count from.
     */
    fun warrantyEndsOn(db: Db, hit: SerialHit): String? {
        if (!hit.sold || hit.billMs <= 0) return null
        // the unit carries only the model name, so match on the name alone
        val months = Master.models(db).firstOrNull { it.name.equals(hit.model.trim(), true) }?.warrantyMonths ?: 12
        if (months <= 0) return null
        val c = java.util.Calendar.getInstance().apply {
            timeInMillis = hit.billMs
            add(java.util.Calendar.MONTH, months)
        }
        return java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale.ENGLISH).format(c.time)
    }
}
