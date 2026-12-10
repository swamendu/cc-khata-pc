package com.swamendu.cckhata.data

/**
 * Whether the printed bill carries a UPI payment code.
 *
 * The shop decides. Until it decides, the answer is "yes if there is a UPI id to encode" - a code
 * with nothing in it is worse than no code at all, and a shop that has typed its UPI id has said
 * what it wants.
 */
object InvoiceQr {

    const val SETTING = "invoice.qr"

    fun isOn(db: Db): Boolean {
        val v = db.query("SELECT v FROM meta WHERE k = ?", SETTING).firstOrNull()?.get("v") as? String
        if (v != null) return v == "1"
        val upi = ShopSettings.load(db)?.upi ?: ""
        return upi.isNotBlank()
    }

    fun setOn(db: Db, on: Boolean) =
        db.update("INSERT OR REPLACE INTO meta(k, v) VALUES(?, ?)", SETTING, if (on) "1" else "0")

    /** A shop with no UPI id cannot turn it on, however the setting is stored. */
    fun effective(db: Db): Boolean = isOn(db) && (ShopSettings.load(db)?.upi ?: "").isNotBlank()
}
