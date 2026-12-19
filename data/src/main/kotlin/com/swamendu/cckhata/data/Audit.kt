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

/**
 * The brand rule, and the second signature.
 *
 * A shop asked for this in as many words: **a Samsung rep audits Samsung, and no other brand.** He
 * may quote a Vivo handset - quoting promises nothing - but he has no standing to certify that a
 * Vivo handset is on the shelf, and an audit that accepted it would be a false statement with his
 * name under it.
 *
 * So the brand is checked on every scan against the brand the rep is *assigned*, never against what
 * the handset happens to say. And the audit is closed by a second person, because a signature that
 * only one person gives is not a second signature.
 */
object BrandAudit {

    const val OPEN = "open"
    const val VERIFIED = "verified"
    const val DISPUTED = "disputed"
    /** Closed without a signature - the rep went home, or the count was abandoned. */
    const val ABANDONED = "abandoned"

    data class Found(val serial: String, val model: String, val brand: String, val result: String)
    data class Outcome(val ok: Boolean, val text: String)

    /** What a rep is assigned to. Blank means he is not a brand rep and may not audit at all. */
    fun brandOf(db: Db, name: String): String {
        // the People screen keeps people in `users`; older rows and demo data live in `people`
        val fromUsers = Users.brandOf(db, name)
        if (fromUsers.isNotBlank()) return fromUsers
        return db.query("SELECT IFNULL(brand,'') AS b FROM people WHERE name = ?", name.trim())
            .firstOrNull()?.get("b") as? String ?: ""
    }

    fun stateOf(db: Db, auditId: Long): String =
        db.query("SELECT IFNULL(state,'') AS s FROM audits WHERE id = ?", auditId)
            .firstOrNull()?.get("s") as? String ?: ""

    fun brandOfAudit(db: Db, auditId: Long): String =
        db.query("SELECT IFNULL(brand,'') AS b FROM audits WHERE id = ?", auditId)
            .firstOrNull()?.get("b") as? String ?: ""

    fun startedBy(db: Db, auditId: Long): String =
        db.query("SELECT IFNULL(countedBy,'') AS c FROM audits WHERE id = ?", auditId)
            .firstOrNull()?.get("c") as? String ?: ""

    /**
     * Scans one handset into the audit.
     *
     * Every refusal is a sentence the rep can act on: a serial that is not on the shelf, a handset
     * of another brand, the same serial twice. A refusal is written down too - a manager wants to
     * see that a rep tried to certify another brand, not only that he did not.
     */
    fun scan(db: Db, auditId: Long, serial: String, now: Long = System.currentTimeMillis()): Outcome {
        if (auditId <= 0L) return Outcome(false, "Start an audit first.")
        val state = stateOf(db, auditId)
        if (state.isBlank()) return Outcome(false, "That audit does not exist.")
        if (state != OPEN) return Outcome(false, "This audit is closed - it has already been " + state + ".")
        val mine = brandOfAudit(db, auditId)
        if (mine.isBlank()) return Outcome(false, "This audit has no brand against it.")

        val s = serial.trim()
        if (s.isBlank()) return Outcome(false, "Type or scan a serial first.")

        if (db.query("SELECT 1 FROM audit_lines WHERE auditId = ? AND serial = ?", auditId, s).isNotEmpty()) {
            return Outcome(false, "That serial is already in this audit.")
        }

        // a unit carries no brand of its own: the brand belongs to the model it is a unit of
        val row = db.query(
            "SELECT IFNULL(u.sku,'') AS model, IFNULL(m.brand,'') AS brand FROM units u " +
            "LEFT JOIN models m ON m.name = u.sku WHERE u.serial1 = ?", s)
            .firstOrNull() ?: return Outcome(false, "No handset with serial " + s + " is on the shelf.")

        val model = row["model"] as? String ?: ""
        val brand = row["brand"] as? String ?: ""

        if (!brand.equals(mine, true)) {
            record(db, auditId, s, model, brand, now, "refused")
            return Outcome(false,
                (model.ifBlank { "That handset" }) + " is " + brand.ifBlank { "another brand" } +
                    ". You audit " + mine + " only.")
        }

        record(db, auditId, s, model, brand, now, "found")
        return Outcome(true, (model.ifBlank { s }) + " found on the shelf.")
    }

    private fun record(db: Db, auditId: Long, serial: String, model: String, brand: String, now: Long, result: String) {
        db.update("INSERT INTO audit_lines(auditId, model, bookQty, countedQty, cost, serial, brand, scannedMs, result) " +
                  "VALUES(?,?,0,1,0,?,?,?,?)", auditId, model, serial, brand, now, result)
    }

    fun lines(db: Db, auditId: Long): List<Found> =
        db.query("SELECT IFNULL(serial,'') AS s, IFNULL(model,'') AS m, IFNULL(brand,'') AS b, " +
                 "IFNULL(result,'') AS r FROM audit_lines WHERE auditId = ? ORDER BY id", auditId)
            .map { Found(it["s"] as? String ?: "", it["m"] as? String ?: "", it["b"] as? String ?: "", it["r"] as? String ?: "") }

