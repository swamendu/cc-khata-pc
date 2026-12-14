package com.swamendu.cckhata.data

import com.swamendu.cckhata.domain.Paise
import com.swamendu.cckhata.domain.identFor
import com.swamendu.cckhata.domain.Ident

data class GrnLine(
    val model: String = "",
    val qty: Double = 1.0,
    val costRupees: Double = 0.0,
    val gstRate: Double = 18.0,
    val category: String = "mobile",
    val hsn: String = "",
    val variant: String = "",
    /** The price printed on the box. Not a cost and never posted to the books - it is what the
     *  shop will ask, and the Stock screen's MRP column read 0.00 on every unit without it. */
    val mrpRupees: Double = 0.0,
    /** IMEIs or serials, separated by newline, comma or space. One per unit. */
    val serials: String = ""
)

data class GrnDraft(
    val distributor: String = "",
    val invoiceNo: String = "",
    val date: String = Billing.today(),
    val branch: String = "",
    val brand: String = "",
    val creditDays: Int = 0,
    val lines: List<GrnLine> = emptyList()
)

data class GrnResult(val id: Long, val units: Int, val totalPaise: Long)

/**
 * A goods receipt: what a distributor actually delivered, in one document.
 * The serials are the point - one IMEI per unit, or the shop cannot bill what it just bought.
 */
object Purchase {

    fun serialList(text: String): List<String> =
        text.replace(",", " ").replace("\n", " ").replace("\t", " ")
            .split(" ").map { it.trim() }.filter { it.isNotBlank() }

    fun receive(db: Db, draft: GrnDraft): GrnResult {
        require(draft.distributor.isNotBlank()) { "the distributor is needed" }
        require(draft.invoiceNo.isNotBlank()) { "the invoice number is needed" }
        require(draft.lines.isNotEmpty()) { "a receipt with no lines is not a receipt" }
        require(draft.branch.isNotBlank()) { "the outlet is needed" }

        // check everything before writing anything: a half-received GRN is worse than none
        var totalPaise = 0L
        var taxablePaise = 0L
        var gstPaise = 0L
        var unitCount = 0
        val prepared = draft.lines.map { l ->
            require(l.model.isNotBlank()) { "every line needs a model" }
            require(l.qty > 0) { l.model + ": quantity must be more than zero" }
            val serials = serialList(l.serials)
            if (identFor(l.category) != Ident.NONE) {
                require(serials.isNotEmpty()) { l.model + ": serials are needed for " + l.category }
                require(serials.size.toDouble() == l.qty) {
                    l.model + ": " + serials.size + " serials for a quantity of " + l.qty
                }
                val dup = serials.groupBy { it.lowercase() }.filter { it.value.size > 1 }
                require(dup.isEmpty()) { l.model + ": the same serial appears twice" }
            }
            val lineTotal = Math.round(l.costRupees * 100) * l.qty.toLong()
            totalPaise += lineTotal
            // the cost typed is what the shop paid, tax included: split it, per line, at the line's
            // own rate. A challan of 11,800 at 18% is 10,000 of goods and 1,800 of input credit.
            val rate = l.gstRate.coerceIn(0.0, 100.0)
            val lineTaxable = if (rate <= 0.0) lineTotal
                else Math.round(lineTotal * 100.0 / (100.0 + rate))
            taxablePaise += lineTaxable
            gstPaise += (lineTotal - lineTaxable)
            unitCount += if (identFor(l.category) != Ident.NONE) serials.size else l.qty.toInt()
            Triple(l, serials, lineTotal)
        }

        return db.tx {
            val id = db.update(
                """INSERT INTO grn(no, distributor, brand, date, docType, paperTotal, taxable, gst, total,
                   creditDays, status, branch, createdAt, createdMs)
                   VALUES(?,?,?,?,'INVOICE',?,?,?,?,?,'OPEN',?,?,?)""",
                draft.invoiceNo.trim(), draft.distributor.trim(), draft.brand, draft.date,
                totalPaise, taxablePaise, gstPaise, totalPaise, draft.creditDays, draft.branch, Billing.today(),
                System.currentTimeMillis()
            )
            val grnId = (db.query("SELECT last_insert_rowid() AS id").firstOrNull()?.get("id") as? Number)?.toLong() ?: 0L

            for ((l, serials, lineTotal) in prepared) {
                db.update(
                    """INSERT INTO grn_lines(grnId, sku, model, variant, category, hsn, gstRate, units,
                       price, taxable, identType) VALUES(?,?,?,?,?,?,?,?,?,?,?)""",
                    grnId, l.model, l.model, l.variant, l.category, l.hsn, l.gstRate, l.qty,
                    Math.round(l.costRupees * 100), lineTotal, identFor(l.category).name
                )
                if (identFor(l.category) == Ident.NONE) {
                    // not serialised: one row carrying the quantity
                    // not serialised: one row carrying the quantity, or five screen guards would
                    // be recorded as one
                    db.update(
                        "INSERT INTO units(sku, serial1, cost, dateIn, status, billMs, branch, mrp, qty) VALUES(?,?,?,?,'IN_STOCK',0,?,?,?)",
                        l.model, "", Math.round(l.costRupees * 100), draft.date, draft.branch,
                        Math.round(l.mrpRupees * 100), l.qty.toInt()
                    )
                } else {
                    for (s in serials) {
                        db.update(
                            "INSERT INTO units(sku, serial1, cost, dateIn, status, billMs, branch, mrp) VALUES(?,?,?,?,'IN_STOCK',0,?,?)",
                            l.model, s, Math.round(l.costRupees * 100), draft.date, draft.branch,
                            Math.round(l.mrpRupees * 100)
                        )
                    }
                }
            }
            GrnResult(grnId, unitCount, totalPaise)
        }
    }

    fun recent(db: Db, limit: Int = 50): List<Map<String, Any?>> =
        db.query("SELECT id, no, distributor, date, total, branch, status FROM grn ORDER BY id DESC LIMIT ?", limit)

    fun totalPaise(r: Map<String, Any?>): Paise = Paise((r["total"] as? Number)?.toLong() ?: 0L)
}
