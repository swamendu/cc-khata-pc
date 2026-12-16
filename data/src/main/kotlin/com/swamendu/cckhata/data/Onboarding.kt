package com.swamendu.cckhata.data

import com.swamendu.cckhata.domain.stateFromGstin

data class ShopSetup(
    val name: String,
    val address: String,
    val gstin: String,
    val state: String,
    val invoicePrefix: String,
    val phone: String = ""
)

/**
 * The shop itself. Until this exists there is no GSTIN to print and no series to number from,
 * so a bill raised before setup is not a legal invoice.
 */
object Onboarding {

    fun isSetUp(db: Db): Boolean =
        (db.query("SELECT COUNT(*) AS n FROM branches").firstOrNull()?.get("n") as? Number)?.toInt() ?: 0 > 0

    fun shop(db: Db): ShopSetup? =
        db.query("SELECT name, address, gstin, state, series, phone FROM branches WHERE code = ?",
            com.swamendu.cckhata.data.Branches.active(db)?.code ?: "S01")
            .firstOrNull()?.let {
                ShopSetup(
                    name = it["name"] as? String ?: "",
                    address = it["address"] as? String ?: "",
                    gstin = it["gstin"] as? String ?: "",
                    state = it["state"] as? String ?: "",
                    invoicePrefix = it["series"] as? String ?: "",
                    phone = it["phone"] as? String ?: ""
                )
            }

    /**
     * A GSTIN's first two digits are the State. A shop that types a mismatch would file its
     * returns against the wrong State, so it is refused here rather than discovered later.
     */
    fun setup(db: Db, s: ShopSetup, code: String = "S01"): String {
        require(s.name.isNotBlank()) { "the shop needs a name" }
        val g = s.gstin.trim().uppercase()
        require(g.length == 15) { "a GSTIN is 15 characters" }
        // the State test only reads two characters; the check digit is what catches a typo
        com.swamendu.cckhata.domain.Gstin.problem(g)?.let { throw IllegalArgumentException(it) }
        val st = stateFromGstin(g) ?: throw IllegalArgumentException("the GSTIN does not begin with a State code")
        val typed = s.state.trim()
        if (typed.isNotBlank() && typed != st) {
            throw IllegalArgumentException("the GSTIN is registered in State " + st + ", not " + typed)
        }
        val prefix = s.invoicePrefix.trim().ifBlank { code }
        require(prefix.length == 3) { "the invoice prefix is three characters, like S01" }
        db.update(
            """INSERT OR REPLACE INTO branches(code, name, address, pincode, gstin, phone, state,
               series, nextSerial, invCode, serialMonth)
               VALUES(?,?,?,?,?,?,?,?,1,?,'')""",
            code, s.name.trim(), s.address.trim(), "", g, s.phone.trim(), st, prefix, prefix
        )
        return code
    }
}
