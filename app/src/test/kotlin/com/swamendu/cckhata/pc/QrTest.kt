package com.swamendu.cckhata.pc

import java.io.ByteArrayInputStream
import java.util.Base64
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The payment code on the bill.
 *
 * The link is ported from the Android app's `upiLink`, so a code printed on a phone and a code
 * printed on a counter tell the bank the same thing. The picture is ZXing, the same encoder.
 */
class QrTest {

    @Test fun theLinkIsTheOneTheAndroidAppBuilds() {
        val link = Qr.upiLink("mobilemania@okhdfcbank", "Mobile Mania", 18000.0, "Bill S01/2627/00001")
        assertEquals(
            "upi://pay?pa=mobilemania%40okhdfcbank&pn=Mobile%20Mania&am=18000.00&cu=INR&tn=Bill%20S01%2F2627%2F00001",
            link
        )
    }

    @Test fun theAmountAlwaysCarriesTwoDecimals() {
        assertTrue(Qr.upiLink("a@b", "S", 1.5, "x").contains("am=1.50"))
        assertTrue(Qr.upiLink("a@b", "S", 1234.567, "x").contains("am=1234.57"))
    }

    @Test fun aShopWithNoNameStillGetsAValidLink() {
        assertTrue(Qr.upiLink("a@b", "  ", 10.0, "x").contains("pn=cc%20khata"))
    }

    @Test fun noSpaceEverReachesTheLink() {
        val link = Qr.upiLink("a@b", "Mobile Mania", 10.0, "Bill 1")
        assertFalse(link.contains(" "), link)
    }

    @Test fun thePictureIsARealPngOfTheRightSize() {
        val uri = Qr.pngDataUri("upi://pay?pa=a@b&am=10.00", 200)
        assertTrue(uri.startsWith("data:image/png;base64,"), "a browser can read it")
        val bytes = Base64.getDecoder().decode(uri.substringAfter("base64,"))
        val img = ImageIO.read(ByteArrayInputStream(bytes))
        assertEquals(200, img.width)
        assertEquals(200, img.height)
    }

    @Test fun theMatrixHasBothColours() {
        val m = Qr.matrix("upi://pay?pa=a@b&am=10.00", 200)
        val flat = m.flatMap { it.toList() }
        assertTrue(flat.any { it }, "there are dark modules")
        assertTrue(flat.any { !it }, "and light ones")
        // a scanner locks on to the three corner finder patterns, which are identical squares
        assertTrue(m.size >= 21, "a QR is at least 21 modules across, got " + m.size)
        assertEquals(m.size, m[0].size, "and it is square")
        fun corner(oy: Int, ox: Int): List<Boolean> =
            (0 until 7).flatMap { y -> (0 until 7).map { x -> m[oy + y][ox + x] } }
        assertEquals(corner(0, 0), corner(0, m.size - 7), "the top corners carry the same finder")
        assertEquals(corner(0, 0), corner(m.size - 7, 0), "and so does the bottom left")
    }

    @Test fun theInvoiceCarriesTheCodeWhenTheShopHasAUpiId() {
        val html = InvoiceA4.render(InvoiceA4Test.sampleBill(),
            InvoiceA4Test.sampleShop(upi = "mobilemania@okhdfcbank"), showQr = true)
        assertTrue(html.contains("data:image/png;base64,"), "the code is on the page")
        assertTrue(html.contains("Pay by UPI"), "and says what it is for")
        assertTrue(html.contains("mobilemania@okhdfcbank"), "with the id in words beside it")
    }

    @Test fun aShopWithNoUpiIdGetsNoCode() {
        val html = InvoiceA4.render(InvoiceA4Test.sampleBill(), InvoiceA4Test.sampleShop(upi = ""), showQr = true)
        assertFalse(html.contains("data:image/png;base64,"), "no id, no code")
        assertFalse(html.contains("Pay by UPI"))
    }

    @Test fun theSwitchOffMeansNoCodeEvenWhenTheShopHasAUpiId() {
        val html = InvoiceA4.render(InvoiceA4Test.sampleBill(),
            InvoiceA4Test.sampleShop(upi = "mobilemania@okhdfcbank"), showQr = false)
        assertFalse(html.contains("data:image/png;base64,"), "the switch is off, so the bill carries nothing")
        assertFalse(html.contains("Pay by UPI"))
    }

    @Test fun aCancelledBillCarriesNoPaymentCode() {
        val html = InvoiceA4.render(
            InvoiceA4Test.sampleBill().copy(cancelled = true, cancelReason = "returned"),
            InvoiceA4Test.sampleShop(upi = "mobilemania@okhdfcbank"), showQr = true
        )
        assertFalse(html.contains("Pay by UPI"), "you cannot pay a cancelled bill")
    }
}
