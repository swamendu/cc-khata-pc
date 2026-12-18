package com.swamendu.cckhata.data

import kotlin.test.Test

/**
 * The pairing string carries the address and the fingerprint together, so a phone never has to
 * believe what the network tells it.
 */
class PairPayloadTest {

    private val findings = StringBuilder()
    private fun fail(what: String, detail: String) { findings.append("  - " + what + ": " + detail + "\n") }
    // a real pin: Base64URL of a SHA-256 digest is exactly 43 characters
    private val pin = "0kc5B0vQl4bUOxoAggFzNSyHHYIOD4qk1EYIuI6bQiM"

    @Test fun theUriCarriesEverythingAPhoneNeeds() {
        val u = PairPayload.uri("192.168.1.42", 8787, "S01", pin, "847291")
        if (!u.startsWith("cckhata://pair?v=1")) fail("the scheme is wrong", u)
        val p = PairPayload.parse(u)
        if (p["h"] != "192.168.1.42") fail("the address did not survive", u)
        if (p["p"] != "8787") fail("the port did not survive", u)
        if (p["id"] != "S01") fail("the hub id did not survive", u)
        if (p["pin"] != pin) fail("the pin did not survive", u)
        if (p["c"] != "847291") fail("the code did not survive", u)
    }

    @Test fun aHexFingerprintIsRefused() {
        var refused = false
        try { PairPayload.uri("h", 1, "S01", "a".repeat(64), "123456") } catch (e: Exception) { refused = true }
        if (!refused) fail("a 64-character hex fingerprint was accepted", "the design says 43-char Base64URL")
    }

    @Test fun aShortCodeIsRefused() {
        var refused = false
        try { PairPayload.uri("h", 1, "S01", pin, "1234") } catch (e: Exception) { refused = true }
        if (!refused) fail("a four-digit code was accepted", "")
    }

    @Test fun anImpossiblePortIsRefused() {
        var refused = false
        try { PairPayload.uri("h", 70000, "S01", pin, "123456") } catch (e: Exception) { refused = true }
        if (!refused) fail("port 70000 was accepted", "")
    }

    @Test fun somethingThatIsNotAPairingCodeIsRefused() {
        var refused = false
        try { PairPayload.parse("https://example.com/") } catch (e: Exception) { refused = true }
        if (!refused) fail("a foreign URL was read as a pairing code", "")
    }

    @Test fun aHostWithSpacesSurvivesTheRoundTrip() {
        val u = PairPayload.uri("shop pc", 8787, "S 01", pin, "123456")
        val p = PairPayload.parse(u)
        if (p["h"] != "shop pc") fail("a host with a space was mangled", p["h"] ?: "")
        if (p["id"] != "S 01") fail("an id with a space was mangled", p["id"] ?: "")
    }

    @kotlin.test.AfterTest fun report() {
        if (findings.isNotEmpty()) {
            java.io.File("build/data-failures.txt").apply { parentFile?.mkdirs() }.appendText(findings.toString())
        }
    }

    @Test fun theSquareSaysHowToTrustTheHub() {
        val u = PairPayload.uri("192.168.1.42", 8787, "S01", pin, "847291")
        if (PairPayload.parse(u)["m"] != "pin") fail("a self-signed hub is not pinned", u)

        // a hub with a real certificate is reached by name and checked the ordinary way
        val c = PairPayload.uri("shop.example.in", 443, "S01", "", "847291", PairPayload.MODE_CA)
        if (PairPayload.parse(c)["m"] != "ca") fail("a named hub is not CA-checked", c)
    }

    @Test fun aCaHubMustBeReachedByName() {
        var refused = false
        try { PairPayload.uri("192.168.1.42", 443, "S01", "", "847291", PairPayload.MODE_CA) }
        catch (e: Exception) { refused = true }
        if (!refused) fail("a bare address was accepted as a CA hub", "a certificate names a host")
    }

    @Test fun anUnknownTrustModeIsRefused() {
        var refused = false
        try { PairPayload.uri("h", 1, "S01", pin, "123456", "trust-me") } catch (e: Exception) { refused = true }
        if (!refused) fail("an invented trust mode was accepted", "")
    }

    @kotlin.test.AfterTest fun reportMode() {
        if (findings.isNotEmpty()) {
            java.io.File("build/data-failures.txt").apply { parentFile?.mkdirs() }.appendText(findings.toString())
        }
    }
}
