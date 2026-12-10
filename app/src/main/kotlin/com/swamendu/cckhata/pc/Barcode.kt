package com.swamendu.cckhata.pc

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.Result
import com.google.zxing.common.HybridBinarizer
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/**
 * Reading a code off a label.
 *
 * A phone opens the camera. A counter does not have one, so there are two routes that actually
 * work there, and both are here:
 *
 *  - **A USB scanner**, which is a keyboard: it types the digits and presses Enter. Nothing has to
 *    be built for that beyond the serial box accepting the Enter and moving on.
 *  - **A picture**, which is what a shop has when a customer sends a photo of the IMEI sticker, or
 *    when the label was photographed at the supplier's counter.
 */
object Barcode {

    /** The formats a phone box or an IMEI label carries. */
    private val FORMATS = listOf(
        BarcodeFormat.QR_CODE, BarcodeFormat.CODE_128, BarcodeFormat.CODE_39,
        BarcodeFormat.EAN_13, BarcodeFormat.EAN_8, BarcodeFormat.UPC_A, BarcodeFormat.UPC_E,
        BarcodeFormat.DATA_MATRIX, BarcodeFormat.PDF_417, BarcodeFormat.ITF
    )

    /** The first code in the picture, or null when there is nothing to read. */
    fun decode(image: BufferedImage): String? {
        val hints = mapOf(
            DecodeHintType.POSSIBLE_FORMATS to FORMATS,
            DecodeHintType.TRY_HARDER to true
        )
        val reader = MultiFormatReader()
        return try {
            reader.setHints(hints)
            val result: Result = reader.decode(BinaryBitmap(HybridBinarizer(Source(image))))
            result.text
        } catch (e: NotFoundException) {
            null
        } catch (e: Exception) {
            null
        } finally {
            reader.reset()
        }
    }

    fun decodeFile(f: File): String? = try {
        ImageIO.read(f)?.let { decode(it) }
    } catch (e: Exception) { null }

    /**
     * What a scanner typed: digits and letters, no spaces, no stray Enter.
     * A cashier who scans an IMEI gets fifteen digits; a box gets a shorter code.
     */
    fun clean(raw: String): String = raw.trim().replace("\r", "").replace("\n", "").replace(" ", "")

    /** Does this look like a phone's IMEI, rather than a box code? */
    fun looksLikeImei(code: String): Boolean = code.length == 15 && code.all { it.isDigit() }

    /** A brightness map of the picture, which is all ZXing needs to read. */
    private class Source(private val img: BufferedImage) : LuminanceSource(img.width, img.height) {
        private val pixels: ByteArray = ByteArray(img.width * img.height).also { out ->
            val row = IntArray(img.width)
            for (y in 0 until img.height) {
                img.getRGB(0, y, img.width, 1, row, 0, img.width)
                for (x in 0 until img.width) {
                    val p = row[x]
                    val r = (p shr 16) and 0xFF
                    val g = (p shr 8) and 0xFF
                    val b = p and 0xFF
                    // the usual luminance weighting: the eye is greenest
                    out[y * img.width + x] = ((r * 299 + g * 587 + b * 114) / 1000).toByte()
                }
            }
        }

        override fun getRow(y: Int, row: ByteArray?): ByteArray {
            val r = if (row != null && row.size >= width) row else ByteArray(width)
            System.arraycopy(pixels, y * width, r, 0, width)
            return r
        }

        override fun getMatrix(): ByteArray = pixels
    }
}
