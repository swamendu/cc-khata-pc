package com.swamendu.cckhata.pc

import com.swamendu.cckhata.data.Db

data class BillRow(
    val ms: Long, val inv: String, val date: String, val buyer: String,
    val total: Double, val cogs: Double, val branch: String, val salesman: String
)

data class Totals(val bills: Int, val sales: Double, val cogs: Double, val noCost: Int,
                  /** The GST inside [sales] - collected for the government, not earned. */
                  val tax: Double = 0.0) {
    val gross: Double get() = sales - cogs
}

object Repo {

    fun recentBills(db: Db, limit: Int = 200): List<BillRow> =
        db.query(
            """SELECT ms, inv, date, buyer, total/100.0 AS total, cogs/100.0 AS cogs, branch, salesman FROM bills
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
            // the columns hold PAISE; dividing here is what stops the dashboard reading 100x
            """SELECT COUNT(*) AS n, IFNULL(SUM(total),0)/100.0 AS s, IFNULL(SUM(cogs),0)/100.0 AS c,
                      SUM(CASE WHEN IFNULL(cogs,0) <= 400 THEN 1 ELSE 0 END) AS nc,
                      IFNULL(SUM(tax),0)/100.0 AS tx
               FROM bills WHERE ms >= ? AND ms < ? AND IFNULL(quote,0)=0 AND IFNULL(cancelled,0)=0""",
            fromMs, toMs
        )
        val r = rows.firstOrNull() ?: return Totals(0, 0.0, 0.0, 0)
        return Totals(
            bills = (r["n"] as? Number)?.toInt() ?: 0,
            sales = (r["s"] as? Number)?.toDouble() ?: 0.0,
            cogs = (r["c"] as? Number)?.toDouble() ?: 0.0,
            noCost = (r["nc"] as? Number)?.toInt() ?: 0,
            tax = (r["tx"] as? Number)?.toDouble() ?: 0.0
        )
    }

    fun stockUnits(db: Db): Int =
        (db.query("SELECT COUNT(*) AS n FROM units WHERE status <> 'SOLD'").firstOrNull()?.get("n") as? Number)?.toInt() ?: 0

    fun outlets(db: Db): List<Pair<String, String>> =
        db.query("SELECT code, name FROM branches WHERE code = ?",
            com.swamendu.cckhata.data.Branches.active(db)?.code ?: "S01")
            .map { (it["code"] as? String ?: "") to (it["name"] as? String ?: "") }

    fun seedSample(db: Db) {
        val now = System.currentTimeMillis()
        // every money value below is PAISE, not rupees
        db.tx {
            db.update(
                "INSERT OR IGNORE INTO branches(code,name,state,series,nextSerial,gstin) VALUES(?,?,?,?,?,?)",
                "S01", "Mobile Mania", "21", "S01", 4, "21ABCDE1234F1Z5"
            )
            val sample = listOf(
                Triple("S01/2627/00001", 79999L, 71000L),
                Triple("S01/2627/00002", 24999L, 21500L),
                Triple("S01/2627/00003", 15499L, 13800L)
            )
            sample.forEachIndexed { i, (inv, totalR, cogsR) ->
                val total = totalR * 100
                val taxable = (total / 1.18).toLong()
                val tax = total - taxable
                val half = tax / 2
                // a bill without its lines is a row, not a bill: the HSN summary, the rate split,
                // the detail card and the customer history all read the lines
                val seededLines = com.swamendu.cckhata.data.Billing.linesJson(listOf(
                    com.swamendu.cckhata.data.NewBillLine(
                        model = "GALAXY A57", qty = 1.0, rate = totalR.toDouble(), gstRate = 18.0, cost = cogsR.toDouble(),
                        serial = "", brand = "SAMSUNG", hsn = "8517"
                    )
                ))
                db.update(
                    """INSERT OR IGNORE INTO bills(ms, quote, inv, date, total, taxable, cgst, sgst, igst,
                       tax, interState, cogs, profit, paid, balance, cash, upi, card, buyer, branch, series, gstin, lines)
                       VALUES(?,0,?,?,?,?,?,?,0,?,0,?,?,?,0,?,0,0,?,?,?,?,?)""",
                    now - (3 - i) * 3_600_000L, inv, "08/12/2026",
                    total, taxable, half, tax - half, tax,
                    cogsR * 100, total - cogsR * 100, total, total,
                    "Walk-in customer", "S01", "S01/2627", "21ABCDE1234F1Z5", seededLines
                )
            }
            db.update("INSERT OR IGNORE INTO schemes(id,name,brand,kind,perUnit,dealerShare,status) VALUES(1,'Diwali slab','SAMSUNG','SLAB',70000,70000,'OPEN')")
            db.update(
                "INSERT OR IGNORE INTO scheme_claims(id,schemeId,billMs,inv,qty,amount,status) VALUES(1,1,?,'S01/2627/00001',4,280000,'ELIGIBLE')",
                now - 3 * 3_600_000L
            )
            db.update(
                "INSERT OR IGNORE INTO finance(ms,inv,date,buyer,lender,financed,disbursed,receivedAmt,status) VALUES(?,?,?,?,?,?,?,?,'SETTLED')",
                now - 2 * 3_600_000L, "S01/2627/00002", "08/12/2026", "Ramesh", "Bajaj",
                1950000L, 1950000L, 1900000L
            )
            db.update("INSERT OR IGNORE INTO customers(phone,name,lastMs,bills) VALUES('9820000001','Ramesh Das',?,2)", now)
            db.update("INSERT OR IGNORE INTO customers(phone,name,lastMs,bills) VALUES('9820000002','Sunita Nayak',?,1)", now - 45L * 86_400_000L)
            db.update("INSERT OR IGNORE INTO customers(phone,name,lastMs,bills) VALUES('9820000003','A K Traders',?,3)", now - 100L * 86_400_000L)
            // a couple of handsets on the shelf, and one already sold, so stock and serial
            // lookup have something true to show instead of zero
            com.swamendu.cckhata.data.Purchase.receive(db, com.swamendu.cckhata.data.GrnDraft(
                distributor = "Sri Mobiles", invoiceNo = "SM/2026/1", branch = "S01",
                lines = listOf(com.swamendu.cckhata.data.GrnLine(
                    model = "GALAXY A57", qty = 2.0, costRupees = 71000.0,
                    serials = "350600000000310\n350600000000311"))
            ))
            val firstBill = (db.query("SELECT ms FROM bills ORDER BY ms LIMIT 1").firstOrNull()?.get("ms") as? Number)?.toLong() ?: 0L
            if (firstBill > 0) {
                db.update("UPDATE units SET status = 'SOLD', billMs = ? WHERE serial1 = '350600000000310'", firstBill)
            }
            com.swamendu.cckhata.data.Master.addCategory(db, "mobile")
            com.swamendu.cckhata.data.Master.addCategory(db, "accessories")
            com.swamendu.cckhata.data.Master.addModel(db, "SAMSUNG", "mobile", "GALAXY A57", hsn = "8517", gstRate = 18.0, warrantyMonths = 12)
            com.swamendu.cckhata.data.Master.addModel(db, "REDMI", "mobile", "NOTE 15", hsn = "8517", gstRate = 18.0, warrantyMonths = 12)
            com.swamendu.cckhata.data.Master.addModel(db, "VIVO", "mobile", "Y28", hsn = "8517", gstRate = 18.0, warrantyMonths = 12)
            com.swamendu.cckhata.data.Master.addModel(db, "BOAT", "accessories", "SCREEN GUARD", hsn = "3926", gstRate = 18.0,
                warrantyMonths = 0, serialised = false)
        }
    }
}

// ---------------------------------------------------------------- rules wired in

data class SectionRow(val section: String, val bills: Int, val total: Double)
data class SeriesRow(val series: String, val first: String, val last: String, val total: Int, val cancelled: Int)
data class CustomerRow(val name: String, val phone: String, val lastMs: Long, val bills: Int)

private const val BILLS_IN = "FROM bills WHERE ms >= ? AND ms < ? AND IFNULL(quote,0)=0 AND IFNULL(cancelled,0)=0"

/** Cash taken in the range, for the section 186 guard. */
fun cashInRange(db: Db, fromMs: Long, toMs: Long): Double =
    db.query("SELECT IFNULL(SUM(IFNULL(cash,0)),0)/100.0 AS v " + BILLS_IN, fromMs, toMs)
        .firstOrNull().let { (it?.get("v") as? Number)?.toDouble() ?: 0.0 }

fun gstrSections(db: Db, fromMs: Long, toMs: Long): List<SectionRow> {
    val rows = db.query(
        // the invoice value is taxable plus tax, not the total after a trade-in
        "SELECT IFNULL(bgst,'') AS g, (IFNULL(taxable,0)+IFNULL(cgst,0)+IFNULL(sgst,0)+IFNULL(igst,0))/100.0 AS t, " +
            "IFNULL(interState,0) AS i " + BILLS_IN,
        fromMs, toMs
    )
    val acc = LinkedHashMap<String, Pair<Int, Double>>()
    for (r in rows) {
        val g = r["g"] as? String ?: ""
        val t = (r["t"] as? Number)?.toDouble() ?: 0.0
        val i = ((r["i"] as? Number)?.toInt() ?: 0) != 0
        val key = com.swamendu.cckhata.domain.gstrSection(g, t, i, fromMs)
        val prev = acc[key] ?: (0 to 0.0)
        acc[key] = (prev.first + 1) to (prev.second + t)
    }
    return listOf("B2B", "B2C large", "B2C small").map { k ->
        val v = acc[k] ?: (0 to 0.0)
        SectionRow(k, v.first, v.second)
    }
}

/** GSTR-1 Table 13: the documents issued, series by series. */
fun docSeries(db: Db, fromMs: Long, toMs: Long): List<SeriesRow> {
    val rows = db.query(
        "SELECT inv, IFNULL(cancelled,0) AS c FROM bills " +
        "WHERE ms >= ? AND ms < ? AND IFNULL(quote,0)=0 AND IFNULL(inv,'') <> '' ORDER BY inv",
        fromMs, toMs
    )
    val by = LinkedHashMap<String, MutableList<Pair<String, Boolean>>>()
    for (r in rows) {
        val inv = (r["inv"] as? String ?: "").trim()
        if (inv.isEmpty()) continue
        val series = inv.substringBeforeLast('/', inv)
        by.getOrPut(series) { mutableListOf() }.add(inv to (((r["c"] as? Number)?.toInt() ?: 0) != 0))
    }
    return by.map { (series, list) ->
        val nums = list.map { it.first }.sorted()
        SeriesRow(series, nums.firstOrNull() ?: "", nums.lastOrNull() ?: "",
            list.size, list.count { it.second })
    }.sortedBy { it.series }
}

fun customers(db: Db): List<CustomerRow> =
    db.query("SELECT name, phone, IFNULL(lastMs,0) AS m, IFNULL(bills,0) AS b FROM customers ORDER BY lastMs DESC")
        .map {
            CustomerRow(
                it["name"] as? String ?: "",
                it["phone"] as? String ?: "",
                (it["m"] as? Number)?.toLong() ?: 0L,
                (it["b"] as? Number)?.toInt() ?: 0
            )
        }
