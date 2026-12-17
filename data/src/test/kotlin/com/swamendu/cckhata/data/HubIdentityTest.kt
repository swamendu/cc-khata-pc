package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test

/**
 * The hub keeps one identity.
 *
 * Before this, every start made a new key, so a phone that had pinned yesterday's fingerprint was
 * refused this morning and the shopkeeper saw only "cannot connect".
 */
class HubIdentityTest {

    private val root: File = File.createTempFile("cckhata-tls", "").also { it.delete(); it.mkdirs() }
    private val findings = StringBuilder()

    @AfterTest fun cleanUp() {
        if (findings.isNotEmpty()) {
            File("build/data-failures.txt").apply { parentFile?.mkdirs() }.appendText(findings.toString())
        }
        root.deleteRecursively()
    }

    private fun fail(what: String, detail: String) { findings.append("  - " + what + ": " + detail + "\n") }

    @Test fun theSamePinComesBackOnEveryStart() {
        val a = HubIdentity.ensure(root)
        if (!a.created) fail("the first call did not create the identity", "")
        val b = HubIdentity.ensure(root)
        if (b.created) fail("the second call made a new identity", "the pin would change on every restart")
        if (a.pin != b.pin) fail("the pin changed between starts", a.pin + " vs " + b.pin)
    }

    @Test fun thePinIsTheFortyThreeCharactersAPhoneRemembers() {
        val i = HubIdentity.ensure(root)
        if (i.pin.length != 43) fail("the pin is not 43 characters", i.pin + " (" + i.pin.length + ")")
        if (i.pin.contains("=") || i.pin.contains("+") || i.pin.contains("/")) {
            fail("the pin is not Base64URL", i.pin)
        }
    }

    @Test fun aNearlyExpiredCertificateIsReSignedWithTheSameKey() {
        val dir = File(root, "renew")
        val now = 1_780_000_000_000L
        val first = HubIdentity.ensure(dir, now = now)
        // nine years and eleven months later: inside the ninety-day window
        val later = now + (HubIdentity.DAYS - 30L) * 86_400_000L
        val again = HubIdentity.ensure(dir, now = later)
        if (!again.reSigned) fail("an expiring certificate was not re-signed", "")
        if (again.pin != first.pin) {
            fail("re-signing changed the pin", "every paired phone would have to pair again")
        }
        if (HubIdentity.daysLeft(again.keystore, later) < 3600) fail("the new certificate is not long-lived", "")
    }

    @Test fun aKeystoreThatCannotBeOpenedIsMovedAsideNotDeleted() {
        val dir = File(root, "broken")
        HubIdentity.ensure(dir)
        File(dir, "hub.p12").writeBytes(byteArrayOf(1, 2, 3, 4))
        val again = HubIdentity.ensure(dir)
        if (!again.created) fail("a broken keystore was not replaced", "")
        val aside = dir.listFiles()?.count { it.name.contains("unreadable") } ?: 0
        if (aside < 1) fail("the unreadable keystore was deleted rather than kept", "the shop loses its old key silently")
    }

    @Test fun theKeystoreIsWrittenWholeOrNotAtAll() {
        val dir = File(root, "atomic")
        HubIdentity.ensure(dir)
        val strays = dir.listFiles()?.count { it.name.endsWith(".tmp") } ?: 0
        if (strays != 0) fail("temporary files were left behind", strays.toString())
    }
}
