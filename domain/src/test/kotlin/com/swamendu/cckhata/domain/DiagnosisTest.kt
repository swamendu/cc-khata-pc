package com.swamendu.cckhata.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DiagnosisTest {

    private val good = Facts(hubRunning = true, portFree = false, lanAddressCount = 2, selfTestOk = true)

    @Test fun whenEverythingWorksTheVerdictIsTheFirewall() {
        val f = diagnose(good)
        assertTrue(f.all { it.ok }, "every check passes")
        assertTrue(verdict(good).contains("Firewall"), "the remaining suspect is the firewall")
        assertTrue(verdict(good).contains("Private"), "and the network profile")
    }

    @Test fun aStoppedHubSaysSo() {
        val f = diagnose(good.copy(hubRunning = false, selfTestOk = false))
        assertEquals(false, f[0].ok)
        assertTrue(f[0].advice.contains("Connect"))
        assertEquals("Start the hub first.", verdict(good.copy(hubRunning = false, selfTestOk = false)))
    }

    @Test fun aBusyPortIsNamed() {
        val f = diagnose(good.copy(hubRunning = false, portFree = false, selfTestOk = false))
        assertEquals(false, f[1].ok)
        assertTrue(f[1].advice.contains("Another program"))
    }

    @Test fun noNetworkIsTheFirstThingToFix() {
        val f = diagnose(good.copy(lanAddressCount = 0))
        assertEquals(false, f[2].ok)
        assertTrue(verdict(good.copy(lanAddressCount = 0)).contains("shop network"))
    }

    @Test fun aHubThatCannotAnswerItselfIsSuspect() {
        val f = diagnose(good.copy(selfTestOk = false))
        assertEquals(false, f[3].ok)
        assertTrue(verdict(good.copy(selfTestOk = false)).contains("port is taken"))
    }

    @Test fun theFirewallScriptOpensTheRightPort() {
        val s = Firewall.ruleScript(8787)
        assertTrue(s.contains("netsh advfirewall firewall add rule"))
        assertTrue(s.contains("dir=in"), "it is an inbound rule")
        assertTrue(s.contains("action=allow"))
        assertTrue(s.contains("protocol=TCP"))
        assertTrue(s.contains("localport=8787"), "the port the hub listens on")
        assertTrue(s.contains("delete rule"), "the old rule is removed first so it can be run twice")
    }
}