    /** Found, and refused. A manager needs both numbers. */
    fun summary(db: Db, auditId: Long): Pair<Int, Int> {
        fun n(what: String) = (db.query("SELECT COUNT(*) AS c FROM audit_lines WHERE auditId = ? AND result = ?",
            auditId, what).firstOrNull()?.get("c") as? Number)?.toInt() ?: 0
        return n("found") to n("refused")
    }

    /** What the shelf should hold for that brand, so the manager sees what the rep never reached. */
    fun expected(db: Db, branch: String, brand: String): Int =
        // again: the brand lives on the model, not on the unit
        (db.query("SELECT COUNT(*) AS c FROM units u LEFT JOIN models m ON m.name = u.sku " +
                  "WHERE u.branch = ? AND u.status <> 'SOLD' AND UPPER(IFNULL(m.brand,'')) = UPPER(?)",
                  branch, brand)
            .firstOrNull()?.get("c") as? Number)?.toInt() ?: 0

    /**
     * The manager countersigns, or disputes. A rep may not verify his own audit, and a rep may not
     * verify anyone's - the second signature is a second person, not a second tap.
     */
    fun verify(db: Db, auditId: Long, byName: String, approve: Boolean, note: String,
               now: Long = System.currentTimeMillis()): String? {
        val state = stateOf(db, auditId)
        if (state.isBlank()) return "That audit does not exist."
        if (state != OPEN) return "This audit is already " + state + "."
        if (byName.equals(startedBy(db, auditId), true)) return "A rep cannot verify his own audit."
        // the People screen keeps people in `users`; reading `people` here would refuse a real
        // manager and tell him he is not one
        fun roleIn(table: String): String =
            db.query("SELECT IFNULL(role,'') AS r FROM " + table + " WHERE name = ?", byName.trim())
                .firstOrNull()?.get("r") as? String ?: ""
        val role = roleIn("users").ifBlank { roleIn("people") }
        if (!role.equals("Manager", true) && !role.equals("Owner", true)) {
            return byName + " is not a manager, so cannot verify an audit."
        }
        // the shelf will change; the figures at the moment of signing must not
        val figures = variance(db, auditId).line()
        val kept = (note.trim() + (if (note.isBlank()) "" else "  |  ") + figures).trim()
        db.update("UPDATE audits SET state = ?, verifiedBy = ?, verifiedMs = ?, note = ? WHERE id = ?",
            if (approve) VERIFIED else DISPUTED, byName, now, kept, auditId)
        return null
    }

    /**
     * Closes an audit that was never signed off.
     *
     * Without this an abandoned count stays open for ever, and a fresh count of the same brand sits
     * beside it - two open audits of one shelf, neither of them the truth. A manager closes it, with
     * a reason, and it is kept: the shop can still see that a count was started and dropped.
     */
    fun close(db: Db, auditId: Long, byName: String, reason: String,
              now: Long = System.currentTimeMillis()): String? {
        val state = stateOf(db, auditId)
        if (state.isBlank()) return "That audit does not exist."
        if (state != OPEN) return "This audit is already " + state + "."
        if (reason.isBlank()) return "Say why it is being closed - a shop will ask later."
        fun roleIn(table: String): String =
            db.query("SELECT IFNULL(role,'') AS r FROM " + table + " WHERE name = ?", byName.trim())
                .firstOrNull()?.get("r") as? String ?: ""
        val role = roleIn("users").ifBlank { roleIn("people") }
        if (!role.equals("Manager", true) && !role.equals("Owner", true)) {
            return byName + " is not a manager, so cannot close an audit."
        }
        if (byName.equals(startedBy(db, auditId), true)) return "A rep cannot close his own audit."
        val figures = variance(db, auditId).line()
        val kept = (reason.trim() + "  |  " + figures).trim()
        db.update("UPDATE audits SET state = ?, verifiedBy = ?, verifiedMs = ?, note = ? WHERE id = ?",
            ABANDONED, byName, now, kept, auditId)
        return null
    }

    /**
     * The difference, as figures: what the shelf should hold, what the rep reached, and what is
     * missing. A note that says "checked, all fine" is an opinion; four numbers are a record.
     */
    data class Variance(val expected: Int, val found: Int, val refused: Int) {
        val missing: Int get() = (expected - found).coerceAtLeast(0)
        fun line(): String =
            "shelf " + expected + " · found " + found + " · missing " + missing +
                (if (refused > 0) " · refused " + refused else "")
    }

    fun variance(db: Db, auditId: Long): Variance {
        val branch = db.query("SELECT IFNULL(branch,'') AS b FROM audits WHERE id = ?", auditId)
            .firstOrNull()?.get("b") as? String ?: ""
        val brand = brandOfAudit(db, auditId)
        val (found, refused) = summary(db, auditId)
        return Variance(if (brand.isBlank()) 0 else expected(db, branch, brand), found, refused)
    }

    /** Starts an audit for the brand this person is assigned to, and refuses anyone without one. */
    fun start(db: Db, branch: String, byName: String, now: Long = System.currentTimeMillis()): Long {
        val brand = brandOf(db, byName)
        require(brand.isNotBlank()) { byName + " is not assigned to a brand, so cannot audit" }
        val id = Audit.start(db, branch, byName, "", now)
        db.update("UPDATE audits SET brand = ?, state = ? WHERE id = ?", brand, OPEN, id)
        return id
    }
}
