package com.swamendu.cckhata.pc

import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import com.google.zxing.common.BitMatrix
import java.awt.image.BufferedImage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Reading a code off a label: what a USB scanner types, and what a picture of the sticker holds.
 */
class BarcodeTest {

    /** Draws a real barcode into an image, so the reader is tested against a code, not a guess. */
    private fun code(text: String, format: BarcodeFormat, w: Int = 400, h: Int = 200): BufferedImage {
        val m: BitMatrix = MultiFormatWriter().encode(text, format, w, h)
        val img = BufferedImage(m.width, m.height, BufferedImage.TYPE_INT_RGB)
        for (y in 0 until m.height) for (x in 0 until m.width) {
            img.setRGB(x, y, if (m.get(x, y)) 0x000000 else 0xFFFFFF)
        }
        return img
    }

    @Test fun anImeiInACode128LabelIsRead() {
        assertEquals("350600000000301", Barcode.decode(code("350600000000301", BarcodeFormat.CODE_128)))
    }

    @Test fun aQrCodeOnABoxIsRead() {
        assertEquals("GALAXY-A57", Barcode.decode(code("GALAXY-A57", BarcodeFormat.QR_CODE, 300, 300)))
    }

    @Test fun anEanBarcodeOnAnAccessoryIsRead() {
        assertEquals("8901234567890", Barcode.decode(code("8901234567890", BarcodeFormat.EAN_13)))
    }

    @Test fun aBlankPictureHasNoCodeInIt() {
        val blank = BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB)
        assertNull(Barcode.decode(blank), "there is nothing to read")
    }

    @Test fun noiseIsNotMistakenForACode() {
        val img = BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB)
        val r = java.util.Random(7)
        for (y in 0 until 200) for (x in 0 until 200) img.setRGB(x, y, if (r.nextBoolean()) 0 else 0xFFFFFF)
        assertNull(Barcode.decode(img))
    }

    @Test fun aScannerTypesTheDigitsAndAnEnter() {
        assertEquals("350600000000301", Barcode.clean("350600000000301\r\n"))
        assertEquals("350600000000301", Barcode.clean("  350600000000301 "))
    }

    @Test fun aFifteenDigitCodeIsAPhoneAndAnythingElseIsNot() {
        assertTrue(Barcode.looksLikeImei("350600000000301"))
        assertTrue(!Barcode.looksLikeImei("GALAXY-A57"))
        assertTrue(!Barcode.looksLikeImei("35060000000030"), "fourteen digits is not an IMEI")
    }
}
