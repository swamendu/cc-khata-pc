package com.swamendu.cckhata.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ShareTest {

    @Test fun aTenDigitNumberGetsTheCountryCode() {
        val url = Share.whatsappUrl("9820000001", "hi")
        assertTrue(url.startsWith("https://wa.me/919820000001?text="), url)
    }

    @Test fun aNumberAlreadyCarryingNinetyOneIsNotDoubled() {
        assertTrue(Share.whatsappUrl("919820000001", "hi").contains("wa.me/919820000001?"))
    }

    @Test fun spacesAndNewlinesSurviveTheLink() {
        val url = Share.whatsappUrl("9820000001", "Hello Ramesh,\nTotal: \u20B9 11,800")
        assertTrue(url.contains("%20"), "a space is encoded")
        assertTrue(url.contains("%0A"), "a newline is encoded")
        assertTrue(url.contains("%E2%82%B9"), "the rupee sign is encoded in UTF-8")
        assertTrue(!url.contains(" "), "no raw space may reach the link")
    }

    @Test fun theBillMessageReadsLikeThePhoneSendsIt() {
        val msg = Share.billMessage("Ramesh", "MOBILE MANIA", "S01/2627/00001", "10-Dec-2026", "\u20B9 11,800.00")
        assertTrue(msg.startsWith("Hello Ramesh,"))
        assertTrue(msg.contains("MOBILE MANIA"))
        assertTrue(msg.contains("S01/2627/00001"))
        assertTrue(msg.contains("11,800.00"))
    }

    @Test fun aNamelessBuyerIsStillGreeted() {
        assertTrue(Share.billMessage("", "M", "I", "d", "t").startsWith("Hello there,"))
    }

    @Test fun theUpiIdIsIncludedWhenThereIsOne() {
        val msg = Share.billMessage("R", "M", "I", "d", "t", upi = "shop@okhdfcbank")
        assertTrue(msg.contains("UPI: shop@okhdfcbank"))
    }
}
