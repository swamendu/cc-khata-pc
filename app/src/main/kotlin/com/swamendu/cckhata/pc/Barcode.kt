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

    /**
     * What a scan turned into.
     *
     * A gun that cannot read a label says nothing at all - it simply does not type. A gun that
     * reads it wrongly types the wrong digits. Both are handled here: the code is looked up in the
     * shop's own stock before anything is filled in, and a code that matches nothing is said out
     * loud rather than quietly accepted.
     */
    sealed class Scan {
        data class Found(val serial: String, val model: String, val costPaise: Long) : Scan()
        /** The digits arrived but no unit on the shelf carries them. */
        data class NotInStock(val serial: String) : Scan()
        /** It is on the shelf, but it has already gone - sold, returned or adjusted. */
        data class Gone(val serial: String, val status: String) : Scan()
        /** The same unit is already on this bill. */
        data class AlreadyOnBill(val serial: String) : Scan()
        object Nothing : Scan()
    }

    /**
     * Reads what was typed or scanned and says what it found.
     *
     * [alreadyOn] is the serials on the bill as it stands, so a gun that fires twice does not put
     * the same phone on the bill twice.
     */
    fun resolve(db: com.swamendu.cckhata.data.Db, raw: String, alreadyOn: List<String> = emptyList()): Scan {
        val code = clean(raw)
        if (code.isEmpty()) return Scan.Nothing
        if (alreadyOn.any { it.equals(code, true) }) return Scan.AlreadyOnBill(code)

        // the shelf is the authority: only a unit still IN_STOCK can be sold. A sold phone is
        // still in the books, so it must be reported as gone rather than as never seen.
        val row = db.query(
            "SELECT IFNULL(sku,'') AS m, IFNULL(cost,0) AS c, IFNULL(status,'') AS s " +
                "FROM units WHERE UPPER(IFNULL(serial1,'')) = ? ORDER BY dateIn DESC LIMIT 1",
            code.uppercase()
        ).firstOrNull() ?: return Scan.NotInStock(code)

        val status = (row["s"] as? String ?: "").uppercase()
        if (status != "IN_STOCK") return Scan.Gone(code, status.ifBlank { "SOLD" })
        return Scan.Found(code, row["m"] as? String ?: "", (row["c"] as? Number)?.toLong() ?: 0L)
    }

    /** A sentence a cashier can act on. */
    fun say(scan: Scan): String = when (scan) {
        is Scan.Found -> "Read " + scan.serial + " - " + scan.model
        is Scan.NotInStock -> "No unit on the shelf carries " + scan.serial + ". Type the number by hand, or search the model."
        is Scan.Gone -> scan.serial + " is already " + scan.status.lowercase() + " - it cannot be sold again."
        is Scan.AlreadyOnBill -> scan.serial + " is already on this bill."
        Scan.Nothing -> "Nothing was read. Type the number by hand."
    }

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
