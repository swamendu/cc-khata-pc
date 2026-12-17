package com.swamendu.cckhata.data

import kotlin.test.Test

/**
 * A paired phone is not trusted forever.
 *
 * Its token used to work until somebody remembered to revoke it. A phone lost in March still read
 * the day's takings in December.
 */
class DeviceTrustTest {

    private val findings = StringBuilder()
    private fun fail(what: String, detail: String) { findings.append("  - " + what + ": " + detail + "\n") }

    @Test fun ninetyDaysOfSilenceEndsAToken() {
        val now = 1_780_000_000_000L
        val day = 86_400_000L
        if (DeviceTrust.isStale(now - 89 * day, now)) fail("a phone silent 89 days was refused", "")
        if (!DeviceTrust.isStale(now - 91 * day, now)) fail("a phone silent 91 days still works", "a lost phone keeps reading")
        if (!DeviceTrust.isStale(0L, now)) fail("a device with no last-seen was trusted", "")
    }

    @Test fun theHubSaysNothingAboutItself() {
        val h = DeviceTrust.health()
        if (h.size != 1) fail("the hub announces " + h.size + " facts", h.toString())
        if (h["status"] != "ok") fail("health does not say ok", h.toString())
        for (leak in listOf("app", "version", "name", "build")) {
            if (h.containsKey(leak)) fail("health leaks " + leak, h.toString())
        }
    }

    @kotlin.test.AfterTest fun report() {
        if (findings.isNotEmpty()) {
            java.io.File("build/data-failures.txt").apply { parentFile?.mkdirs() }.appendText(findings.toString())
        }
    }
}
