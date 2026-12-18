package com.swamendu.cckhata.pc

import com.swamendu.cckhata.data.BillDetail
import com.swamendu.cckhata.data.Pincodes
import com.swamendu.cckhata.data.Shop
import com.swamendu.cckhata.domain.amountInWords
import com.swamendu.cckhata.domain.creditNoteDeadline
import com.swamendu.cckhata.domain.stateName
import java.awt.Color
import java.awt.Font
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.awt.print.PageFormat
import java.awt.print.Paper
import java.awt.print.Printable
import java.awt.print.PrinterJob
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.print.PrintServiceLookup

/**
 * Printing the invoice straight to a printer, the way the Android app draws it on a Canvas.
 *
 * The document is drawn with Graphics2D rather than handed to a browser, so the APP decides the
 * paper: A4 is 595x842 points and A5 is 420x595, set on the job itself. A shop should not have to
 * remember which paper size to pick in a print dialog.
 */
object PrintDirect {

    /** The printers this machine actually has. */
    fun printers(): List<String> =
        try { PrintServiceLookup.lookupPrintServices(null, null).map { it.name } } catch (e: Exception) { emptyList() }

    fun paper(widthPt: Int, heightPt: Int): Paper = Paper().apply {
        setSize(widthPt.toDouble(), heightPt.toDouble())
        setImageableArea(18.0, 18.0, widthPt - 36.0, heightPt - 36.0)
    }

    /** Sends the bill to a printer. Returns null on success, or a sentence saying what went wrong. */
    fun print(d: BillDetail, shop: Shop, a5: Boolean, printerName: String? = null): String? {
        return try {
            val job = PrinterJob.getPrinterJob()
            if (!printerName.isNullOrBlank()) {
                val svc = PrintServiceLookup.lookupPrintServices(null, null)
                    .firstOrNull { it.name.equals(printerName, true) }
                    ?: return "No printer called $printerName on this machine"
                job.printService = svc
            }
            val fmt = job.defaultPage()
            val paper = if (a5) paper(420, 595) else paper(595, 842)
            fmt.paper = paper
            fmt.orientation = PageFormat.PORTRAIT
            job.setPrintable(InvoicePrintable(d, shop), fmt)
            job.jobName = (if (a5) "A5 " else "A4 ") + d.inv
            job.print()
            null
        } catch (e: java.awt.print.PrinterException) {
            "The printer refused the job: " + (e.message ?: e.javaClass.simpleName)
        } catch (e: Exception) {
            "Could not print: " + (e.message ?: e.javaClass.simpleName)
        }
    }

    /**
     * Draws the bill onto whatever surface the print system gives it.
     *
     * The same class can be rendered into an image, which is how the layout is tested without a
     * printer anywhere in sight.
     */
    class InvoicePrintable(private val d: BillDetail, private val shop: Shop) : Printable {

        override fun print(g: Graphics, pf: PageFormat, page: Int): Int {
            if (page > 0) return Printable.NO_SUCH_PAGE
            val g2 = g as Graphics2D
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
            g2.translate(pf.imageableX, pf.imageableY)
            draw(g2, pf.imageableWidth, pf.imageableHeight)
            return Printable.PAGE_EXISTS
        }

