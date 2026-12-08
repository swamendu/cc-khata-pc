package com.swamendu.cckhata.domain

import java.io.ByteArrayOutputStream

data class ReceiptLine(
    val name: String,
    val qty: Double,
    val rate: Paise,
    val amount: Paise
)

data class Receipt(
    val outletName: String,
    val gstin: String,
    val inv: String,
    val date: String,
    val buyer: String,
    val buyerPhone: String,
    val buyerGst: String,
    val lines: List<ReceiptLine>,
    val taxable: Paise,
    val cgst: Paise,
    val sgst: Paise,
    val igst: Paise,
    val roundOff: Paise,
    val total: Paise,
    val paid: Paise,
    val balance: Paise,
    val footer: String = "Thank you. Goods once sold are not taken back."
)

/**
 * The bytes a thermal printer understands.
 *
 * This is a pure function so it can be checked without a printer: the command stream is asserted
 * byte by byte in the tests. What cannot be checked here is how it looks on paper, and that is
 * what a real machine is for.
 */
object EscPos {

    const val W80 = 48
    const val W58 = 32

    private const val ESC = 0x1B
    private const val GS = 0x1D

    fun receipt(r: Receipt, width: Int = W80): ByteArray {
        val out = ByteArrayOutputStream()
        fun b(vararg v: Int) { v.forEach { out.write(it) } }
        fun text(s: String) { out.write(s.toByteArray(Charsets.US_ASCII)) }
        fun ln(s: String = "") { text(s); b(0x0A) }

        b(ESC, 0x40)                    // initialise
        b(ESC, 0x61, 0x01)              // centre
        b(ESC, 0x45, 0x01)              // bold on
        ln(fit(r.outletName, width))
        b(ESC, 0x45, 0x00)              // bold off
        if (r.gstin.isNotBlank()) ln(fit("GSTIN " + r.gstin, width))
        ln("TAX INVOICE")
        b(ESC, 0x61, 0x00)              // left
        ln("-".repeat(width))
        ln(fit(r.inv, width))
        ln(fit("Date " + r.date, width))
        ln(fit("Buyer " + r.buyer.ifBlank { "Walk-in customer" }, width))
        if (r.buyerPhone.isNotBlank()) ln(fit("Phone " + r.buyerPhone, width))
        if (r.buyerGst.isNotBlank()) ln(fit("GSTIN " + r.buyerGst, width))
        ln("-".repeat(width))

        for (l in r.lines) {
            ln(fit(l.name, width))
            ln(twoCol("  " + qtyText(l.qty) + " x " + l.rate.format(), l.amount.format(), width))
        }

        ln("-".repeat(width))
        ln(twoCol("Taxable", r.taxable.format(), width))
        if (r.igst.value != 0L) {
            ln(twoCol("IGST", r.igst.format(), width))
        } else {
            ln(twoCol("CGST", r.cgst.format(), width))
            ln(twoCol("SGST", r.sgst.format(), width))
        }
        if (r.roundOff.value != 0L) ln(twoCol("Round off", r.roundOff.format(), width))
        b(ESC, 0x45, 0x01)
        ln(twoCol("TOTAL", r.total.format(), width))
        b(ESC, 0x45, 0x00)
        if (r.paid.value != 0L) ln(twoCol("Paid", r.paid.format(), width))
        if (r.balance.value != 0L) ln(twoCol("Balance", r.balance.format(), width))

        b(ESC, 0x61, 0x01)
        ln("")
        ln(fit(r.footer, width))
        ln("")
        b(ESC, 0x64, 0x03)              // feed three lines
        b(GS, 0x56, 0x00)               // full cut
        return out.toByteArray()
    }

    /** Pad a left label and a right amount to exactly [width] characters. */
    fun twoCol(left: String, right: String, width: Int): String {
        val l = if (left.length + right.length + 1 > width) left.take(width - right.length - 1) else left
        val pad = width - l.length - right.length
        return l + " ".repeat(maxOf(1, pad)) + right
    }

    fun fit(s: String, width: Int): String =
        if (s.length <= width) s else s.take(width - 1) + "\u2026"

    private fun qtyText(q: Double): String =
        if (q == Math.floor(q)) q.toLong().toString() else String.format(java.util.Locale.ENGLISH, "%.2f", q)
}
