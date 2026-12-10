package com.swamendu.cckhata.pc

import com.swamendu.cckhata.data.BillDetail
import com.swamendu.cckhata.data.Pincodes
import com.swamendu.cckhata.data.Shop
import com.swamendu.cckhata.domain.Paise
import com.swamendu.cckhata.domain.amountInWords
import com.swamendu.cckhata.domain.creditNoteDeadline
import com.swamendu.cckhata.domain.stateName
import java.awt.Color
import java.awt.Font
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The invoice exactly as the Android app draws it in `createPdf`.
 *
 * Every coordinate, size and wording below is taken from that function: the same 595x842 page,
 * the same 20pt border, the same 555x800 frame, the same seller and buyer cells measured from
 * wrapped text, the same column widths (30, 200, 50, 60, 70, 50, 95), the same totals stack
 * rising from y=700, and the same declaration, signature and footer lines.
 *
 * Nothing here is designed. It is copied.
 */
object InvoiceExact {

    private const val PAGE_W = 595
    private const val PAGE_H = 842

    private val FAMILY: String by lazy {
        val want = listOf("Segoe UI", "Calibri", "Arial", "DejaVu Sans", "Liberation Sans")
        val have = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().availableFontFamilyNames.toSet()
        want.firstOrNull { have.contains(it) } ?: "SansSerif"
    }

    private fun f(size: Float, bold: Boolean = false): Font =
        Font(FAMILY, if (bold) Font.BOLD else Font.PLAIN, 10).deriveFont(size)

    private fun money(p: Long): String = String.format(Locale.ENGLISH, "%.2f", p / 100.0)
    private fun money(v: Double): String = String.format(Locale.ENGLISH, "%.2f", v)
    private fun qtyText(q: Double): String =
        if (q == Math.floor(q)) q.toLong().toString() else String.format(Locale.ENGLISH, "%.2f", q)