        fun draw(g: Graphics2D, w: Double, h: Double) {
            val black = Color.BLACK
            g.color = black
            g.drawRect(0, 0, w.toInt(), h.toInt())

            var y = 0.0
            // title
            g.font = font(14f, bold = true)
            centre(g, "TAX INVOICE", w, y + 16)
            y += 22
            g.drawLine(0, y.toInt(), w.toInt(), y.toInt())
            y += 4

            // seller block, left; No and Date, right
            val midX = w * 0.62
            val sellerTop = y
            g.font = font(11f, bold = true)
            g.drawString(shop.name, 6, (y + 12).toInt())
            y += 16
            g.font = font(7.5f)
            val sellerLines = buildList {
                if (shop.address.isNotBlank()) add(shop.address)
                if (shop.address2.isNotBlank()) add(shop.address2)
                if (shop.landmark.isNotBlank()) add("Landmark: " + shop.landmark)
                if (shop.pincode.isNotBlank()) add("Pincode: " + shop.pincode)
                val dist = Pincodes.district(shop.pincode)
                if (dist.isNotBlank()) add("District: $dist")
                if (shop.state.isNotBlank()) add("State: " + stateName(shop.state) + " (" + shop.state + ")")
                if (shop.phone.isNotBlank()) add("Ph: " + shop.phone)
                if (shop.email.isNotBlank()) add(shop.email)
                if (shop.gstin.isNotBlank()) add("GSTIN: " + shop.gstin)
            }
            for (l in sellerLines) { g.drawString(l, 6, (y + 8).toInt()); y += 10 }

            // right cells
            val rx = (midX + 4).toInt()
            g.font = font(8f)
            g.drawString("No", rx, (sellerTop + 12).toInt())
            g.drawString(d.inv, rx + 46, (sellerTop + 12).toInt())
            g.drawString("Date", rx, (sellerTop + 28).toInt())
            g.drawString(d.date, rx + 46, (sellerTop + 28).toInt())
            g.drawLine(midX.toInt(), sellerTop.toInt(), midX.toInt(), (y + 2).toInt())
            g.drawLine(0, (y + 2).toInt(), w.toInt(), (y + 2).toInt())
            y += 6

            // buyer block
            g.font = font(10f, bold = true)
            g.drawString("Buyer: " + d.buyer.ifBlank { "Walk-in customer" }, 6, (y + 11).toInt())
            y += 15
            g.font = font(7.5f)
            val buyerLines = buildList {
                if (d.addr1.isNotBlank()) add(d.addr1)
                if (d.addr2.isNotBlank() && !d.addr2.equals(d.addr1, true)) add(d.addr2)
                if (d.landmark.isNotBlank()) add("Landmark: " + d.landmark)
                if (d.pin.isNotBlank()) add("Pincode: " + d.pin)
                val bd = Pincodes.district(d.pin)
                if (bd.isNotBlank()) add("District: $bd")
                if (d.state.isNotBlank()) add("State: " + stateName(d.state) + " (" + d.state + ")")
                if (d.phone.isNotBlank()) add("Ph: " + d.phone)
                if (d.gstin.isNotBlank()) add("GSTIN: " + d.gstin)
                if (d.state.isNotBlank()) add("Place of Supply: " + d.state + " - " + stateName(d.state))
            }
            for (l in buyerLines) { g.drawString(l, 6, (y + 8).toInt()); y += 10 }
            g.drawString("Del. Note", rx, (sellerTop + 44).toInt())
            g.drawString("Pay Mode", rx, (sellerTop + 60).toInt())
            val mode = if (d.cardPaise > 0) "CARD" else if (d.upiPaise > 0) "UPI" else "CASH"
            g.drawString(mode, rx + 46, (sellerTop + 60).toInt())
            g.drawLine(0, (y + 2).toInt(), w.toInt(), (y + 2).toInt())
            y += 4

            // table
            val cols = doubleArrayOf(0.08, 0.37, 0.14, 0.07, 0.13, 0.08, 0.13)
            val xs = DoubleArray(cols.size)
            var acc = 0.0
            for (i in cols.indices) { xs[i] = acc * w; acc += cols[i] }
            g.font = font(7.5f, bold = true)
            val head = listOf("SI", "Desc", "HSN", "Qty", "Rate Incl.", "Per", "Amt")
            for (i in head.indices) g.drawString(head[i], (xs[i] + 3).toInt(), (y + 10).toInt())
            y += 14
            g.drawLine(0, y.toInt(), w.toInt(), y.toInt())
            for (i in 1 until cols.size) g.drawLine((xs[i]).toInt(), (y - 14).toInt(), (xs[i]).toInt(), y.toInt())

            g.font = font(7.5f)
            d.lines.forEachIndexed { i, l ->
                if (y > h - 150) return@forEachIndexed
                g.drawString((i + 1).toString(), (xs[0] + 3).toInt(), (y + 10).toInt())
                g.drawString(l.model, (xs[1] + 3).toInt(), (y + 10).toInt())
                g.drawString(l.hsn, (xs[2] + 3).toInt(), (y + 10).toInt())
                g.drawString(qty(l.qty), (xs[3] + 3).toInt(), (y + 10).toInt())
                g.drawString(money(l.ratePaise), (xs[4] + 3).toInt(), (y + 10).toInt())
                g.drawString("pcs", (xs[5] + 3).toInt(), (y + 10).toInt())
                g.drawString(money(l.amountPaise), (xs[6] + 3).toInt(), (y + 10).toInt())
                y += 11
                if (l.serial.isNotBlank()) {
                    g.font = font(6.5f)
                    g.drawString("SR/IMEI: " + l.serial, (xs[1] + 3).toInt(), (y + 8).toInt())
                    g.font = font(7.5f)
                    y += 9
                }
            }
            g.drawLine(0, y.toInt(), w.toInt(), y.toInt())

            // totals, rising from the bottom
            val rows = buildList {
                add("Gross Value" to money(d.lines.sumOf { Math.round(it.qty * it.ratePaise) }))
                val disc = d.lines.sumOf { Math.round(it.qty * it.ratePaise) } - d.taxablePaise -
                    (d.cgstPaise + d.sgstPaise + d.igstPaise)
                if (disc > 0) add("Less Discount" to "-" + money(disc))
                add("Taxable Value" to money(d.taxablePaise))
                if (d.interState) add("IGST" to money(d.igstPaise))
                else { add("CGST" to money(d.cgstPaise)); add("SGST" to money(d.sgstPaise)) }
                add("Grand Total" to "Rs " + money(d.totalPaise))
            }
            val rowH = 13.0
            var ty = h - 60 - rows.size * rowH
            val tx = w * 0.62
            g.drawLine(tx.toInt(), ty.toInt(), tx.toInt(), (h - 60).toInt())
            g.font = font(8f)
            for ((label, value) in rows) {
                g.drawString(label, (tx + 4).toInt(), (ty + 9).toInt())
                right(g, value, w - 4, ty + 9)
                g.drawLine(tx.toInt(), (ty + rowH).toInt(), w.toInt(), (ty + rowH).toInt())
                ty += rowH
            }

            // the words and the legal lines, left of the totals
            g.font = font(7f)
            var ly = h - 60 - rows.size * rowH + 10
            g.drawString("Amount: " + amountInWords(d.totalPaise / 100.0), 4, ly.toInt()); ly += 10
            if (d.paidPaise > 0) { g.drawString("Paid: Rs " + money(d.paidPaise), 4, ly.toInt()); ly += 10 }
            val dl = SimpleDateFormat("dd-MMM-yyyy", Locale.ENGLISH).format(Date(creditNoteDeadline(d.ms)))
            g.drawString("Correction deadline: $dl", 4, ly.toInt()); ly += 12
            if (shop.bank.isNotBlank()) {
                g.font = font(7f, bold = true)
                g.drawString("Bank Details:", 4, ly.toInt()); ly += 9
                g.drawString(shop.bank + " | " + shop.ifsc, 4, ly.toInt())
            }

            // footer
            g.drawLine(0, (h - 60).toInt(), w.toInt(), (h - 60).toInt())
            g.font = font(6.5f)
            if (d.salesman.isNotBlank()) {
                g.drawString("Served by: " + d.salesman, 4, (h - 62).toInt())
            }
            g.drawString("Declaration: We declare this invoice shows the actual price of goods.", 4, (h - 48).toInt())
            g.drawString("Subject to " + shop.jurisdiction.ifBlank { "the local" } + " Jurisdiction", 4, (h - 39).toInt())
            g.drawString("Goods are covered by the manufacturer's warranty.", 4, (h - 30).toInt())
            g.font = font(8f, bold = true)
            centre(g, "For, " + shop.name, w * 0.81 + w * 0.19 / 2, h - 44)
            g.font = font(7f)
            centre(g, "Authorised Signatory", w * 0.81 + w * 0.19 / 2, h - 16)
        }

