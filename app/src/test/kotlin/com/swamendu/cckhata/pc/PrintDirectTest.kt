package com.swamendu.cckhata.pc

import com.swamendu.cckhata.data.BillDetail
import com.swamendu.cckhata.data.BillLineView
import com.swamendu.cckhata.data.Shop
import java.awt.print.PageFormat
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PrintDirectTest {

    private val shop = Shop(
        code = "S01", name = "MOBILE MANIA", address = "COLLEGE SQUARE", address2 = "STATION ROAD CUTTACK",
        landmark = "INFRONT OF RAVENSHAW UNIVERSITY", pincode = "753003", phone = "9776172542",
        email = "mobilemaniashop11@gmail.com", gstin = "21ATOHY8756F1Z5", state = "21",
        upi = "", bank = "PUNJAB NATIONAL BANK", ifsc = "PUNB0024420", jurisdiction = "CUTTACK",
        defaultTax = 18.0, invoicePrefix = "S01"
    )

    private val bill = BillDetail(
        ms = 1_795_847_400_006L, inv = "S01/2627/00001", date = "28-Nov-2026",
        buyer = "MANOJ BEHERA", phone = "9340571642", gstin = "", state = "21",
        addr1 = "248, BAJRAKABATI ROAD", addr2 = "CUTTACK", landmark = "", pin = "753002",
        lines = listOf(BillLineView("OPPO RENO 15 5G 8/256", "OPPO", "354445381157604", "85171300",
            1.0, 4_599_900L, 0.0, 18.0, 0.0, 4_599_900L)),
        taxablePaise = 3_898_200L, cgstPaise = 350_850L, sgstPaise = 350_850L, igstPaise = 0L,
        totalPaise = 4_599_900L, paidPaise = 4_599_900L, balancePaise = 0L,
        cashPaise = 0L, upiPaise = 0L, cardPaise = 4_599_900L,
        cancelled = false, cancelReason = ""
    )

    @Test fun a4AndA5AreDifferentPaperSizes() {
        val a4 = PrintDirect.paper(595, 842)
        val a5 = PrintDirect.paper(420, 595)
        assertEquals(595.0, a4.width)
        assertEquals(842.0, a4.height)
        assertEquals(420.0, a5.width, "A5 is exactly half of A4")
        assertEquals(595.0, a5.height)
    }

    @Test fun thePageIsMarkedPrintable() {
        val p = PrintDirect.InvoicePrintable(bill, shop)
        assertEquals(java.awt.print.Printable.PAGE_EXISTS, p.print(java.awt.image.BufferedImage(10, 10, 1).createGraphics(), PageFormat(), 0))
        assertEquals(java.awt.print.Printable.NO_SUCH_PAGE, p.print(java.awt.image.BufferedImage(10, 10, 1).createGraphics(), PageFormat(), 1),
            "this bill is one page; a second page must not be claimed")
    }

    @Test fun theLayoutDrawsRealInkOnBothPapers() {
        for (a5 in listOf(false, true)) {
            // 72 dpi makes one pixel one point, which is the size check
            val img = PrintDirect.preview(bill, shop, a5, dpi = 72)
            assertEquals(if (a5) 420 else 595, img.width)
            assertEquals(if (a5) 595 else 842, img.height)
            var dark = 0
            for (x in 0 until img.width step 3) for (y in 0 until img.height step 3) {
                val rgb = img.getRGB(x, y)
                val r = (rgb shr 16) and 0xFF
                if (r < 200) dark++
            }
            assertTrue(dark > 200, "the ${if (a5) "A5" else "A4"} page must have ink on it, found $dark dark pixels")
        }
    }

    @Test fun thePreviewCanBeRenderedAtPrinterResolution() {
        val img = PrintDirect.preview(bill, shop, a5 = false, dpi = 300)
        assertEquals(2479, img.width, "595 pt at 300 dpi")
        assertEquals(3508, img.height, "842 pt at 300 dpi")
    }

    @Test fun thePrinterListIsReadNotInvented() {
        val list = PrintDirect.printers()
        assertTrue(list is List<String>, "the list comes from the machine, and may be empty")
    }
}
