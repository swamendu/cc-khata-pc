package com.swamendu.cckhata.pc

import com.swamendu.cckhata.data.Db
import com.swamendu.cckhata.data.marginTotals
import com.swamendu.cckhata.domain.Pairing
import io.ktor.http.ContentType
import io.ktor.server.application.call
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.receiveText
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import java.net.Inet4Address
import java.net.NetworkInterface

/**
 * The hub: a small HTTP server inside the till, so a phone on the shop's own network can talk to
 * the same data. It is not on the internet, it is not a cloud service, and it answers only to a
 * device that read the pairing code off this screen.
 */
class Hub(private val db: Db) {

    private var server: EmbeddedServer<*, *>? = null
    private val tokens = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    @Volatile var code: String = Pairing.newCode()
        private set
    @Volatile var port: Int = 0
        private set

    val isRunning: Boolean get() = server != null
    val devices: Int get() = tokens.size

    /** Restarts the code. Every device paired with the old one keeps its token. */
    fun newCode(): String {
        code = Pairing.newCode()
        return code
    }

    fun start(requestedPort: Int = DEFAULT_PORT): Int {
        if (server != null) return port
        val s = embeddedServer(CIO, port = requestedPort, host = "0.0.0.0") {
            routing {
                get("/health") {
                    call.respondText(
                        "{\"ok\":true,\"app\":\"cc-khata-pc\",\"version\":\"" + APP_VERSION + "\"}",
                        ContentType.Application.Json
                    )
                }

                post("/pair") {
                    val body = call.receiveText()
                    val given = field(body, "code")
                    if (!Pairing.matches(given, code)) {
                        call.respondText("{\"error\":\"wrong code\"}", ContentType.Application.Json,
                            io.ktor.http.HttpStatusCode.Forbidden)
                    } else {
                        val t = Pairing.newToken()
                        tokens.add(t)
                        call.respondText("{\"token\":\"" + t + "\"}", ContentType.Application.Json)
                    }
                }

                get("/summary") {
                    if (!authorised(call.request.headers["Authorization"])) {
                        call.respondText("{\"error\":\"pair first\"}", ContentType.Application.Json,
                            io.ktor.http.HttpStatusCode.Unauthorized)
                    } else {
                        val to = System.currentTimeMillis() + 86_400_000L
                        val from = to - 30L * 86_400_000L
                        val m = marginTotals(db, from, to)
                        call.respondText(
                            "{\"sales\":" + m.sales + ",\"cogs\":" + m.cogs +
                                ",\"scheme\":" + m.scheme + ",\"net\":" + m.net + "}",
                            ContentType.Application.Json
                        )
                    }
                }

                get("/bills") {
                    if (!authorised(call.request.headers["Authorization"])) {
                        call.respondText("{\"error\":\"pair first\"}", ContentType.Application.Json,
                            io.ktor.http.HttpStatusCode.Unauthorized)
                    } else {
                        val bills = Repo.recentBills(db, 50)
                        val json = bills.joinToString(",", "[", "]") { b ->
                            "{\"inv\":\"" + b.inv + "\",\"date\":\"" + b.date +
                                "\",\"total\":" + b.total + ",\"buyer\":\"" + b.buyer + "\"}"
                        }
                        call.respondText(json, ContentType.Application.Json)
                    }
                }
            }
        }
        s.start(wait = false)
        server = s
        port = requestedPort
        return port
    }

    fun stop() {
        try { server?.stop(1000, 3000) } catch (e: Exception) { }
        server = null
    }

    private fun authorised(header: String?): Boolean {
        val t = header?.removePrefix("Bearer ")?.trim() ?: return false
        return tokens.contains(t)
    }

    private fun field(body: String, key: String): String {
        val m = Regex("\"" + key + "\"\\s*:\\s*\"([^\"]*)\"").find(body) ?: return ""
        return m.groupValues[1]
    }

    companion object {
        const val DEFAULT_PORT = 8787

        /** Every IPv4 address this machine answers on, so the screen can show the right one. */
        fun lanAddresses(): List<String> = try {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { it.inetAddresses.toList() }
                .filterIsInstance<Inet4Address>()
                .map { it.hostAddress }
                .filter { !it.startsWith("169.254.") }
        } catch (e: Exception) { emptyList() }
    }
}
