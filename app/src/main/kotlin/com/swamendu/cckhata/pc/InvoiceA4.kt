package com.swamendu.cckhata.pc

import com.swamendu.cckhata.data.BillDetail
import com.swamendu.cckhata.data.Pincodes
import com.swamendu.cckhata.data.Shop
import com.swamendu.cckhata.domain.Paise
import com.swamendu.cckhata.domain.amountInWords
import com.swamendu.cckhata.domain.creditNoteDeadline
import com.swamendu.cckhata.domain.stateName
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The A4 tax invoice, laid out the way the Android app draws it in `createPdf`.
 *
 * Seller cell on the left, the number and date on the right, the buyer underneath, then the
 * seven-column table with the HSN and the serial under each description, the totals stack rising
 * from a fixed line, the amount in words, the correction deadline, the bank details and the
 * declaration.
 */
object InvoiceA4 {

    private fun esc(s: String): String =
        s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    /** The finance strip: who lent, how much, how long, and what is paid each month. */
    /**
     * The UPI code, so the customer can pay by scanning the bill itself.
     *
     * A shop that has not set a UPI id gets nothing - a blank code on a tax invoice is worse than
     * no code. The amount is the bill's own total, to the paisa.
     */
    private fun payBlock(d: BillDetail, shop: Shop): String {
        if (shop.upi.isBlank()) return ""
        if (d.cancelled) return ""
        val link = Qr.upiLink(shop.upi, shop.name, d.totalPaise / 100.0, "Bill " + d.inv)
        val png = Qr.pngDataUri(link, 200)
        return "<div style='margin-top:8px;display:flex;align-items:center;gap:8px'>" +
            "<img alt='UPI payment code' src='" + png + "' style='width:84px;height:84px'/>" +
            "<div style='font-size:9px'><b>Pay by UPI</b><br>" + esc(shop.upi) +
            "<br>Scan with any UPI app<br>Amount &#8377; " + money(d.totalPaise) + "</div></div>"
    }

    private fun financeBlock(d: BillDetail): String {
        val f = d.finance.split("|")
        if (f.size >= 6 && f[0] == "FINANCE") {
            val months = f[2]
            val emi = f[3].toDoubleOrNull() ?: 0.0
            val total = emi * (months.toIntOrNull() ?: 0)
            return "<div style='margin-top:3px'><b>Finance: " + esc(f[1]) + "</b></div>" +
                "<div>Disbursement \u20B9 " + esc(f[4]) + " &middot; " + esc(months) + " months &middot; EMI \u20B9 " +
                money(emi) + " x " + esc(months) + " = \u20B9 " + money(total) + "</div>" +
                (if (f[5].isNotBlank()) "<div>Loan / App ID: " + esc(f[5]) + "</div>" else "")
        }
        return if (d.finance.isNotBlank()) "<div>Finance: " + esc(d.finance) + "</div>" else ""
    }

    private fun money(p: Long): String = String.format(Locale.ENGLISH, "%.2f", p / 100.0)

    private fun money(v: Double): String = String.format(Locale.ENGLISH, "%.2f", v)

    private fun qtyText(q: Double): String =
        if (q == Math.floor(q)) q.toLong().toString() else String.format(Locale.ENGLISH, "%.2f", q)

    private fun day(ms: Long): String =
        SimpleDateFormat("dd-MMM-yyyy", Locale.ENGLISH).format(Date(ms))