        private fun font(size: Float, bold: Boolean = false): Font =
            Font(FAMILY, if (bold) Font.BOLD else Font.PLAIN, 10).deriveFont(size)

        private fun centre(g: Graphics2D, text: String, w: Double, y: Double) {
            val fm = g.fontMetrics
            g.drawString(text, ((w - fm.stringWidth(text)) / 2).toInt(), y.toInt())
        }

        private fun right(g: Graphics2D, text: String, x: Double, y: Double) {
            val fm = g.fontMetrics
            g.drawString(text, (x - fm.stringWidth(text)).toInt(), y.toInt())
        }

        private fun money(p: Long): String = String.format(Locale.ENGLISH, "%.2f", p / 100.0)
        private fun qty(q: Double): String =
            if (q == Math.floor(q)) q.toLong().toString() else String.format(Locale.ENGLISH, "%.2f", q)
    }

    /** The first of these families the machine actually has. */
    private val FAMILY: String by lazy {
        val want = listOf("Segoe UI", "Calibri", "Arial", "DejaVu Sans", "Liberation Sans")
        val have = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment()
            .availableFontFamilyNames.toSet()
        want.firstOrNull { have.contains(it) } ?: "SansSerif"
    }

    /**
     * Renders the same printable into an image, so the layout can be seen without a printer.
     * At 300 dpi this is what the paper will look like, not the 72-dpi blur of points-as-pixels.
     */
    fun preview(d: BillDetail, shop: Shop, a5: Boolean, dpi: Int = 300): BufferedImage {
        val ptW = if (a5) 420 else 595
        val ptH = if (a5) 595 else 842
        val scale = dpi / 72.0
        val w = (ptW * scale).toInt()
        val h = (ptH * scale).toInt()
        val img = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
        val g = img.createGraphics()
        g.color = Color.WHITE
        g.fillRect(0, 0, w, h)
        g.color = Color.BLACK
        g.scale(scale, scale)
        InvoicePrintable(d, shop).draw(g, ptW - 36.0, ptH - 36.0)
        g.dispose()
        return img
    }
}
