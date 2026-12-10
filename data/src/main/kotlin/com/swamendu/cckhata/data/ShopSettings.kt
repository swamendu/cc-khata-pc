package com.swamendu.cckhata.data

import com.swamendu.cckhata.domain.stateFromGstin

data class Shop(
    val code: String,
    val name: String,
    val address: String,
    val address2: String,
    val landmark: String,
    val pincode: String,
    val phone: String,
    val email: String,
    val gstin: String,
    val state: String,
    val upi: String,
    val bank: String,
    val ifsc: String,
    val jurisdiction: String,
    val defaultTax: Double,
    val invoicePrefix: String,
    /** true: the rate already includes GST. false: GST is added on top, as the Android app can do. */
    val pricesIncludeGst: Boolean = true
)

data class ChangeEntry(val ms: Long, val who: String, val action: String, val detail: String)

/**
 * The shop's own details, and a plain record of what was changed.
 *
 * Rule 56 asks for an audit trail; this is the smallest honest version of it - who changed what,
 * when. It is append-only: nothing here is ever edited or deleted.
 */
object ShopSettings {

    fun load(db: Db): Shop? =
        db.query(
            """SELECT code, name, address, IFNULL(address2,'') AS a2, IFNULL(landmark,'') AS lm,
                      pincode, phone, IFNULL(email,'') AS em, gstin, state, IFNULL(upi,'') AS up,
                      IFNULL(bank,'') AS bk, IFNULL(ifsc,'') AS ifc, IFNULL(jurisdiction,'') AS ju,
                      IFNULL(defaultTax,18) AS dt, series, IFNULL(divisor,1) AS dv
               FROM branches WHERE code = ?""",
            Branches.active(db)?.code ?: "S01"
        ).firstOrNull()?.let {
            Shop(
                code = it["code"] as? String ?: "S01",
                name = it["name"] as? String ?: "",
                address = it["address"] as? String ?: "",
                address2 = it["a2"] as? String ?: "",
                landmark = it["lm"] as? String ?: "",
                pincode = it["pincode"] as? String ?: "",
                phone = it["phone"] as? String ?: "",
                email = it["em"] as? String ?: "",
                gstin = it["gstin"] as? String ?: "",
                state = it["state"] as? String ?: "",
                upi = it["up"] as? String ?: "",
                bank = it["bk"] as? String ?: "",
                ifsc = it["ifc"] as? String ?: "",
                jurisdiction = it["ju"] as? String ?: "",
                defaultTax = (it["dt"] as? Number)?.toDouble() ?: 18.0,
                invoicePrefix = it["series"] as? String ?: "",
                pricesIncludeGst = ((it["dv"] as? Number)?.toInt() ?: 1) != 0
            )
        }

    /** Saving the shop is a change worth recording, so it is recorded with the person who did it. */
    fun save(db: Db, shop: Shop, who: String = ""): Boolean {
        require(shop.name.isNotBlank()) { "the shop needs a name" }
        val g = shop.gstin.trim().uppercase()
        if (g.isNotBlank()) {
            require(g.length == 15) { "a GSTIN is 15 characters" }
            val fromGstin = stateFromGstin(g)
                ?: throw IllegalArgumentException("the GSTIN does not begin with a State code")
            if (shop.state.isNotBlank() && shop.state != fromGstin) {
                throw IllegalArgumentException("the GSTIN is registered in State " + fromGstin + ", not " + shop.state)
            }
        }
        require(shop.defaultTax >= 0.0 && shop.defaultTax <= 100.0) { "the default tax must be between 0 and 100" }

        val before = load(db)
        db.update(
            """UPDATE branches SET name=?, address=?, address2=?, landmark=?, pincode=?, phone=?, email=?,
               gstin=?, state=?, upi=?, bank=?, ifsc=?, jurisdiction=?, defaultTax=?, divisor=?
               WHERE code=?""",
            shop.name.trim(), shop.address.trim(), shop.address2.trim(), shop.landmark.trim(),
            shop.pincode.trim(), shop.phone.trim(), shop.email.trim(), g,
            shop.state.trim().ifBlank { stateFromGstin(g) ?: "" },
            shop.upi.trim(), shop.bank.trim(), shop.ifsc.trim().uppercase(), shop.jurisdiction.trim(),
            shop.defaultTax, if (shop.pricesIncludeGst) 1 else 0, shop.code
        )
        val changed = before != null && before.copy(
            name = shop.name.trim(), address = shop.address.trim(), address2 = shop.address2.trim(),
            landmark = shop.landmark.trim(), pincode = shop.pincode.trim(), phone = shop.phone.trim(),
            email = shop.email.trim(), gstin = g,
            state = shop.state.trim().ifBlank { stateFromGstin(g) ?: "" },
            upi = shop.upi.trim(), bank = shop.bank.trim(), ifsc = shop.ifsc.trim().uppercase(),
            jurisdiction = shop.jurisdiction.trim(), defaultTax = shop.defaultTax,
            pricesIncludeGst = shop.pricesIncludeGst
        ) != before
        if (changed) log(db, who, "shop", shop.name.trim())
        return changed
    }

    fun log(db: Db, who: String, action: String, detail: String, now: Long = System.currentTimeMillis()) {
        db.update("INSERT INTO change_log(ms, who, action, detail) VALUES(?,?,?,?)",
            now, who.trim(), action.trim(), detail.trim())
    }

    fun changes(db: Db, limit: Int = 50): List<ChangeEntry> =
        db.query("SELECT ms, who, action, detail FROM change_log ORDER BY ms DESC, id DESC LIMIT ?", limit)
            .map {
                ChangeEntry(
                    (it["ms"] as? Number)?.toLong() ?: 0L,
                    it["who"] as? String ?: "",
                    it["action"] as? String ?: "",
                    it["detail"] as? String ?: ""
                )
            }

    /** "What is in this database" - the row count per table, so a backup can be judged at a glance. */
    fun tableCounts(db: Db): List<Pair<String, Int>> {
        val tables = listOf("bills", "units", "customers", "grn", "schemes", "trade_ins", "finance",
            "ledger", "expenses", "skus", "models", "distributors", "vendors", "users", "change_log")
        return tables.map { t ->
            val n = try {
                (db.query("SELECT COUNT(*) AS n FROM " + t).firstOrNull()?.get("n") as? Number)?.toInt() ?: 0
            } catch (e: Exception) { 0 }
            t to n
        }
    }
}
