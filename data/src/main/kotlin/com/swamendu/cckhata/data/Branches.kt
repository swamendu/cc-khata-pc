package com.swamendu.cckhata.data

/**
 * One shop, or several.
 *
 * Ported from the Android app's `loadBranches` / `saveBranch` / `renameBranch` / `activeBranchCode`.
 * A branch is an outlet with its own GSTIN, its own invoice series and its own counter: two outlets
 * bill under two different numbers, and a bill knows which one issued it.
 *
 * The active outlet is a setting, not a guess. Every screen that used to take
 * `FROM branches ORDER BY code` and hope now asks for [active].
 */
data class Branch(
    val code: String,
    val name: String,
    val address: String = "",
    val pincode: String = "",
    val gstin: String = "",
    val phone: String = "",
    val state: String = "",
    val series: String = "",
    val nextSerial: Int = 1,
    val invCode: String = "",
    val serialMonth: String = ""
)

object Branches {

    private const val ACTIVE = "activeBranch"
    private const val MULTI = "multiOutlet"

    private fun meta(db: Db, key: String): String =
        db.query("SELECT v FROM meta WHERE k = ?", key).firstOrNull()?.get("v") as? String ?: ""

    private fun put(db: Db, key: String, value: String) =
        db.update("INSERT OR REPLACE INTO meta(k, v) VALUES(?, ?)", key, value)

    /** Is this shop running more than one counter? */
    fun isMultiOutlet(db: Db): Boolean = meta(db, MULTI) == "1"

    fun setMultiOutlet(db: Db, on: Boolean) = put(db, MULTI, if (on) "1" else "0")

    fun list(db: Db): List<Branch> =
        db.query(
            """SELECT code, name, IFNULL(address,'') AS address, IFNULL(pincode,'') AS pincode,
                      IFNULL(gstin,'') AS gstin, IFNULL(phone,'') AS phone, IFNULL(state,'') AS state,
                      IFNULL(series,'') AS series, IFNULL(nextSerial,1) AS nextSerial,
                      IFNULL(invCode,'') AS invCode, IFNULL(serialMonth,'') AS serialMonth
               FROM branches ORDER BY code"""
        ).map {
            Branch(
                code = it["code"] as? String ?: "",
                name = it["name"] as? String ?: "",
                address = it["address"] as? String ?: "",
                pincode = it["pincode"] as? String ?: "",
                gstin = it["gstin"] as? String ?: "",
                phone = it["phone"] as? String ?: "",
                state = it["state"] as? String ?: "",
                series = it["series"] as? String ?: "",
                nextSerial = (it["nextSerial"] as? Number)?.toInt() ?: 1,
                invCode = it["invCode"] as? String ?: "",
                serialMonth = it["serialMonth"] as? String ?: ""
            )
        }

    /**
     * The outlet the counter is billing from. Falls back to the first one, so a database made
     * before this existed still opens and still bills.
     */
    fun active(db: Db): Branch? {
        val all = list(db)
        if (all.isEmpty()) return null
        val chosen = meta(db, ACTIVE)
        return all.firstOrNull { it.code.equals(chosen, true) } ?: all.first()
    }

    fun setActive(db: Db, code: String) {
        require(list(db).any { it.code.equals(code, true) }) { "there is no outlet " + code }
        put(db, ACTIVE, code)
    }

    fun save(db: Db, b: Branch): Boolean {
        require(b.code.isNotBlank()) { "an outlet needs a code" }
        require(b.name.isNotBlank()) { "an outlet needs a name" }
        val g = b.gstin.trim().uppercase()
        if (g.isNotBlank()) {
            require(g.length == 15) { "a GSTIN is 15 characters" }
            require(com.swamendu.cckhata.domain.stateFromGstin(g) != null) {
                "the GSTIN does not begin with a State code"
            }
        }
        db.update(
            """INSERT OR REPLACE INTO branches(code, name, address, pincode, gstin, phone, state,
               series, nextSerial, invCode, serialMonth) VALUES(?,?,?,?,?,?,?,?,?,?,?)""",
            b.code.trim().uppercase(), b.name.trim(), b.address, b.pincode, g, b.phone,
            b.state, b.series.ifBlank { b.code }, b.nextSerial, b.invCode.uppercase(), b.serialMonth
        )
        // the first outlet ever saved becomes the active one, so a shop never opens on nothing
        if (meta(db, ACTIVE).isBlank()) put(db, ACTIVE, b.code.trim().uppercase())
        return true
    }

    /**
     * Changes an outlet's code. Bills already issued keep the number they were printed with -
     * only the outlet moves - which is why the bills table is left alone.
     */
    fun rename(db: Db, oldCode: String, newCode: String) {
        val old = list(db).firstOrNull { it.code.equals(oldCode, true) }
            ?: throw IllegalArgumentException("there is no outlet " + oldCode)
        val clean = newCode.trim().uppercase()
        require(clean.isNotBlank()) { "the new code cannot be blank" }
        require(clean != old.code) { "the code is already " + clean }
        require(list(db).none { it.code.equals(clean, true) }) { "there is already an outlet " + clean }
        db.tx {
            save(db, old.copy(code = clean))
            db.update("DELETE FROM branches WHERE code = ?", old.code)
            if (meta(db, ACTIVE).equals(old.code, true)) put(db, ACTIVE, clean)
        }
    }

    /** A second counter: its own code, name and GSTIN, and its own series starting at one. */
    fun add(db: Db, code: String, name: String, gstin: String = "", state: String = "", address: String = ""): Branch {
        val clean = code.trim().uppercase()
        require(clean.isNotBlank()) { "an outlet needs a code" }
        require(list(db).none { it.code.equals(clean, true) }) { "there is already an outlet " + clean }
        val b = Branch(code = clean, name = name.trim(), address = address, gstin = gstin,
            state = state, series = clean, nextSerial = 1, invCode = "")
        save(db, b)
        return b
    }
}
