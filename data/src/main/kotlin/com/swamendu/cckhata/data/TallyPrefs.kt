package com.swamendu.cckhata.data

/**
 * What the Tally export needs to know about the shop's own company file.
 *
 * Tally matches the company name and every ledger name **exactly**, so a shop whose company is
 * called "Mobile Mania - 2026-2027" and whose sales ledger is "Sales @ 18%" cannot use the
 * defaults. These are the shop's own words, kept in the book so they survive a restart.
 */
object TallyPrefs {

    private const val COMPANY = "tally.company"
    private const val SALES = "tally.sales"
    private const val PURCHASE = "tally.purchase"

    private fun get(db: Db, k: String): String =
        db.query("SELECT v FROM meta WHERE k = ?", k).firstOrNull()?.get("v") as? String ?: ""

    private fun put(db: Db, k: String, v: String) =
        db.update("INSERT OR REPLACE INTO meta(k, v) VALUES(?, ?)", k, v.trim())

    /** The company as Tally names it. Left blank, the export says so rather than guessing. */
    fun company(db: Db): String = get(db, COMPANY)
    fun setCompany(db: Db, v: String) = put(db, COMPANY, v)

    /** The ledgers, defaulted to what most shops call them. */
    fun ledgers(db: Db): TallyExport.Ledgers {
        val sales = get(db, SALES)
        val purchase = get(db, PURCHASE)
        return TallyExport.Ledgers(
            sales = sales.ifBlank { "Sales" },
            purchase = purchase.ifBlank { "Purchase" }
        )
    }

    fun setSalesLedger(db: Db, v: String) = put(db, SALES, v)
    fun setPurchaseLedger(db: Db, v: String) = put(db, PURCHASE, v)

    /** One sentence for the screen: what is still missing before an export is worth making. */
    fun readiness(db: Db): String = when {
        company(db).isBlank() -> "Add the company name exactly as Tally shows it"
        else -> "Ready: vouchers will be addressed to " + company(db)
    }
}
