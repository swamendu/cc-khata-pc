package com.swamendu.cckhata.data

import kotlin.test.Test

/**
 * The mode decides what a phone checks, so a half-filled mode is refused rather than half-used.
 */
class HubModeTest {

    private val findings = StringBuilder()
    private fun fail(what: String, detail: String) { findings.append("  - " + what + ": " + detail + "\n") }

    @Test fun aLanHubIsPinnedAndNeedsNothingElse() {
        val c = HubMode.Config()
        if (HubMode.validate(c).isNotEmpty()) fail("a plain LAN hub was refused", HubMode.validate(c).toString())
        if (c.trust != "pin") fail("a LAN hub is not pinned", c.trust)
    }

    @Test fun aHostedHubIsCheckedTheOrdinaryWay() {
        val c = HubMode.Config(HubMode.HOSTED, "shop.example.in", 443, "/etc/cckhata/hub.p12")
        if (HubMode.validate(c).isNotEmpty()) fail("a complete hosted hub was refused", HubMode.validate(c).toString())
        if (c.trust != "ca") fail("a hosted hub is not CA-checked", c.trust)
    }

    @Test fun aHostedHubWithNoNameIsRefused() {
        val c = HubMode.Config(HubMode.HOSTED, "", 443, "/k.p12")
        if (HubMode.validate(c).isEmpty()) fail("a nameless hosted hub was accepted", "nothing would be checked")
    }

    @Test fun aHostedHubAtABareAddressIsRefused() {
        val c = HubMode.Config(HubMode.HOSTED, "203.0.113.9", 443, "/k.p12")
        if (HubMode.validate(c).isEmpty()) fail("an address was accepted as a host name", "a certificate names a host")
    }

    @Test fun aHostedHubWithNoCertificateIsRefused() {
        val c = HubMode.Config(HubMode.HOSTED, "shop.example.in", 443, "")
        if (HubMode.validate(c).isEmpty()) fail("a hosted hub with no certificate was accepted", "")
    }

    @Test fun anInventedModeIsRefused() {
        val c = HubMode.Config("cloud", "shop.example.in", 443, "/k.p12")
        if (HubMode.validate(c).isEmpty()) fail("an invented mode was accepted", "")
    }

    @Test fun theSquareCarriesTheNameNotTheAddressWhenHosted() {
        val hosted = HubMode.Config(HubMode.HOSTED, "shop.example.in", 443, "/k.p12")
        if (HubMode.pairingHost(hosted, "192.168.1.42") != "shop.example.in") {
            fail("a hosted hub advertised its local address", HubMode.pairingHost(hosted, "192.168.1.42"))
        }
        if (HubMode.pairingHost(HubMode.Config(), "192.168.1.42") != "192.168.1.42") {
            fail("a LAN hub did not advertise its address", "")
        }
    }

    @kotlin.test.AfterTest fun report() {
        if (findings.isNotEmpty()) {
            java.io.File("build/data-failures.txt").apply { parentFile?.mkdirs() }.appendText(findings.toString())
        }
    }
}
