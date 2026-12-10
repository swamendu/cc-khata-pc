package com.swamendu.cckhata.data

import java.util.Locale

data class HsnRow(
    val hsn: String,
    val qty: Double,
    val taxablePaise: Long,
    val taxPaise: Long
)

/**
 * GSTR-1 Table 12: the HSN summary.
 *
 * Ported from `loadGstr1` in the Android app, which reads `hsn`, `qty`, `taxable` and `tax` off
 * each saved line. A bill written before the line carried an HSN falls back to the catalogue by
 * model name, and a model with no HSN is filed under "0000" - never guessed.
 */
object Gstr1Table {

    private val OBJECT = Regex("\\{[^{}]*\\}")
    private fun str(json: String, key: String): String =
        Regex("\"" + key + "\":\"((?:[^\"\\\\]|\\\\.)*)\"").find(json)?.groupValues?.get(1) ?: ""
    private fun num(json: String, key: String): Double =
        Regex("\"" + key + "\":(-?[0-9.]+)").find(json)?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0

    fun table12(db: Db, fromMs: Long, toMs: Long): List<HsnRow> {
        val catalogue = Master.models(db).associate { it.name.trim().uppercase() to it.hsn }
        val acc = HashMap<String, Triple<Double, Long, Long>>()

        db.query(
            """SELECT lines FROM bills WHERE ms >= ? AND ms < ? AND IFNULL(quote,0)=0 AND IFNULL(cancelled,0)=0""",
            fromMs, toMs
        ).forEach { r ->
            val json = r["lines"] as? String ?: ""
            OBJECT.findAll(json).forEach { m ->
                val o = m.value
                val qty = num(o, "qty").takeIf { it > 0 } ?: 1.0
                val rate = num(o, "rate")
                val disc = num(o, "discount")
                val gst = num(o, "gstRate").takeIf { it > 0 } ?: 18.0
                val gross = qty * rate * (1.0 - disc / 100.0)
                if (gross <= 0.0) return@forEach
                val taxable = gross / (1.0 + gst / 100.0)
                val tax = gross - taxable
                val model = str(o, "model").trim().uppercase()
                val hsn = str(o, "hsn").ifBlank { catalogue[model] ?: "" }.ifBlank { "0000" }
                val prev = acc[hsn] ?: Triple(0.0, 0L, 0L)
                acc[hsn] = Triple(prev.first + qty,
                    prev.second + Math.round(taxable * 100),
                    prev.third + Math.round(tax * 100))
            }
        }
        return acc.map { (hsn, v) -> HsnRow(hsn, v.first, v.second, v.third) }
            .sortedByDescending { it.taxablePaise }
    }

    /** Documents cancelled in the period - GSTR-1 Table 13 wants them counted, not netted. */
    fun cancelledCount(db: Db, fromMs: Long, toMs: Long): Int =
        (db.query(
            """SELECT COUNT(*) AS n FROM bills WHERE ms >= ? AND ms < ? AND IFNULL(quote,0)=0
               AND IFNULL(cancelled,0)<>0""", fromMs, toMs
        ).firstOrNull()?.get("n") as? Number)?.toInt() ?: 0

    /** The GSTR-1 figures as CSV, one row per bill, ready to key into the portal. */
    fun exportCsv(db: Db, fromMs: Long, toMs: Long): String {
        val sb = StringBuilder("GSTIN,Invoice,Date,Buyer,Section,Taxable,CGST,SGST,IGST,Total,Cancelled\n")
        // the month's own totals, so the net line at the foot can be worked out here
        var sumTaxable = 0L; var sumCgst = 0L; var sumSgst = 0L; var sumIgst = 0L
        db.query(
            """SELECT IFNULL(bgst,'') AS g, IFNULL(inv,'') AS inv, IFNULL(date,'') AS d, IFNULL(buyer,'') AS b,
                      IFNULL(taxable,0) AS tx, IFNULL(cgst,0) AS c, IFNULL(sgst,0) AS s, IFNULL(igst,0) AS i,
                      IFNULL(total,0) AS t, IFNULL(interState,0) AS isx, IFNULL(cancelled,0) AS cx
               FROM bills WHERE ms >= ? AND ms < ? AND IFNULL(quote,0)=0 ORDER BY ms""",
            fromMs, toMs
        ).forEach { r ->
            fun p(k: String) = String.format(Locale.ENGLISH, "%.2f", ((r[k] as? Number)?.toLong() ?: 0L) / 100.0)
            fun t(k: String) = (r[k] as? String ?: "").replace(",", " ")
            val cancelled = ((r["cx"] as? Number)?.toInt() ?: 0) != 0
            // the invoice value is what was supplied: taxable plus tax, before any trade-in
            val invoiceValue = listOf("tx", "c", "s", "i").sumOf { (r[it] as? Number)?.toLong() ?: 0L } / 100.0
            val section = if (cancelled) "cancelled" else com.swamendu.cckhata.domain.gstrSection(
                t("g"), invoiceValue, ((r["isx"] as? Number)?.toInt() ?: 0) != 0, fromMs
            )
            if (!cancelled) {
                sumTaxable += (r["tx"] as? Number)?.toLong() ?: 0L
                sumCgst += (r["c"] as? Number)?.toLong() ?: 0L
                sumSgst += (r["s"] as? Number)?.toLong() ?: 0L
                sumIgst += (r["i"] as? Number)?.toLong() ?: 0L
            }
            sb.append(listOf(
                t("g"), t("inv"), t("d"), t("b"), section,
                p("tx"), p("c"), p("s"), p("i"), p("t"), if (cancelled) "yes" else "no"
            ).joinToString(",")).append("\n")
        }
        // Table 9B: credit notes issued in this month, whatever month their bills were in
        val notes = CreditNotes.list(db, fromMs, toMs)
        for (n in notes) {
            fun r(p: Long) = String.format(Locale.ENGLISH, "%.2f", p / 100.0)
            sb.append(listOf("", n.cnNo, n.date, n.billInv, "Credit note",
                r(-n.taxablePaise), r(-n.cgstPaise), r(-n.sgstPaise), r(-n.igstPaise),
                r(-n.totalPaise), "no").joinToString(",")).append("\n")
        }
        if (notes.isNotEmpty()) {
            fun r(p: Long) = String.format(Locale.ENGLISH, "%.2f", p / 100.0)
            val netTaxable = sumTaxable - notes.sumOf { it.taxablePaise }
            val netCgst = sumCgst - notes.sumOf { it.cgstPaise }
            val netSgst = sumSgst - notes.sumOf { it.sgstPaise }
            val netIgst = sumIgst - notes.sumOf { it.igstPaise }
            sb.append(listOf("", "NET", "", "", "After credit notes",
                r(netTaxable), r(netCgst), r(netSgst), r(netIgst),
                r(netTaxable + netCgst + netSgst + netIgst), "no")
                .joinToString(",")).append("\n")
        }
        return sb.toString()
    }
}