    // The paper decides for itself: a bill row that is a quotation prints as a QUOTATION even if
    // the caller forgets to say so. A quotation that looks like a tax invoice is not a small
    // mistake - it is a document a customer could hand to a GST officer.
    fun render(d: BillDetail, shop: Shop, quotation: Boolean = d.quote, paper: String = "A4",
               showQr: Boolean = false, ledger: Boolean = false, modern: Boolean = false): String {
        val a5 = paper.equals("A5", true)
        val sellerState = shop.state.ifBlank { com.swamendu.cckhata.domain.stateFromGstin(shop.gstin) ?: "" }
        val sellerDistrict = Pincodes.district(shop.pincode)
        val buyerDistrict = Pincodes.district(d.pin)

        val seller = buildList {
            if (shop.address.isNotBlank()) add(esc(shop.address))
            if (shop.address2.isNotBlank()) add(esc(shop.address2))
            if (shop.landmark.isNotBlank()) add("Landmark: " + esc(shop.landmark))
            if (shop.pincode.isNotBlank()) add("Pincode: " + esc(shop.pincode))
            if (sellerDistrict.isNotBlank()) add("District: " + esc(sellerDistrict))
            if (sellerState.isNotBlank()) add("State: " + esc(stateName(sellerState)) + " (" + esc(sellerState) + ")")
            if (shop.phone.isNotBlank()) add("Ph: " + esc(shop.phone))
            if (shop.email.isNotBlank()) add(esc(shop.email))
            if (shop.gstin.isNotBlank()) add("GSTIN: " + esc(shop.gstin))
        }.joinToString("<br>")

        val buyer = buildList {
            if (d.addr1.isNotBlank()) add(esc(d.addr1))
            if (d.addr2.isNotBlank() && !d.addr2.equals(d.addr1, true)) add(esc(d.addr2))
            if (d.landmark.isNotBlank()) add("Landmark: " + esc(d.landmark))
            if (d.pin.isNotBlank()) add("Pincode: " + esc(d.pin))
            if (buyerDistrict.isNotBlank()) add("District: " + esc(buyerDistrict))
            if (d.state.isNotBlank()) add("State: " + esc(stateName(d.state)) + " (" + esc(d.state) + ")")
            if (d.phone.isNotBlank()) add("Ph: " + esc(d.phone))
            if (d.gstin.isNotBlank()) add("GSTIN: " + esc(d.gstin))
            if (d.state.isNotBlank()) add("Place of Supply: " + esc(d.state) + " - " + esc(stateName(d.state)))
        }.joinToString("<br>")

        val rows = d.lines.withIndex().joinToString("") { (i, l) ->
            val disc = if (l.discount > 0.004) {
                "<div class='sub'>Disc " + qtyText(l.discount) + "%  -" +
                    money(Math.round(l.qty * l.ratePaise * l.discount / 100.0)) + "</div>"
            } else ""
            val ser = if (l.serial.isNotBlank()) "<div class='sub'>SR/IMEI: " + esc(l.serial) + "</div>" else ""
            "<tr><td class='c'>" + (i + 1) + "</td>" +
                "<td><b>" + esc(l.model) + "</b>" + ser + disc + "</td>" +
                "<td class='c'>" + esc(l.hsn) + "</td>" +
                "<td class='c'>" + qtyText(l.qty) + "</td>" +
                "<td class='r'>" + money(l.ratePaise) + "</td>" +
                "<td class='c'>pcs</td>" +
                "<td class='r'>" + money(l.amountPaise) + "</td></tr>"
        }
        // Template 2 only. A two-line bill leaves two thirds of the sheet unframed; ruled rows make
        // that read as an unused ledger rather than a failure. Template 1 is untouched.
        val ledgerRows = if (!ledger) "" else (d.lines.size until 9).joinToString("") {
            "<tr class='rule'><td>&nbsp;</td><td></td><td></td><td></td><td></td><td></td><td></td></tr>"
        }

        val gross = d.lines.sumOf { Math.round(it.qty * it.ratePaise) }
        val discount = gross - d.taxablePaise - (d.cgstPaise + d.sgstPaise + d.igstPaise)
        val taxRows = if (d.interState) {
            "<tr><td>IGST</td><td class='r'>" + money(d.igstPaise) + "</td></tr>"
        } else {
            "<tr><td>CGST</td><td class='r'>" + money(d.cgstPaise) + "</td></tr>" +
                "<tr><td>SGST</td><td class='r'>" + money(d.sgstPaise) + "</td></tr>"
        }
        val paidParts = buildList {
            if (d.cashPaise > 0) add("Cash " + money(d.cashPaise))
            if (d.upiPaise > 0) add("UPI " + money(d.upiPaise))
            if (d.cardPaise > 0) add("Card " + money(d.cardPaise))
        }
        val deadline = day(creditNoteDeadline(d.ms))

        return """
<!doctype html><html><head><meta charset="utf-8"><title>${esc(d.inv)}</title>
<style>
  @page {
    size: ${if (a5) "A5" else "A4"}; margin: ${if (a5) "6mm 6mm 11mm 6mm" else "7mm 7mm 7mm 7mm"};
    @bottom-right { content: "Page " counter(page) " of " counter(pages); font-size: 7.5pt; }
  }
  * { box-sizing: border-box; }
  ${if (modern) """
  .sheet { border: 0 !important; }
  .title { border-bottom: 2px solid #4A3B8C !important; color: #4A3B8C !important;
           text-align: left !important; padding-left: 0 !important; letter-spacing: 1px; }
  .head, .head td, .buyer-row, table.items, table.items th, table.items td, .tot, .tot td {
    border-color: #D9D6E8 !important; }
  .head td, table.items th { border-left: 0 !important; border-right: 0 !important; }
  table.items th { border-bottom: 1.5px solid #4A3B8C !important; font-weight: 600; }
  .tot { border-left: 0 !important; border-right: 0 !important; border-top: 1px solid #D9D6E8 !important; }
  .tot tr:last-child td { font-size: 12.5pt !important; font-weight: 700; color: #4A3B8C;
                          border-top: 2px solid #4A3B8C !important; padding-top: 5px !important; }
  .foot { border-top: 1px solid #D9D6E8 !important; }
  """ else ""}
  body { font-family: "Segoe UI", Arial, sans-serif; font-size: ${if (a5) "7.2pt" else "9pt"}; color: #000; margin: 0; }
  .sheet { width: ${if (a5) "136mm" else "196mm"}; ${if (a5) "" else "min-height: 283mm; display: flex; flex-direction: column;"} border: 1px solid #000; }
  .keep { page-break-inside: avoid; break-inside: avoid; }
  .title { text-align: center; font-weight: bold; font-size: ${if (a5) "11pt" else "14pt"}; padding: ${if (a5) "2px 0" else "4px 0 3px"}; border-bottom: 1px solid #000; }
  table.head { width: 100%; border-collapse: collapse; table-layout: fixed; }
  table.head td { vertical-align: top; padding: 5px 6px; border-bottom: 1px solid #000; }
  table.head td.l { border-right: 1px solid #000; width: 62%; }
  table.head td.mid { border-right: 1px solid #000; width: 12%; }
  table.head td.val { width: 26%; }
  .name { font-weight: bold; font-size: ${if (a5) "9.5pt" else "12pt"}; }
  .buyer { font-weight: bold; font-size: ${if (a5) "9.5pt" else "12pt"}; }
  .kv { border-bottom: 1px solid #000; padding: 5px 6px; }
  .kv:last-child { border-bottom: none; }
  table.items { width: 100%; border-collapse: collapse; table-layout: fixed; }
  table.items th { border-top: 1px solid #000; border-bottom: 1px solid #000; border-right: 1px solid #000;
    padding: 3px; font-size: 9pt; }
  table.items th:last-child, table.items td:last-child { border-right: none; }
  table.items td { padding: ${if (a5) "1.5px 2px" else "3px 4px"}; border-bottom: 1px solid #ccc; vertical-align: top; font-size: ${if (a5) "7.2pt" else "9pt"}; }
  table.items td:not(:last-child) { border-right: 1px solid #000; }
  .c { text-align: center; } .r { text-align: right; }
  .sub { font-size: ${if (a5) "6.2pt" else "7.5pt"}; color: #222; }
  .mid-area { ${if (a5) "min-height: 55mm;" else "flex: 1 1 auto; min-height: 20mm;"} }
  .bottom { display: flex; border-top: 1px solid #000; }
  .bottom .left { width: 62%; padding: 5px 6px; border-right: 1px solid #000; }
  .bottom .right { width: 38%; }
  table.tot { width: 100%; border-collapse: collapse; }
  table.tot td { padding: 3px 6px; border-bottom: 1px solid #000; }
  table.tot tr:last-child td { border-bottom: none; font-weight: bold; }
  .foot { display: flex; border-top: 1px solid #000; }
  .foot .decl { width: 62%; padding: 5px 6px; border-right: 1px solid #000; font-size: 7.5pt; }
  .foot .sign { width: 38%; padding: 5px 6px; text-align: center; position: relative; min-height: 26mm; }
  .sign .for { font-weight: bold; }
  .sign .sig { position: absolute; bottom: 4px; left: 0; right: 0; }
  .tail { text-align: center; font-size: 7.5pt; padding: 3px 0; border-top: 1px solid #000; }
    tr.rule td { height: 26px; border-bottom: 0.4pt solid #d8d8d8; }
</style></head><body onload="window.print()">
<div class="sheet">
  <div class="title">${if (quotation) "QUOTATION" else "TAX INVOICE"}</div>
  ${if (d.cancelled) "<div style='color:#C62828;font-weight:bold;font-size:14px;letter-spacing:2px'>CANCELLED" +
      (if (d.cancelReason.isNotBlank()) " - " + esc(d.cancelReason) else "") + "</div>" else ""}

  <table class="head">
    <tr>
      <td class="l" rowspan="2">
        <div class="name">${esc(shop.name)}</div>
        <div>$seller</div>
      </td>
      <td class="mid">No</td><td class="val">${esc(d.inv)}</td>
    </tr>
    <tr><td class="mid">Date</td><td class="val">${esc(d.date)}</td></tr>
  </table>

  <table class="head">
    <tr>
      <td class="l" rowspan="2">
        <div class="buyer">Buyer: ${esc(d.buyer.ifBlank { "Walk-in customer" })}</div>
        <div>$buyer</div>
      </td>
      <td class="mid">Del. Note</td><td class="val"></td>
    </tr>
    <tr><td class="mid">Pay Mode</td><td class="val">${esc(if (d.cardPaise > 0) "CARD" else if (d.upiPaise > 0) "UPI" else "CASH")}</td></tr>
  </table>

  <table class="items">
    <thead>
      <tr>
        <th style="width:8%">SI</th><th style="width:37%">Desc</th><th style="width:14%">HSN</th>
        <th style="width:7%">Qty</th><th style="width:13%">Rate Incl.</th><th style="width:8%">Per</th>
        <th style="width:13%">Amt</th>
      </tr>
    </thead>
    <tbody>
    $rows
    $ledgerRows
    </tbody>
  </table>

  <div class="bottom keep">
    <div class="left">
      <div>Amount: ${esc(amountInWords(d.totalPaise / 100.0))}</div>
      <div style="margin-top:3px">Paid: &#8377; ${money(d.paidPaise)}${if (paidParts.isEmpty()) "" else " (" + paidParts.joinToString(", ") + ")"}</div>
      ${if (d.buybackPaise > 0) "<div style=\"margin-top:3px\">Less buyback (not taxable): &#8377; " + money(d.buybackPaise) + "</div>" else ""}
      <div style="margin-top:3px">Correction deadline: $deadline</div>
      ${financeBlock(d)}
      ${if (shop.bank.isNotBlank()) "<div style='margin-top:8px'><b>Bank Details:</b><br>" + esc(shop.bank) + " | " + esc(shop.ifsc) + "</div>" else ""}
      ${if (showQr) payBlock(d, shop) else ""}
    </div>
    <div class="right">
      <table class="tot">
        <tr><td>Gross Value</td><td class="r">${money(gross)}</td></tr>
        ${if (discount > 0) "<tr><td>Less Discount</td><td class='r'>-" + money(discount) + "</td></tr>" else ""}
        <tr><td>Taxable Value</td><td class="r">${money(d.taxablePaise)}</td></tr>
        $taxRows
        <tr><td>Grand Total</td><td class="r">&#8377; ${money(d.totalPaise)}</td></tr>
      </table>
    </div>
  </div>

  <div class="foot keep">
    <div class="decl">
      <div>Declaration: We declare this invoice shows the actual price of goods.</div>
      <div>Subject to ${esc(shop.jurisdiction.ifBlank { "the local" })} Jurisdiction</div>
      <div style="margin-top:4px"><b>Goods are covered by the manufacturer's warranty. DOA units are replaced as per brand policy.</b></div>
    </div>
    <div class="sign">
      ${if (d.salesman.isBlank()) "" else "<div>Served by: <b>" + esc(d.salesman) + "</b></div>"}
      <div class="for">For, ${esc(shop.name)}</div>
      <div class="sig">Authorised Signatory</div>
    </div>
  </div>
  <div class="genline" style="text-align:center;font-size:7.5pt;padding:2px 0 3px;">Computer generated invoice.</div>
</div>
</body></html>
""".trimIndent()
    }
}
