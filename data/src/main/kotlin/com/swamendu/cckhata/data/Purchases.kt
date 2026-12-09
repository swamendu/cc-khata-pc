package com.swamendu.cckhata.data

import com.swamendu.cckhata.domain.Ident
import com.swamendu.cckhata.domain.identFor

data class PurchaseLineDraft(
    val model: String = "",
    val brand: String = "",
    val category: String = "mobile",
    val hsn: String = "",
    val qty: Int = 1,
    val costRupees: Double = 0.0,
    val gstRate: Double = 18.0,
    val serials: String = ""
)

data class PurchaseDraft(
    val distributor: String = "",
    val invoiceNo: String = "",
    val date: String = "",
    val branch: String = "S01",
    val creditDays: Int = 0,
    val note: String = "",
    val lines: List<PurchaseLineDraft> = emptyList()
)

data class PurchaseRow(
    val ms: Long, val distributor: String, val invoiceNo: String, val date: String,
    val taxablePaise: Long, val gstPaise: Long, val totalPaise: Long, val note: String
)

/**
 * Stock bought without a delivery challan, ported from `savePurchase`.
 *
 * A shop buys a phone off another dealer, or picks up accessories from a wholesaler with only a
 * bill. There is no GRN to receive against, but the goods are on the shelf and the money is owed,
 * so the purchase is recorded and the units are posted exactly as a receipt would post them.
 */
object Purchases {

    fun save(db: Db, p: PurchaseDraft, now: Long = System.currentTimeMillis()): Long {
        require(p.distributor.isNotBlank()) { "say who the stock was bought from" }
        require(p.lines.isNotEmpty()) { "a purchase needs at least one line" }
        p.lines.forEach { l ->
            require(l.model.isNotBlank()) { "a line needs a model" }
            require(l.qty > 0) { l.model + ": quantity must be more than zero" }
        }

        var taxable = 0L
        var gst = 0L
        val prepared = p.lines.map { l ->
            val serials = l.serials.split("\n", ",", " ").map { it.trim() }.filter { it.isNotBlank() }.distinct()
            if (identFor(l.category) != Ident.NONE) {
                require(serials.size == l.qty) {
                    l.model + ": " + l.qty + " unit(s) need " + l.qty + " serial(s), found " + serials.size
                }
            }
            // the cost is what was paid, GST included, so the split comes out of it
            val gross = Math.round(l.costRupees * 100) * l.qty
            val base = Math.round(gross / (1.0 + l.gstRate.coerceIn(0.0, 100.0) / 100.0))
            taxable += base
            gst += gross - base
            Triple(l, serials, gross)
        }
        val total = taxable + gst

        return db.tx {
            val ms = maxOf(now, ((db.query("SELECT IFNULL(MAX(ms),0) AS m FROM purchases")
                .firstOrNull()?.get("m") as? Number)?.toLong() ?: 0L) + 1)
            db.update(
                """INSERT OR REPLACE INTO purchases(ms, distributor, invoiceNo, date, branch, taxable, gst,
                   total, creditDays, note) VALUES(?,?,?,?,?,?,?,?,?,?)""",
                ms, p.distributor.trim(), p.invoiceNo.trim(),
                p.date.ifBlank { Billing.today(ms) }, p.branch, taxable, gst, total,
                p.creditDays, p.note.trim()
            )
            db.update("DELETE FROM purchase_lines WHERE ms = ?", ms)
            for ((l, serials, gross) in prepared) {
                db.update(
                    """INSERT INTO purchase_lines(ms, model, brand, category, hsn, qty, cost, gstRate, serials)
                       VALUES(?,?,?,?,?,?,?,?,?)""",
                    ms, l.model.trim(), l.brand.trim(), l.category, l.hsn.trim(), l.qty,
                    Math.round(l.costRupees * 100), l.gstRate, serials.joinToString("\n")
                )
                // the goods go on the shelf, exactly as a receipt would post them
                if (identFor(l.category) == Ident.NONE) {
                    db.update(
                        "INSERT INTO units(sku, serial1, cost, dateIn, status, billMs, branch, mrp, qty) VALUES(?,'',?,?,'IN_STOCK',0,?,0,?)",
                        l.model.trim(), Math.round(l.costRupees * 100), Billing.today(ms), p.branch, l.qty
                    )
                } else {
                    for (s in serials) {
                        val dup = db.query("SELECT id FROM units WHERE serial1 = ?", s)
                        require(dup.isEmpty()) { l.model + ": serial " + s + " is already in stock" }
                        db.update(
                            "INSERT INTO units(sku, serial1, cost, dateIn, status, billMs, branch, mrp) VALUES(?,?,?,?,'IN_STOCK',0,?,0)",
                            l.model.trim(), s, Math.round(l.costRupees * 100), Billing.today(ms), p.branch
                        )
                    }
                }
            }
            ms
        }
    }

    fun recent(db: Db, limit: Int = 100): List<PurchaseRow> =
        db.query(
            """SELECT ms, distributor, invoiceNo, date, taxable, gst, total, note FROM purchases
               ORDER BY ms DESC LIMIT ?""", limit
        ).map {
            PurchaseRow(
                ms = (it["ms"] as? Number)?.toLong() ?: 0L,
                distributor = it["distributor"] as? String ?: "",
                invoiceNo = it["invoiceNo"] as? String ?: "",
                date = it["date"] as? String ?: "",
                taxablePaise = (it["taxable"] as? Number)?.toLong() ?: 0L,
                gstPaise = (it["gst"] as? Number)?.toLong() ?: 0L,
                totalPaise = (it["total"] as? Number)?.toLong() ?: 0L,
                note = it["note"] as? String ?: ""
            )
        }

    fun lines(db: Db, ms: Long): List<PurchaseLineDraft> =
        db.query(
            """SELECT model, brand, category, hsn, qty, cost, gstRate, serials FROM purchase_lines
               WHERE ms = ? ORDER BY rowid""", ms
        ).map {
            PurchaseLineDraft(
                model = it["model"] as? String ?: "",
                brand = it["brand"] as? String ?: "",
                category = it["category"] as? String ?: "",
                hsn = it["hsn"] as? String ?: "",
                qty = (it["qty"] as? Number)?.toInt() ?: 0,
                costRupees = ((it["cost"] as? Number)?.toLong() ?: 0L) / 100.0,
                gstRate = (it["gstRate"] as? Number)?.toDouble() ?: 18.0,
                serials = it["serials"] as? String ?: ""
            )
        }
}
