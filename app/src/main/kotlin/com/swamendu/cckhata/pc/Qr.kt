package com.swamendu.cckhata.pc

import com.swamendu.cckhata.data.Db
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.net.URLEncoder
import java.util.Base64
import java.util.Locale
import javax.imageio.ImageIO

/**
 * The UPI payment code a customer scans to pay the bill.
 *
 * Ported from the Android app's `upiLink` - same parameter names, same order, same two-decimal
 * amount - so a code printed here and a code printed there carry the same instruction to the bank.
 * The encoding itself is ZXing, which is what the Android app uses, so the picture is the same too.
 */
object Qr {

    /** The switch lives in the data layer, so it can be tested without a screen. */
    fun isOn(db: Db): Boolean = com.swamendu.cckhata.data.InvoiceQr.effective(db)

    fun setOn(db: Db, on: Boolean) = com.swamendu.cckhata.data.InvoiceQr.setOn(db, on)


    /** upi://pay?pa=...&pn=...&am=...&cu=INR&tn=... */
    fun upiLink(vpa: String, name: String, amountRupees: Double, note: String): String {
        val pn = name.ifBlank { "cc khata" }
        return "upi://pay?pa=" + enc(vpa) + "&pn=" + enc(pn) +
            "&am=" + String.format(Locale.ENGLISH, "%.2f", amountRupees) +
            "&cu=INR&tn=" + enc(note)
    }

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    /** The black/white matrix, one boolean per module. */
    fun matrix(text: String, size: Int = 240): Array<BooleanArray> {
        val hints = mapOf(
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            EncodeHintType.MARGIN to 1,
            EncodeHintType.CHARACTER_SET to "UTF-8"
        )
        val bits = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, hints)
        return Array(bits.height) { y -> BooleanArray(bits.width) { x -> bits.get(x, y) } }
    }

    fun image(text: String, size: Int = 240): BufferedImage {
        val m = matrix(text, size)
        val img = BufferedImage(m[0].size, m.size, BufferedImage.TYPE_INT_RGB)
        for (y in m.indices) for (x in m[y].indices) {
            img.setRGB(x, y, if (m[y][x]) 0x000000 else 0xFFFFFF)
        }
        return img
    }

    /** A PNG as a data URI, ready to drop into the printed page. */
    fun pngDataUri(text: String, size: Int = 240): String {
        val out = ByteArrayOutputStream()
        ImageIO.write(image(text, size), "png", out)
        return "data:image/png;base64," + Base64.getEncoder().encodeToString(out.toByteArray())
    }
}
