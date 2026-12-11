package com.swamendu.cckhata.pc

import com.swamendu.cckhata.data.BillDetail
import com.swamendu.cckhata.data.Db
import com.swamendu.cckhata.data.Shop
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.PDPageContentStream
import org.apache.pdfbox.pdmodel.common.PDRectangle
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale
import javax.imageio.ImageIO

/**
 * Sending the bill to the customer.
 *
 * A phone hands the PDF to whatever app the shop uses. A counter has no share sheet, so the same
 * thing is done in the two steps a counter actually needs: **write the PDF where the shop can find
 * it**, and **open the folder with it selected**, ready to drag into WhatsApp Web or an email.
 */
object Share {

    /** Where bills are kept when the shop sends one. */
    fun folder(): File =
        File(System.getProperty("user.home"), "Documents" + File.separator + "cc-khata-bills")
            .also { it.mkdirs() }

    /** A file name that survives every filesystem: the invoice number with its slashes replaced. */
    fun fileName(inv: String): String = inv.replace("/", "-").replace("\\", "-").trim() + ".pdf"

    /**
     * One page, holding the invoice exactly as it prints.
     *
     * The page is the paper: A4 or A5, so what the customer opens is the shape of what came out of
     * the printer. The image is embedded at the print resolution, not a screenshot of the screen.
     */
    fun pdfOf(image: BufferedImage, a5: Boolean = false): ByteArray {
        val out = ByteArrayOutputStream()
        PDDocument().use { doc ->
            val size = if (a5) PDRectangle.A5 else PDRectangle.A4
            val page = PDPage(size)
            doc.addPage(page)

            val png = ByteArrayOutputStream()
            ImageIO.write(image, "png", png)
            val img = PDImageXObject.createFromByteArray(doc, png.toByteArray(), "invoice")

            PDPageContentStream(doc, page).use { cs ->
                // fill the sheet, keeping the picture's own proportions
                val pw = size.width
                val ph = size.height
                val scale = minOf(pw / img.width, ph / img.height)
                val w = img.width * scale
                val h = img.height * scale
                cs.drawImage(img, (pw - w) / 2f, (ph - h) / 2f, w, h)
            }
            doc.save(out)
        }
        return out.toByteArray()
    }

    /**
     * Writes the bill as a PDF and returns the file.
     * The bill must carry its lines: a record saved by an older version cannot be rebuilt.
     */
    fun billPdf(db: Db, d: BillDetail, shop: Shop, a5: Boolean = false): File {
        require(d.lines.isNotEmpty()) {
            "this bill has no item details stored, so it cannot be rebuilt"
        }
        val f = File(folder(), fileName(d.inv))
        // the copy that was actually issued, if it was kept - so a reprint is the original
        val kept = com.swamendu.cckhata.data.PdfArchive.get(db, d.inv)
        if (kept != null) { f.writeBytes(kept); return f }

        val image = PrintDirect.preview(d, shop, a5, 200)
        val bytes = pdfOf(image, a5)
        com.swamendu.cckhata.data.PdfArchive.store(db, d.inv, bytes)
        f.writeBytes(bytes)
        return f
    }

    /** Opens the folder with the file already selected, ready to attach. */
    fun reveal(f: File): Boolean = try {
        ProcessBuilder("explorer.exe", "/select," + f.absolutePath).start()
        true
    } catch (e: Exception) { false }

    /**
     * The reminder a shop sends for an unpaid balance. Ported from `shareReminder`, word for word,
     * so a customer gets the same message whichever device the shop uses.
     */
    fun reminder(party: String, amountRupees: Double, firm: String): String {
        val who = if (firm.isBlank()) "us" else firm
        val amount = com.swamendu.cckhata.domain.Paise.of(amountRupees).format()
        return "Hello " + party + ", your outstanding balance with " + who + " is \u20b9" + amount +
            ". Kindly clear it at your convenience. Thank you."
    }

    /** Today, in the shape a file name likes. */
    fun stamp(now: Long = System.currentTimeMillis()): String =
        SimpleDateFormat("yyyyMMdd-HHmm", Locale.ENGLISH).format(java.util.Date(now))
}