    /** Android's dd MMM yyyy, used by the correction deadline line. */
    private fun longDate(ms: Long): String =
        SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH).format(Date(ms))

    /** Draws the bill onto a 595x842 page. Returns the number of pages drawn. */
    fun draw(g: Graphics2D, d: BillDetail, shop: Shop, quotation: Boolean = false): Int {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        g.color = Color.BLACK

        val m = 20f; val w = 555f; val h = 800f; val midX = m + w / 2
        g.drawRect(m.toInt(), m.toInt(), w.toInt(), h.toInt())
        g.font = f(14f, bold = true)
        centre(g, if (quotation) "QUOTATION" else "TAX INVOICE", midX, m + 15)
        g.drawLine(m.toInt(), (m + 20).toInt(), (m + w).toInt(), (m + 20).toInt())

        val r1 = m + 20
        val pad = 8f
        val leftX = m + 5
        val leftW = midX - leftX - 8f
        val qX = midX + (m + w - midX) / 2
        val labX = midX + 4f
        val labW = qX - labX - 4f
        val valX = qX + 4f
        val valW = (m + w) - valX - 6f

        val nameFont = f(12f, bold = true)
        val bodyFont = f(9f)

        val sellerState = shop.state.ifBlank { com.swamendu.cckhata.domain.stateFromGstin(shop.gstin) ?: "" }
        val sDistrict = Pincodes.district(shop.pincode)
        val sellerDetail = listOf(
            if (shop.landmark.isBlank()) "" else "Landmark: ${shop.landmark}",
            if (shop.pincode.isBlank()) "" else "Pincode: ${shop.pincode}",
            if (sDistrict.isBlank()) "" else "District: $sDistrict",
            if (sellerState.isBlank()) "" else "State: ${stateName(sellerState)} ($sellerState)",
            if (shop.phone.isBlank()) "" else "Ph: ${shop.phone}",
            shop.email
        ).filter { it.isNotBlank() }
        val sGstLine = if (shop.gstin.isBlank()) "" else "GSTIN: ${shop.gstin}"

        val bDistrict = Pincodes.district(d.pin)
        val bDetail = listOf(
            d.addr1,
            if (d.addr2.trim().equals(d.addr1.trim(), true)) "" else d.addr2,
            if (d.landmark.isBlank()) "" else "Landmark: ${d.landmark}",
            if (d.pin.isBlank()) "" else "Pincode: ${d.pin}",
            if (bDistrict.isBlank()) "" else "District: $bDistrict",
            if (d.state.isBlank()) "" else "State: ${stateName(d.state)} (${d.state})",
            if (d.phone.isBlank()) "" else "Ph: ${d.phone}"
        ).filter { it.isNotBlank() }
        val bGstLine = if (d.gstin.isBlank()) "" else "GSTIN: ${d.gstin}"
        val bStateLine = if (d.state.isBlank()) "" else "Place of Supply: ${d.state} - ${stateName(d.state)}"

        fun blockH(text: String, font: Font, width: Float): Float {
            val lines = wrap(text, g, font, width)
            return if (lines.isEmpty()) 0f else lines.size * (font.size2D + 2f)
        }
        fun linesH(lines: List<String>, font: Font): Float =
            lines.fold(0f) { acc, t -> acc + blockH(t, font, leftW) }

        val rows = listOf("No" to d.inv, "Date" to d.date, "Del. Note" to "", "Pay Mode" to payMode(d))
        val rowHs = rows.map { (l, v) -> maxOf(blockH(l, bodyFont, labW), blockH(v, bodyFont, valW)) + 4f }

        val addrBlock = (shop.address + (if (shop.address2.isBlank()) "" else "\n" + shop.address2)).trim()
        val sellerH = blockH(shop.name, nameFont, leftW) + 2f + blockH(addrBlock, bodyFont, leftW) +
            linesH(sellerDetail, bodyFont) + blockH(sGstLine, bodyFont, leftW) + pad
        val buyerH = blockH("Buyer: ${d.buyer.ifBlank { "Walk-in customer" }}", nameFont, leftW) + 2f +
            linesH(bDetail, bodyFont) + blockH(bGstLine, bodyFont, leftW) + blockH(bStateLine, bodyFont, leftW) + pad

        val topH = maxOf(sellerH, rowHs[0] + rowHs[1]) + pad
        val botH = maxOf(buyerH, rowHs[2] + rowHs[3]) + pad
        val midY = r1 + topH
        val r1End = midY + botH
        g.drawLine(midX.toInt(), r1.toInt(), midX.toInt(), r1End.toInt())
        g.drawLine(m.toInt(), midY.toInt(), (m + w).toInt(), midY.toInt())

        var ty = r1 + pad + nameFont.size2D
        ty = drawBlock(g, shop.name, leftX, ty, nameFont, leftW) + 2f
        ty = drawBlock(g, addrBlock, leftX, ty, bodyFont, leftW)
        for (l in sellerDetail) ty = drawBlock(g, l, leftX, ty, bodyFont, leftW)
        drawBlock(g, sGstLine, leftX, ty, bodyFont, leftW)

        var by = midY + pad + nameFont.size2D
        by = drawBlock(g, "Buyer: ${d.buyer.ifBlank { "Walk-in customer" }}", leftX, by, nameFont, leftW) + 2f
        for (l in bDetail) by = drawBlock(g, l, leftX, by, bodyFont, leftW)
        by = drawBlock(g, bGstLine, leftX, by, bodyFont, leftW)
        drawBlock(g, bStateLine, leftX, by, bodyFont, leftW)

        val topSplit = r1 + topH * (rowHs[0] / (rowHs[0] + rowHs[1]))
        val botSplit = midY + botH * (rowHs[2] / (rowHs[2] + rowHs[3]))
        g.drawLine(midX.toInt(), topSplit.toInt(), (m + w).toInt(), topSplit.toInt())
        g.drawLine(midX.toInt(), botSplit.toInt(), (m + w).toInt(), botSplit.toInt())
        g.drawLine(qX.toInt(), r1.toInt(), qX.toInt(), r1End.toInt())

        fun rightRow(label: String, value: String, top: Float) {
            val base = top + 4f + bodyFont.size2D
            drawBlock(g, label, labX, base, bodyFont, labW)
            drawBlock(g, value, valX, base, bodyFont, valW)
        }
        rightRow(rows[0].first, rows[0].second, r1)
        rightRow(rows[1].first, rows[1].second, topSplit)
        rightRow(rows[2].first, rows[2].second, midY)
        rightRow(rows[3].first, rows[3].second, botSplit)

        // ---- the item table, column for column
        val tTop = r1End
        val hH = 20f
        val c1 = m; val w1 = 30f
        val c2 = c1 + w1; val w2 = 200f
        val c3 = c2 + w2; val w3 = 50f
        val c4 = c3 + w3; val w4 = 60f
        val c5 = c4 + w4; val w5 = 70f
        val c6 = c5 + w5; val w6 = 50f
        val c7 = c6 + w6; val w7 = 95f

        val tableFont = f(10f)
        val detailFont = f(8f)

        g.drawLine(m.toInt(), tTop.toInt(), (m + w).toInt(), tTop.toInt())
        g.drawLine(m.toInt(), (tTop + hH).toInt(), (m + w).toInt(), (tTop + hH).toInt())
        for (x in listOf(c2, c3, c4, c5, c6, c7)) g.drawLine(x.toInt(), tTop.toInt(), x.toInt(), (tTop + hH).toInt())
        g.font = f(10f, bold = true)
        centre(g, "SI", c1 + w1 / 2, tTop + 14)
        centre(g, "Desc", c2 + w2 / 2, tTop + 14)
        centre(g, "HSN", c3 + w3 / 2, tTop + 14)
        centre(g, "Qty", c4 + w4 / 2, tTop + 14)
        centre(g, "Rate Incl.", c5 + w5 / 2, tTop + 14)
        centre(g, "Per", c6 + w6 / 2, tTop + 14)
        centre(g, "Amt", c7 + w7 / 2, tTop + 14)

        g.font = tableFont
        var y = tTop + hH
        val descW = w2 - 10f
        d.lines.forEachIndexed { i, l ->
            val descLines = wrap(l.model, g, tableFont, descW).take(3)
            val detailLines = buildList {
                if (l.serial.isNotBlank()) add("SR/IMEI: ${l.serial}")
                if (l.discount > 0.004) add("Disc ${qtyText(l.discount)}%  -" + money(Math.round(l.qty * l.ratePaise * l.discount / 100.0)))
            }
            val rowH = maxOf(20f, 6f + descLines.size * 12f + detailLines.size * 10f)
            g.font = tableFont
            centre(g, (i + 1).toString(), c1 + w1 / 2, y + 14)
            var lineY = y + 14
            for (dl in descLines) { g.drawString(dl, c2 + 5, lineY); lineY += 12f }
            g.font = detailFont
            for (dl in detailLines) { g.drawString(dl, c2 + 5, lineY + 1f); lineY += 10f }
            g.font = tableFont
            centre(g, l.hsn, c3 + w3 / 2, y + 14)
            centre(g, qtyText(l.qty), c4 + w4 / 2, y + 14)
            centre(g, money(l.ratePaise), c5 + w5 / 2, y + 14)
            centre(g, "pcs", c6 + w6 / 2, y + 14)
            rightText(g, money(l.amountPaise), m + w - 5, y + 14)
            y += rowH
        }
        g.drawLine(m.toInt(), y.toInt(), (m + w).toInt(), y.toInt())

        // ---- the totals stack, rising from a fixed bottom line at y=700
        val totalsRowH = 18f
        val totalsBottom = 700f
        val totalRows = mutableListOf<Pair<String, String>>()
        val gross = d.lines.sumOf { Math.round(it.qty * it.ratePaise) }
        totalRows.add("Gross Value" to money(gross))
        val discount = gross - d.taxablePaise - (d.cgstPaise + d.sgstPaise + d.igstPaise)
        if (discount > 0) totalRows.add("Less Discount" to "-" + money(discount))
        totalRows.add("Taxable Value" to money(d.taxablePaise))
        if (d.interState) totalRows.add("IGST" to money(d.igstPaise))
        else { totalRows.add("CGST" to money(d.cgstPaise)); totalRows.add("SGST" to money(d.sgstPaise)) }
        val totalsH = totalRows.size * totalsRowH + 26f
        val fTop = totalsBottom - totalsH
        val tX = c7

        g.drawLine(m.toInt(), fTop.toInt(), (m + w).toInt(), fTop.toInt())
        g.font = f(10f)
        var ry = fTop
        for ((label, value) in totalRows) {
            rightText(g, label, tX - 10, ry + 13)
            rightText(g, value, m + w - 5, ry + 13)
            g.drawLine(tX.toInt(), ry.toInt(), tX.toInt(), (ry + totalsRowH).toInt())
            g.drawLine(tX.toInt(), (ry + totalsRowH).toInt(), (m + w).toInt(), (ry + totalsRowH).toInt())
            ry += totalsRowH
        }
        g.font = f(10f, bold = true)
        rightText(g, "Grand Total", tX - 10, ry + 17)
        rightText(g, "\u20B9 " + money(d.totalPaise), m + w - 5, ry + 17)
        g.drawLine(tX.toInt(), fTop.toInt(), tX.toInt(), 700)

        // ---- the words, the payments and the legal lines
        val dy = 700f
        g.font = f(10f)
        val leftLimit = tX - 10 - (m + 5) - 4f
        var ly = fTop + 16f
        ly = drawShrunk(g, "Amount: " + amountInWords(d.totalPaise / 100.0), m + 5, ly, leftLimit) + 4f
        if (d.paidPaise > 0) {
            val parts = buildList {
                if (d.cashPaise > 0) add("Cash " + money(d.cashPaise))
                if (d.upiPaise > 0) add("UPI " + money(d.upiPaise))
                if (d.cardPaise > 0) add("Card " + money(d.cardPaise))
            }
            g.font = f(9f)
            ly = drawShrunk(g, "Paid: \u20B9 " + money(d.paidPaise) +
                (if (parts.isEmpty()) "" else " (" + parts.joinToString(", ") + ")"), m + 5, ly + 13f, leftLimit) + 4f
        }
        g.font = f(9f)
        if (Math.abs(d.balancePaise) > 0) { ly += 13f; g.drawString("Balance Due: \u20B9 " + money(d.balancePaise), m + 5, ly) }
        if (d.buybackPaise > 0) {
            ly += 13f
            g.drawString("Less buyback (not taxable): \u20B9 " + money(d.buybackPaise), m + 5, ly)
        }
        ly += 13f
        g.drawString("Correction deadline: " + longDate(creditNoteDeadline(d.ms)), m + 5, ly)

        // the finance strip: who lent, how much, how long, and what is paid each month
        val fin = d.finance.split("|")
        if (fin.size >= 6 && fin[0] == "FINANCE") {
            val lender = fin[1]; val months = fin[2]
            val emi = fin[3].toDoubleOrNull() ?: 0.0
            val disb = fin[4]; val loanId = fin[5]
            ly += 14f
            g.font = f(10f, bold = true)
            g.drawString("Finance: " + lender, m + 5, ly)
            g.font = f(9f)
            ly += 12f
            g.drawString("Disbursement \u20B9 " + disb + "  \u00B7  " + months + " months  \u00B7  EMI \u20B9 " +
                money(emi) + " x " + months + " = \u20B9 " + money(emi * (months.toIntOrNull() ?: 0)), m + 5, ly)
            if (loanId.isNotBlank()) { ly += 12f; g.drawString("Loan / App ID: " + loanId, m + 5, ly) }
        } else if (d.finance.isNotBlank()) {
            ly += 13f
            g.drawString("Finance: " + d.finance, m + 5, ly)
        }

        if (shop.bank.isNotBlank()) {
            val bankY = Math.min(ly + 30f, dy - 16f)
            if (bankY > ly + 12f) {
                g.drawString("Bank Details:", m + 5, bankY - 9f)
                g.font = f(10f, bold = true)
                g.drawString("${shop.bank} | ${shop.ifsc}", m + 5, bankY)
                g.font = f(9f)
            }
        }

        g.drawLine(m.toInt(), dy.toInt(), tX.toInt(), dy.toInt())
        g.font = f(8f)
        g.drawString("Declaration: We declare this invoice shows the actual price of goods.", m + 5, dy + 12)
        g.drawString("Subject to ${shop.jurisdiction.ifBlank { "the local" }} Jurisdiction", m + 5, dy + 22)
        g.font = f(8f, bold = true)
        g.drawString("Goods are covered by the manufacturer's warranty. DOA units are replaced as per brand policy.",
            m + 5, dy + 35)
        g.drawLine(c5.toInt(), dy.toInt(), (m + w).toInt(), dy.toInt())
        g.font = f(10f, bold = true)
        val sigX = (c5 + m + w) / 2
        centre(g, "For, ${shop.name}", sigX, dy + 20)
        centre(g, "Authorised Signatory", sigX, m + h - 10)
        g.font = f(8f)
        centre(g, "Computer generated invoice.", midX, m + h + 15)
        centre(g, "Page 1 of 1", m + w - 5, m + h + 15)
        return 1
    }

    private fun payMode(d: BillDetail): String =
        if (d.cardPaise > 0) "CARD" else if (d.upiPaise > 0) "UPI" else "CASH"

    private fun centre(g: Graphics2D, text: String, x: Float, y: Float) {
        val fm = g.fontMetrics
        g.drawString(text, x - fm.stringWidth(text) / 2f, y)
    }

    private fun rightText(g: Graphics2D, text: String, x: Float, y: Float) {
        val fm = g.fontMetrics
        g.drawString(text, x - fm.stringWidth(text), y)
    }

    /** Android's wrapLines: honour newlines, wrap on spaces, hard-split a word longer than the cell. */
    private fun wrap(text: String, g: Graphics2D, font: Font, width: Float): List<String> {
        val out = mutableListOf<String>()
        if (text.isBlank()) return out
        val old = g.font
        g.font = font
        for (raw in text.replace("\r\n", "\n").split("\n")) {
            val words = raw.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (words.isEmpty()) continue
            var line = ""
            for (w0 in words) {
                var word = w0
                while (g.fontMetrics.stringWidth(word) > width && word.length > 1) {
                    var cut = word.length
                    while (cut > 1 && g.fontMetrics.stringWidth(word.substring(0, cut)) > width) cut--
                    if (line.isNotEmpty()) { out.add(line); line = "" }
                    out.add(word.substring(0, cut)); word = word.substring(cut)
                }
                line = if (line.isEmpty()) word else "$line $word"
                if (g.fontMetrics.stringWidth(line) > width && line.contains(' ')) {
                    out.add(line.substringBeforeLast(' ')); line = line.substringAfterLast(' ')
                }
            }
            if (line.isNotEmpty()) out.add(line)
        }
        g.font = old
        return out
    }

    private fun drawBlock(g: Graphics2D, text: String, x: Float, baseY: Float, font: Font, width: Float): Float {
        var y = baseY
        for (l in wrap(text, g, font, width)) { g.font = font; g.drawString(l, x, y); y += font.size2D + 2f }
        return y
    }

    /** Android's drawAmountInWords: shrink until it fits, wrap to a second line only if it cannot. */
    private fun drawShrunk(g: Graphics2D, text: String, x: Float, baseY: Float, width: Float): Float {
        val start = g.font
        var size = start.size2D
        var font = start
        while (size > 7f && g.getFontMetrics(font).stringWidth(text) > width) {
            size -= 0.5f
            font = start.deriveFont(size)
        }
        g.font = font
        if (g.fontMetrics.stringWidth(text) <= width) {
            g.drawString(text, x, baseY)
            g.font = start
            return baseY
        }
        var y = baseY
        for (l in wrap(text, g, font, width).take(2)) { g.drawString(l, x, y); y += font.size2D + 1f }
        g.font = start
        return y
    }

    /** The same page drawn into an image at printer resolution, for comparing against a real PDF. */
    fun render(d: BillDetail, shop: Shop, dpi: Int = 300, quotation: Boolean = false): BufferedImage {
        val scale = dpi / 72.0
        val img = BufferedImage((PAGE_W * scale).toInt(), (PAGE_H * scale).toInt(), BufferedImage.TYPE_INT_RGB)
        val g = img.createGraphics()
        g.color = Color.WHITE
        g.fillRect(0, 0, img.width, img.height)
        g.color = Color.BLACK
        g.scale(scale, scale)
        draw(g, d, shop, quotation)
        g.dispose()
        return img
    }
}
