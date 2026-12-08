package com.swamendu.cckhata.pc

import com.swamendu.cckhata.data.Db
import com.swamendu.cckhata.domain.Paise
import com.swamendu.cckhata.domain.Receipt
import com.swamendu.cckhata.domain.ReceiptLine

/**
 * A reprint must come from the saved bill, never from whatever is on the form now.
 * The line items live in the same JSON the Android app writes, so they are read back from it.
 */
object Reprint {

    private val OBJ = Regex("\\{[^{}]*}")
    private val MODEL = Regex("\"model\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"")
    private val QTY = Regex("\"qty\"\\s*:\\s*([0-9.]+)")
    private val RATE = Regex("\"rate\"\\s*:\\s*([0-9.]+)")

    fun lines(json: String): List<ReceiptLine> =
        OBJ.findAll(json).mapNotNull { m ->
            val s = m.value
            val model = MODEL.find(s)?.groupValues?.get(1)?.replace("\\\"", "\"") ?: ""
            val qty = QTY.find(s)?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0
            val rate = RATE.find(s)?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0
            if (model.isBlank() && rate == 0.0) null
            else ReceiptLine(model, qty, Paise.of(rate), Paise.of(qty * rate))
        }.toList()

    fun receipt(db: Db, inv: String): Receipt? {
        val r = db.query(
            "SELECT inv, date, buyer, bphone, bgst, total, taxable, cgst, sgst, igst, paid, balance, lines, branch " +
            "FROM bills WHERE inv = ?", inv
        ).firstOrNull() ?: return null

        fun p(k: String): Paise = Paise((r[k] as? Number)?.toLong() ?: 0L)
        val outlet = db.query("SELECT name, gstin FROM branches WHERE code = ?",
            r["branch"] as? String ?: "").firstOrNull()

        val roundOff = p("total") - (p("taxable") + p("cgst") + p("sgst") + p("igst"))
        return Receipt(
            outletName = outlet?.get("name") as? String ?: "cc khata",
            gstin = outlet?.get("gstin") as? String ?: "",
            inv = r["inv"] as? String ?: inv,
            date = r["date"] as? String ?: "",
            buyer = r["buyer"] as? String ?: "",
            buyerPhone = r["bphone"] as? String ?: "",
            buyerGst = r["bgst"] as? String ?: "",
            lines = lines(r["lines"] as? String ?: "[]"),
            taxable = p("taxable"),
            cgst = p("cgst"),
            sgst = p("sgst"),
            igst = p("igst"),
            roundOff = roundOff,
            total = p("total"),
            paid = p("paid"),
            balance = p("balance")
        )
    }
}
