package com.swamendu.cckhata.domain

data class Facts(
    val hubRunning: Boolean,
    val portFree: Boolean,
    val lanAddressCount: Int,
    val selfTestOk: Boolean
)

data class Finding(val name: String, val ok: Boolean, val advice: String)

/**
 * When a phone cannot reach the till, the shop needs an answer, not a log file.
 *
 * These are the four things that actually go wrong, in the order they go wrong. The last one -
 * "everything works here but the phone cannot see it" - is almost always Windows Firewall or a
 * Wi-Fi network set to Public, and that is what the advice says.
 */
fun diagnose(f: Facts): List<Finding> = listOf(
    Finding(
        "The hub is running",
        f.hubRunning,
        if (f.hubRunning) "Listening." else "Press Connect on the Hub screen."
    ),
    Finding(
        "The port is free",
        f.hubRunning || f.portFree,
        if (f.hubRunning || f.portFree) "Port " + "usable."
        else "Another program is using this port. Change it on the Hub screen."
    ),
    Finding(
        "This PC has a network address",
        f.lanAddressCount > 0,
        if (f.lanAddressCount > 0) f.lanAddressCount.toString() + " address(es) found."
        else "No network address. Check the cable or the Wi-Fi before anything else."
    ),
    Finding(
        "It answers on this machine",
        f.selfTestOk,
        if (f.selfTestOk) "The hub replied to its own request."
        else "The hub did not answer on 127.0.0.1. If it says it is running, something else holds the port."
    )
)

/** The one thing to try next, in plain words. */
fun verdict(f: Facts): String = when {
    !f.hubRunning -> "Start the hub first."
    f.lanAddressCount == 0 -> "Connect this PC to the shop network."
    !f.selfTestOk -> "The port is taken by another program - change the port and try again."
    else -> "The till is answering. If the phone still cannot see it, allow the app through " +
        "Windows Firewall, and set the shop Wi-Fi network to Private rather than Public."
}

/** The script that opens the port. It is run once, with administrator rights, never at startup. */
object Firewall {
    const val RULE_NAME = "cc khata hub"

    fun ruleScript(port: Int): String = buildString {
        append("netsh advfirewall firewall delete rule name=\"").append(RULE_NAME).append("\" >nul 2>&1\r\n")
        append("netsh advfirewall firewall add rule name=\"").append(RULE_NAME)
        append("\" dir=in action=allow protocol=TCP localport=").append(port).append("\r\n")
    }
}
