package com.swamendu.cckhata.pc

import com.swamendu.cckhata.domain.Facts
import com.swamendu.cckhata.domain.Firewall
import java.io.File
import java.net.ServerSocket
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/**
 * The connection doctor. It gathers four facts about this machine and hands them to the pure
 * diagnosis in domain/Diagnosis.kt, so what the shop is told is tested even though the sockets
 * are not.
 */
object Doctor {

    fun facts(hub: Hub, port: Int): Facts = Facts(
        hubRunning = hub.isRunning,
        portFree = portFree(port),
        lanAddressCount = Hub.lanAddresses().size,
        selfTestOk = selfTest(port)
    )

    /** Can this machine bind the port? If the hub already holds it, that is not a fault. */
    fun portFree(port: Int): Boolean = try {
        ServerSocket(port).use { true }
    } catch (e: Exception) {
        false
    }

    /** Ask the hub on loopback. If this fails while the hub says it is running, something else has the port. */
    fun selfTest(port: Int): Boolean = try {
        val c = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build()
        val r = c.send(
            HttpRequest.newBuilder(URI("http://127.0.0.1:" + port + "/health"))
                .timeout(Duration.ofSeconds(2)).GET().build(),
            HttpResponse.BodyHandlers.ofString()
        )
        r.statusCode() == 200
    } catch (e: Exception) {
        false
    }

    /**
     * Opens the port once, with administrator rights. Windows shows its own consent prompt; the
     * app never asks for elevation at startup.
     */
    fun allowThroughFirewall(port: Int): String = try {
        val bat = File(System.getProperty("java.io.tmpdir"), "cckhata-firewall.bat")
        bat.writeText(Firewall.ruleScript(port), Charsets.US_ASCII)
        val p = ProcessBuilder(
            "powershell", "-NoProfile", "-Command",
            "Start-Process -FilePath '" + bat.absolutePath + "' -Verb RunAs -Wait"
        ).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText().trim()
        val code = p.waitFor()
        if (code != 0) "Windows refused the change: " + out
        else "The firewall now allows port " + port
    } catch (e: Exception) {
        "Could not run the firewall change: " + (e.message ?: e.toString())
    }
}
