package com.swamendu.cckhata.pc

import com.swamendu.cckhata.data.Db
import com.swamendu.cckhata.data.Devices
import com.swamendu.cckhata.data.marginTotals
import com.swamendu.cckhata.domain.Pairing
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.receiveText
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import org.json.JSONArray
import org.json.JSONObject
import java.net.Inet4Address
import java.net.NetworkInterface

/**
 * The hub: a small HTTP server inside the till, so a phone on the shop's own network can talk to
 * the same data. It is not on the internet, it is not a cloud service, and it answers only to a
 * device that read the pairing code off this screen.
 *
 * Every response is built with a JSON writer, never by pasting strings together: a buyer called
 * "Ramesh "Boss"" must not be able to break the reply.
 */
class Hub(private val db: Db) {

    private var server: EmbeddedServer<*, *>? = null

    @Volatile var code: String = Pairing.newCode()
        private set

    @Volatile var port: Int = DEFAULT_PORT
        private set

    val isRunning: Boolean get() = server != null
    val devices: Int get() = Devices.active(db)

    fun newCode(): String {
        code = Pairing.newCode()
        return code
    }

    fun start(requestedPort: Int = DEFAULT_PORT): Int {
        if (server != null) return port
        val s = embeddedServer(CIO, port = requestedPort, host = "0.0.0.0") {
            routing {

                get("/health") {
                    val o = JSONObject()
                    o.put("ok", true)
                    o.put("app", "cc-khata-pc")
                    o.put("version", APP_VERSION)
                    call.respondText(o.toString(), ContentType.Application.Json)
                }

                post("/pair") {
                    val body = call.receiveText()
                    val given = try { JSONObject(body).optString("code", "") } catch (e: Exception) { "" }
                    val name = try { JSONObject(body).optString("device", "phone") } catch (e: Exception) { "phone" }
                    if (!Pairing.matches(given, code)) {
                        val o = JSONObject(); o.put("error", "wrong code")
                        call.respondText(o.toString(), ContentType.Application.Json, HttpStatusCode.Forbidden)
                    } else {
                        val token = Pairing.newToken()
                        Devices.pair(db, name, token)
                        val o = JSONObject(); o.put("token", token); o.put("name", name)
                        call.respondText(o.toString(), ContentType.Application.Json)
                    }
                }

                get("/summary") {
                    val dev = authorised(call.request.headers["Authorization"])
                    if (dev == null) {
                        val o = JSONObject(); o.put("error", "pair first")
                        call.respondText(o.toString(), ContentType.Application.Json, HttpStatusCode.Unauthorized)
                    } else {
                        val to = System.currentTimeMillis() + 86_400_000L
                        val from = to - 30L * 86_400_000L
                        val m = marginTotals(db, from, to)
                        val o = JSONObject()
                        o.put("sales", m.sales)
                        o.put("cogs", m.cogs)
                        o.put("scheme", m.scheme)
                        o.put("net", m.net)
                        call.respondText(o.toString(), ContentType.Application.Json)
                    }
                }

                get("/bills") {
                    val dev = authorised(call.request.headers["Authorization"])
                    if (dev == null) {
                        val o = JSONObject(); o.put("error", "pair first")
                        call.respondText(o.toString(), ContentType.Application.Json, HttpStatusCode.Unauthorized)
                    } else {
                        val arr = JSONArray()
                        for (b in Repo.recentBills(db, 50)) {
                            val o = JSONObject()
                            o.put("inv", b.inv)
                            o.put("date", b.date)
                            o.put("total", b.total)
                            o.put("buyer", b.buyer)
                            arr.put(o)
                        }
                        call.respondText(arr.toString(), ContentType.Application.Json)
                    }
                }

                get("/devices") {
                    val dev = authorised(call.request.headers["Authorization"])
                    if (dev == null) {
                        val o = JSONObject(); o.put("error", "pair first")
                        call.respondText(o.toString(), ContentType.Application.Json, HttpStatusCode.Unauthorized)
                    } else {
                        val arr = JSONArray()
                        for (d in Devices.list(db)) {
                            val o = JSONObject()
                            o.put("name", d.name)
                            o.put("pairedMs", d.pairedMs)
                            o.put("lastSeenMs", d.lastSeenMs)
                            o.put("revoked", d.revoked)
                            arr.put(o)
                        }
                        call.respondText(arr.toString(), ContentType.Application.Json)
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

    /** The device behind this header, or null. Also records that it was seen. */
    private fun authorised(header: String?): com.swamendu.cckhata.data.DeviceRow? {
        val t = header?.removePrefix("Bearer ")?.trim() ?: return null
        val dev = Devices.find(db, t) ?: return null
        Devices.touch(db, dev.id)
        return dev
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
