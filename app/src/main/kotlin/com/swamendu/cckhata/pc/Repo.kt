package com.swamendu.cckhata.pc

import com.swamendu.cckhata.data.Db

data class BillRow(
    val ms: Long, val inv: String, val date: String, val buyer: String,
    val total: Double, val cogs: Double, val branch: String, val salesman: String
)

data class Totals(val bills: Int, val sales: Double, val cogs: Double, val noCost: Int) {
    val gross: Double get() = sales - cogs
}

object Repo {

    fun recentBills(db: Db, limit: Int = 200): List<BillRow> =
        db.query(
            """SELECT ms, inv, date, buyer, total, cogs, branch, salesman FROM bills
               WHERE IFNULL(quote,0)=0 AND IFNULL(cancelled,0)=0
               ORDER BY ms DESC LIMIT ?""", limit
        ).map {
            BillRow(
                ms = (it["ms"] as? Number)?.toLong() ?: 0L,
                inv = it["inv"] as? String ?: "",
                date = it["date"] as? String ?: "",
                buyer = it["buyer"] as? String ?: "",
                total = (it["total"] as? Number)?.toDouble() ?: 0.0,
                cogs = (it["cogs"] as? Number)?.toDouble() ?: 0.0,
                branch = it["branch"] as? String ?: "",
                salesman = it["salesman"] as? String ?: ""
            )
        }

    fun totals(db: Db, fromMs: Long, toMs: Long): Totals {
        val rows = db.query(
            """SELECT COUNT(*) AS n, IFNULL(SUM(total),0) AS s, IFNULL(SUM(cogs),0) AS c,
                      SUM(CASE WHEN IFNULL(cogs,0) <= 0.004 THEN 1 ELSE 0 END) AS nc
               FROM bills WHERE ms >= ? AND ms < ? AND IFNULL(quote,0)=0 AND IFNULL(cancelled,0)=0""",
            fromMs, toMs
        )
        val r = rows.firstOrNull() ?: return Totals(0, 0.0, 0.0, 0)
        return Totals(
            bills = (r["n"] as? Number)?.toInt() ?: 0,
            sales = (r["s"] as? Number)?.toDouble() ?: 0.0,
            cogs = (r["c"] as? Number)?.toDouble() ?: 0.0,
            noCost = (r["nc"] as? Number)?.toInt() ?: 0
        )
    }

    fun stockUnits(db: Db): Int =
        (db.query("SELECT COUNT(*) AS n FROM units WHERE status <> 'SOLD'").firstOrNull()?.get("n") as? Number)?.toInt() ?: 0

    fun outlets(db: Db): List<Pair<String, String>> =
        db.query("SELECT code, name FROM branches ORDER BY code")
            .map { (it["code"] as? String ?: "") to (it["name"] as? String ?: "") }

    fun seedSample(db: Db) {
        val now = System.currentTimeMillis()
        db.tx {
            db.update(
                "INSERT OR IGNORE INTO branches(code,name,state,series,nextSerial,gstin) VALUES(?,?,?,?,?,?)",
                "S01", "Mobile Mania", "21", "S01", 4, "21ABCDE1234F1Z5"
            )
            val sample = listOf(
                Triple("S01/2627/00001", 79999.0, 71000.0),
                Triple("S01/2627/00002", 24999.0, 21500.0),
                Triple("S01/2627/00003", 15499.0, 13800.0)
            )
            sample.forEachIndexed { i, (inv, total, cogs) ->
                db.update(
                    """INSERT OR IGNORE INTO bills(ms, quote, inv, date, total, taxable, cgst, sgst, igst,
                       tax, interState, cogs, profit, paid, balance, cash, upi, card, buyer, branch, series, gstin)
                       VALUES(?,0,?,?,?,?,?,?,0,?,0,?,?,?,0,?,0,0,?,?,?,?)""",
                    now - (3 - i) * 3_600_000L, inv, "08/12/2026",
                    total, total / 1.18, (total - total / 1.18) / 2, (total - total / 1.18) / 2,
                    total - total / 1.18, cogs, total - cogs, total, total,
                    "Walk-in customer", "S01", "S01/2627", "21ABCDE1234F1Z5"
                )
            }
        }
    }
}
