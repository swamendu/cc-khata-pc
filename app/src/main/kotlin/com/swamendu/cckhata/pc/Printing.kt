package com.swamendu.cckhata.pc

import com.swamendu.cckhata.data.NewBill
import com.swamendu.cckhata.data.NewBillLine
import com.swamendu.cckhata.domain.BillTotalsPaise
import java.awt.Desktop
import java.io.File

/**
 * The printed bill. It is built as HTML and handed to the operating system's print dialog,
 * which works with any printer the shop already has - a thermal 80mm roll or an A4 laser.
 * ESC/POS direct-to-printer is PP-2.3; this stage proves the document, not the transport.
 */
object Printing {

    fun billHtml(
        inv: String,
        date: String,
        outletName: String,
        outletGstin: String,
        bill: NewBill,
        totals: BillTotalsPaise
    ): String {
        val rows = bill.lines.filter { it.model.isNotBlank() || it.rate > 0 }.joinToString("") { l ->
            val amount = l.qty * l.rate
            "<tr><td>" + esc(l.model) + "</td><td class='r'>" + num(l.qty) +
            "</td><td class='r'>" + money(amount) + "</td><td class='r'>" +
            num(l.gstRate) + "%</td></tr>"
        }
        val inter = totals.interState
        val taxBlock = if (inter) {
            row("IGST", totals.igst)
        } else {
            row("CGST", totals.cgst) + row("SGST", totals.sgst)
        }
        return """
<!doctype html><html><head><meta charset="utf-8"><title>$inv</title>
<style>
  @page { size: 80mm auto; margin: 4mm; }
  body { font-family: "Segoe UI", Arial, sans-serif; font-size: 11px; color:#111; width: 72mm; }
  h1 { font-size: 15px; margin: 0 0 2px 0; text-align:center; }
  .muted { color:#555; font-size:10px; text-align:center; }
  table { width:100%; border-collapse: collapse; margin-top:6px; }
  td, th { padding: 2px 0; font-size: 10px; }
  th { border-bottom: 1px solid #999; text-align:left; }
  .r { text-align:right; }
  .tot td { padding-top: 2px; }
  .grand { font-weight:bold; font-size:12px; border-top:1px solid #333; }
  .box { border:1px dashed #999; padding:4px; margin-top:6px; font-size:10px; }
</style></head><body onload="window.print()">
  <h1>$outletName</h1>
  <div class="muted">${esc(outletGstin)}</div>
  <div class="muted">TAX INVOICE</div>
  <div class="box">
    <div><b>$inv</b></div>
    <div>Date: $date</div>
    <div>Buyer: ${esc(bill.buyerName.ifBlank { "Walk-in customer" })}</div>
    ${if (bill.buyerAddr1.isNotBlank()) "<div>" + esc(bill.buyerAddr1) + "</div>" else ""}
    ${if (bill.buyerAddr2.isNotBlank()) "<div>" + esc(bill.buyerAddr2) + "</div>" else ""}
    ${if (bill.buyerLandmark.isNotBlank()) "<div>Near " + esc(bill.buyerLandmark) + "</div>" else ""}
    ${if (bill.buyerPin.isNotBlank() || bill.buyerState.isNotBlank())
        "<div>" + esc(bill.buyerPin) + " " + esc(com.swamendu.cckhata.domain.stateName(bill.buyerState)) + "</div>" else ""}
    ${if (bill.buyerPhone.isNotBlank()) "<div>Phone: " + esc(bill.buyerPhone) + "</div>" else ""}
    ${if (bill.buyerGst.isNotBlank()) "<div>GSTIN: " + esc(bill.buyerGst) + "</div>" else ""}
  </div>
  <table>
    <tr><th>Item</th><th class="r">Qty</th><th class="r">Amount</th><th class="r">GST</th></tr>
    $rows
  </table>
  <table class="tot">
    ${row("Taxable", totals.taxable)}
    $taxBlock
    ${if (totals.roundOff.value != 0L) row("Round off", totals.roundOff) else ""}
    ${row("Total", totals.grand, grand = true)}
    ${if (bill.exchange > 0) row("Exchange", com.swamendu.cckhata.domain.Paise.ofRupees(-bill.exchange.toLong())) else ""}
    ${if (totals.paid.value != 0L) row("Paid", totals.paid) else ""}
    ${if (totals.balance.value != 0L) row("Balance", totals.balance) else ""}
  </table>
  <div class="muted" style="margin-top:8px">Thank you. Goods once sold are not taken back.</div>
</body></html>
""".trimIndent()
    }

    private fun row(label: String, amount: com.swamendu.cckhata.domain.Paise, grand: Boolean = false): String =
        "<tr class='" + (if (grand) "grand" else "") + "'><td>" + label +
        "</td><td class='r'>" + amount.format() + "</td></tr>"

    private fun money(v: Double) = com.swamendu.cckhata.domain.Paise.of(v).format()

    private fun num(v: Double): String =
        if (v == Math.floor(v)) v.toLong().toString() else String.format(java.util.Locale.ENGLISH, "%.2f", v)

    private fun esc(s: String): String =
        s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    /** Writes the bill to a temp file and opens it, which brings up the system print dialog. */
    fun open(html: String, inv: String): File {
        val safe = inv.replace("/", "-")
        val f = File(System.getProperty("java.io.tmpdir"), "cckhata-" + safe + ".html")
        f.writeText(html, Charsets.UTF_8)
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(f.toURI())
            }
        } catch (e: Exception) {
            // the file is on disk either way; the screen shows the path
        }
        return f
    }
}
