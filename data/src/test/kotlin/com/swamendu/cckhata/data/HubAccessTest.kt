package com.swamendu.cckhata.data

import com.swamendu.cckhata.domain.Role
import kotlin.test.Test

/**
 * The phone draws the button; the PC decides whether the call is allowed.
 *
 * A client that is merely hidden from a screen is not a client that is forbidden, so every route
 * asks HubAccess first and refuses with a sentence a shopkeeper can act on.
 */
class HubAccessTest {

    private val findings = StringBuilder()

    private fun fail(what: String, detail: String) { findings.append("  - " + what + ": " + detail + "\n") }

    @Test fun onlyTheOwnerOrAClusterManagerDecidesADiscount() {
        val call = HubAccess.Call.DECIDE_DISCOUNT
        if (!HubAccess.allowed(Role.OWNER, call)) fail("the owner cannot decide a discount", "")
        if (!HubAccess.allowed(Role.CLUSTER_MANAGER, call)) fail("a cluster manager cannot decide", "")
        for (r in listOf(Role.MANAGER, Role.CASHIER, Role.AUDITOR, Role.DATA_ENTRY)) {
            if (HubAccess.allowed(r, call)) fail(r.label + " was allowed to decide a discount", "the gate is open")
        }
    }

    @Test fun theFloorMayPrepareAQuoteButTheAuditorMayNot() {
        if (!HubAccess.allowed(Role.CASHIER, HubAccess.Call.WRITE_QUOTE)) fail("a cashier cannot prepare a quote", "")
        if (!HubAccess.allowed(Role.MANAGER, HubAccess.Call.WRITE_QUOTE)) fail("a manager cannot prepare a quote", "")
        if (HubAccess.allowed(Role.AUDITOR, HubAccess.Call.WRITE_QUOTE)) fail("an auditor could write a quote", "")
    }

    @Test fun onlyTheOwnerSeesThePairedPhones() {
        if (!HubAccess.allowed(Role.OWNER, HubAccess.Call.READ_DEVICES)) fail("the owner cannot see his phones", "")
        for (r in listOf(Role.CLUSTER_MANAGER, Role.MANAGER, Role.CASHIER, Role.AUDITOR)) {
            if (HubAccess.allowed(r, HubAccess.Call.READ_DEVICES)) fail(r.label + " could read the device list", "")
        }
    }

    @Test fun anyonePairedMayReadTheShopsOwnFigures() {
        for (r in Role.entries) {
            if (!HubAccess.allowed(r, HubAccess.Call.READ_SUMMARY)) fail(r.label + " cannot read the summary", "")
            if (!HubAccess.allowed(r, HubAccess.Call.READ_BILLS)) fail(r.label + " cannot read the bills", "")
        }
    }

    @Test fun everyRefusalIsASentenceAPersonCanActOn() {
        for (r in Role.entries) for (c in HubAccess.Call.entries) {
            val s = HubAccess.refusal(r, c)
            if (s.isBlank()) fail("an empty refusal", r.label + " / " + c.name)
            if (s.length < 20) fail("a refusal too short to act on", s)
            if (s.contains("null")) fail("a refusal with a hole in it", s)
        }
    }

    @Test fun anUnknownRoleBecomesTheNarrowestOne() {
        if (HubAccess.roleOf("SOMETHING_ELSE") != Role.CASHIER) fail("an unknown role was not narrowed", "")
        if (HubAccess.roleOf(null) != Role.CASHIER) fail("a null role was not narrowed", "")
        if (HubAccess.roleOf("OWNER") != Role.OWNER) fail("a known role was not read", "")
    }

    @kotlin.test.AfterTest fun report() {
        if (findings.isNotEmpty()) {
            java.io.File("build/data-failures.txt").apply { parentFile?.mkdirs() }.appendText(findings.toString())
        }
    }
}
