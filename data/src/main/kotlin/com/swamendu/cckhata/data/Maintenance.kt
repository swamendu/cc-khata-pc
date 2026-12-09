package com.swamendu.cckhata.data

import java.io.File

data class Diagnostics(
    val version: String,
    val stage: String,
    val dbPath: String,
    val dbBytes: Long,
    val freeDiskBytes: Long,
    val javaVersion: String,
    val os: String,
    val counts: List<Pair<String, Int>>
)

/**
 * The two guarded resets, ported from `wipeTransactions` and `wipeEverything`.
 *
 * "Transactions" means the business activity of the shop: bills, stock, purchases, ledger,
 * expenses, claims, trade-ins and loans. What is left behind is everything you would have to
 * retype by hand - the shop, its people, its catalogue and its parties.
 *
 * Both require the caller to type the confirmation word. A reset that a stray click can trigger
 * is not a guarded reset.
 */
object Maintenance {

    private val TRANSACTIONS = listOf(
        "bills", "units", "grn_lines", "grn", "grn_payments", "ledger", "expenses",
        "scheme_claims", "trade_ins", "finance", "audit_lines", "audits"
    )

    private val MASTER = listOf(
        "branches", "people", "users", "customers", "skus", "models", "brands", "categories",
        "distributors", "vendors", "schemes", "scheme_slabs", "scheme_models", "devices", "change_log"
    )

    fun wipeTransactions(db: Db, who: String = "", confirm: String): Int {
        require(confirm.trim().equals("DELETE", true)) { "type DELETE to confirm" }
        var n = 0
        db.tx {
            TRANSACTIONS.forEach { t ->
                n += try {
                    val before = (db.query("SELECT COUNT(*) AS n FROM " + t).firstOrNull()?.get("n") as? Number)?.toInt() ?: 0
                    db.update("DELETE FROM " + t)
                    before
                } catch (e: Exception) { 0 }
            }
        }
        // the number series is deliberately NOT reset: a voided period never reissues a number
        ShopSettings.log(db, who, "wipe-transactions", n.toString() + " rows")
        return n
    }

    fun wipeEverything(db: Db, who: String = "", confirm: String): Int {
        require(confirm.trim().equals("DELETE EVERYTHING", true)) { "type DELETE EVERYTHING to confirm" }
        var n = 0
        db.tx {
            (TRANSACTIONS + MASTER).forEach { t ->
                n += try {
                    val before = (db.query("SELECT COUNT(*) AS n FROM " + t).firstOrNull()?.get("n") as? Number)?.toInt() ?: 0
                    db.update("DELETE FROM " + t)
                    before
                } catch (e: Exception) { 0 }
            }
        }
        return n
    }

    fun diagnostics(db: Db, dbPath: String, version: String, stage: String): Diagnostics {
        val f = File(dbPath)
        val free = try { f.absoluteFile.parentFile?.usableSpace ?: 0L } catch (e: Exception) { 0L }
        return Diagnostics(
            version = version,
            stage = stage,
            dbPath = dbPath,
            dbBytes = try { f.length() } catch (e: Exception) { 0L },
            freeDiskBytes = free,
            javaVersion = System.getProperty("java.version") ?: "",
            os = (System.getProperty("os.name") ?: "") + " " + (System.getProperty("os.arch") ?: ""),
            counts = ShopSettings.tableCounts(db)
        )
    }
}
