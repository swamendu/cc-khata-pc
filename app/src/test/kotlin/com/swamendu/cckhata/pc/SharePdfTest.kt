package com.swamendu.cckhata.pc

import org.apache.pdfbox.pdmodel.PDDocument
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Sending the bill: a real PDF a customer can open, named after the invoice, and a reminder that
 * says what the phone says.
 */
class SharePdfTest {

    private fun image(w: Int = 800, h: Int = 1130): BufferedImage {
        val img = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
        val g = img.createGraphics()
        g.color = java.awt.Color.WHITE
        g.fillRect(0, 0, w, h)
        g.color = java.awt.Color.BLACK
        g.drawString("TAX INVOICE", 40, 60)
        g.dispose()
        return img
    }

    @Test fun theFileIsARealPdf() {
        val bytes = Share.pdfOf(image())
        assertEquals("%PDF", String(bytes.copyOfRange(0, 4), Charsets.ISO_8859_1),
            "a file a customer can open starts with the PDF header")
    }

    @Test fun itIsOnePageOfA4() {
        val bytes = Share.pdfOf(image())
        PDDocument.load(ByteArrayInputStream(bytes)).use { doc ->
            assertEquals(1, doc.numberOfPages)
            val box = doc.getPage(0).mediaBox
            assertEquals(595f, box.width, 1f, "A4 is 210 mm wide")
            assertEquals(842f, box.height, 1f, "and 297 mm tall")
        }
    }

    @Test fun a5IsASmallerSheet() {
        val bytes = Share.pdfOf(image(), a5 = true)
        PDDocument.load(ByteArrayInputStream(bytes)).use { doc ->
            val box = doc.getPage(0).mediaBox
            assertEquals(420f, box.width, 1f, "A5 is 148 mm wide")
            assertEquals(595f, box.height, 1f, "and 210 mm tall")
        }
    }

    @Test fun theFileIsNamedAfterTheInvoiceAndIsSafeOnDisk() {
        assertEquals("S01-2627-00001.pdf", Share.fileName("S01/2627/00001"))
        assertTrue(!Share.fileName("S01/2627/00001").contains("/"), "no path separator in a file name")
        assertTrue(!Share.fileName("S01\\2627").contains("\\"))
    }

    @Test fun theReminderIsTheMessageThePhoneSends() {
        val m = Share.reminder("Ramesh Das", 5000.0, "Mobile Mania")
        assertEquals(
            "Hello Ramesh Das, your outstanding balance with Mobile Mania is \u20b95,000.00. " +
                "Kindly clear it at your convenience. Thank you.",
            m
        )
    }

    @Test fun aShopWithNoNameStillSendsASensibleReminder() {
        assertTrue(Share.reminder("Ramesh", 100.0, "").contains("with us"))
    }

    @Test fun theFolderIsWhereAShopCanFindIt() {
        assertTrue(Share.folder().absolutePath.endsWith("cc-khata-bills"))
    }
}
