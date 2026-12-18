package com.swamendu.cckhata.data

/**
 * A stock audit: one brand's rep counting that brand's shelf, and a manager countersigning it.
 *
 * The rule the shop asked for is the rule enforced here: **a rep audits his own brand and no other.**
 * A Samsung rep may quote a Vivo handset - quoting promises nothing - but he may not certify that a
 * Vivo handset is on the shelf, because he has no standing with that brand. So the brand is checked
 * on every scan, against the brand the rep is assigned, not against what the phone happens to say.
 *
 * An audit never moves stock. It records what was found.
 */
object Audits {

    const val OPEN = "open"
    const val VERIFIED = "verified"
    const val DISPUTED = "disputed"

    data class Audit(val id: Long, val outlet: String, val startedMs: Long, val byName: String,
                     val brand: String, val state: String, val verifiedBy: String, val note: String)

    data class Line(val serial: String, val model: String, val brand: String, val scannedMs: Long, val result: String)

    data class Result(val ok: Boolean, val text: String, val model: String = "", val brand: String = "")

    /** What a rep is assigned to. A blank brand means he is not a brand rep and may not audit. */
    fun brandOf(db: Db, name: String): String =
        db.query("SELECT IFNULL(brand,'') AS b FROM people WHERE name = ?", name)
            .firstOrNull()?.get("b") as? String ?: ""

    fun start(db: Db, outlet: String, byName: String, ms: Long): Long {
        val brand = brandOf(db, byName)
        require(brand.isNotBlank()) { byName + " is not assigned to a brand, so cannot audit" }
        db.update("INSERT INTO audits(outlet, startedMs, byName, brand, state) VALUES(?,?,?,?,?)",
            outlet, ms, byName, brand, OPEN)
        val id = (db.query("SELECT last_insert_rowid() AS i").firstOrNull()?.get("i") as? Number)?.toLong() ?: 0L
        return id
    }

    fun of(db: Db, id: Long): Audit? =
        db.query("SELECT id, outlet, startedMs, byName, IFNULL(brand,'') AS brand, state, " +
                 "IFNULL(verifiedBy,'') AS vb, IFNULL(note,'') AS note FROM audits WHERE id = ?", id)
            .firstOrNull()?.let {
                Audit((it["id"] as Number).toLong(), it["outlet"] as? String ?: "",
                    (it["startedMs"] as? Number)?.toLong() ?: 0L, it["byName"] as? String ?: "",
                    it["brand"] as? String ?: "", it["state"] as? String ?: "",
                    it["vb"] as? String ?: "", it["note"] as? String ?: "")
            }

    /**
     * Scans one handset into the audit.
     *
     * Refused, with a sentence the rep can act on: a serial that is not on the shelf, a handset of
     * another brand, and the same serial twice in one audit.
     */
    fun scan(db: Db, auditId: Long, serial: String, ms: Long): Result {
        val a = of(db, auditId) ?: return Result(false, "That audit does not exist.")
        if (a.state != OPEN) return Result(false, "This audit is closed - it has already been " + a.state + ".")
        val s = serial.trim()
        if (s.isBlank()) return Result(false, "Type or scan a serial first.")

        val already = db.query("SELECT 1 FROM audit_lines WHERE auditId = ? AND serial = ?", auditId, s)
        if (already.isNotEmpty()) return Result(false, "That serial is already in this audit.")

        // what the shelf says this handset is
        val row = db.query(
            "SELECT IFNULL(brand,'') AS brand, IFNULL(model,'') AS model FROM units WHERE serial1 = ?", s)
            .firstOrNull()
            ?: return Result(false, "No handset with serial " + s + " is on the shelf.")

        val modelBrand = (row["brand"] as? String ?: "").ifBlank {
            db.query("SELECT IFNULL(brand,'') AS b FROM models WHERE name = ?", row["model"] as? String ?: "")
                .firstOrNull()?.get("b") as? String ?: ""
        }
        val model = row["model"] as? String ?: ""

        if (!modelBrand.equals(a.brand, true)) {
            db.update("INSERT INTO audit_lines(auditId, serial, model, brand, scannedMs, result) VALUES(?,?,?,?,?,?)",
                auditId, s, model, modelBrand, ms, "refused")
            return Result(false,
                model + " is " + modelBrand.ifBlank { "another brand" } + ". You audit " + a.brand + " only.",
                model, modelBrand)
        }

        db.update("INSERT INTO audit_lines(auditId, serial, model, brand, scannedMs, result) VALUES(?,?,?,?,?,?)",
            auditId, s, model, modelBrand, ms, "found")
        return Result(true, model + " found on the shelf.", model, modelBrand)
    }

    fun lines(db: Db, auditId: Long): List<Line> =
        db.query("SELECT serial, IFNULL(model,'') AS model, IFNULL(brand,'') AS brand, " +
                 "IFNULL(scannedMs,0) AS ms, IFNULL(result,'') AS r FROM audit_lines WHERE auditId = ? ORDER BY id",
            auditId).map {
            Line(it["serial"] as? String ?: "", it["model"] as? String ?: "", it["brand"] as? String ?: "",
                (it["ms"] as? Number)?.toLong() ?: 0L, it["r"] as? String ?: "")
        }

    /** How many of the brand's handsets were found, and how many were refused. */
    fun summary(db: Db, auditId: Long): Pair<Int, Int> {
        val found = (db.query("SELECT COUNT(*) AS c FROM audit_lines WHERE auditId = ? AND result = 'found'", auditId)
            .firstOrNull()?.get("c") as? Number)?.toInt() ?: 0
        val refused = (db.query("SELECT COUNT(*) AS c FROM audit_lines WHERE auditId = ? AND result = 'refused'", auditId)
            .firstOrNull()?.get("c") as? Number)?.toInt() ?: 0
        return found to refused
    }

    /** The shelf count for that brand, so the manager can see what the rep did not reach. */
    fun expected(db: Db, outlet: String, brand: String): Int =
        (db.query("SELECT COUNT(*) AS c FROM units WHERE status = 'IN_STOCK' AND IFNULL(branch,'') = ? " +
                  "AND UPPER(IFNULL(brand,'')) = UPPER(?)", outlet, brand)
            .firstOrNull()?.get("c") as? Number)?.toInt() ?: 0

    /**
     * The manager countersigns, or disputes. A rep may not verify his own audit - the whole point of
     * the second signature is that it is a second person.
     */
    fun verify(db: Db, auditId: Long, byName: String, approve: Boolean, note: String, ms: Long): String? {
        val a = of(db, auditId) ?: return "That audit does not exist."
        if (a.state != OPEN) return "This audit is already " + a.state + "."
        if (byName.equals(a.byName, true)) return "A rep cannot verify his own audit."
        val role = db.query("SELECT IFNULL(role,'') AS r FROM people WHERE name = ?", byName)
            .firstOrNull()?.get("r") as? String ?: ""
        if (!role.equals("Manager", true) && !role.equals("Owner", true)) {
            return byName + " is not a manager, so cannot verify an audit."
        }
        db.update("UPDATE audits SET state = ?, verifiedBy = ?, verifiedMs = ?, note = ? WHERE id = ?",
            if (approve) VERIFIED else DISPUTED, byName, ms, note, auditId)
        return null
    }

    fun openAt(db: Db, outlet: String): List<Audit> =
        db.query("SELECT id FROM audits WHERE outlet = ? AND state = ? ORDER BY id DESC", outlet, OPEN)
            .mapNotNull { of(db, (it["id"] as Number).toLong()) }
}
