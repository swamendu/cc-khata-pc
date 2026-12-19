package com.swamendu.cckhata.pc

import com.swamendu.cckhata.data.Db
import com.swamendu.cckhata.data.Devices
import com.swamendu.cckhata.data.HubAccess
import com.swamendu.cckhata.data.marginTotals
import com.swamendu.cckhata.domain.PairResult
import com.swamendu.cckhata.domain.Pairing
import com.swamendu.cckhata.domain.PairingCode
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.netty.Netty
import io.ktor.server.engine.EmbeddedServer
import com.swamendu.cckhata.data.Tls
import io.ktor.server.application.ServerConfig
import io.ktor.server.application.serverConfig
import io.ktor.server.engine.embeddedServer
import io.ktor.server.engine.sslConnector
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
    /** True when this hub runs at a name with an authority's certificate, not on the counter PC. */
    var hosted: Boolean = false
        private set

    @Volatile var pairing: PairingCode = PairingCode()
        private set

    val code: String get() = pairing.code

    @Volatile var port: Int = DEFAULT_PORT
        private set

    /** True when the hub is serving HTTPS. */
    @Volatile var tlsOn: Boolean = false
        private set

    val isRunning: Boolean get() = server != null
    val devices: Int get() = Devices.active(db)

    fun newCode(): String {
        pairing = PairingCode()
        return pairing.code
    }

    /**
     * Starts the hub.
     *
     * With [useTls] the hub serves HTTPS only, using a certificate it signs for itself and which
     * the phone accepts when it pairs. Without it, plain HTTP on the shop's own network.
     */
    fun start(requestedPort: Int = DEFAULT_PORT, useTls: Boolean = false): Int {
        if (server != null) return port
        val s = if (!useTls) {
            embeddedServer(Netty, port = requestedPort, host = "0.0.0.0") { routes() }
        } else {
            // the key is kept across restarts, so the fingerprint a phone pinned yesterday is the
            // same fingerprint it meets today
            val identity = com.swamendu.cckhata.data.HubIdentity.ensure()
            identityRef = identity
            val ks = identity.keystore
            val ksPassword = identity.password
            val config: ServerConfig = serverConfig { module { routes() } }
            embeddedServer(Netty, config) {
                sslConnector(ks, com.swamendu.cckhata.data.HubIdentity.ALIAS,
                    { ksPassword.toCharArray() },
                    { ksPassword.toCharArray() }) {
                    host = "0.0.0.0"
                    port = requestedPort
                }
            }
        }
        s.start(wait = false)
        server = s
        port = requestedPort
        tlsOn = useTls
        return port
    }

    private fun io.ktor.server.application.Application.routes() {
            routing {

                // says it is alive and nothing else: a version on an open port is a gift to a scanner
                get("/health") {
                    val o = JSONObject()
                    for ((k, v) in com.swamendu.cckhata.data.DeviceTrust.health()) o.put(k, v)
                    call.respondText(o.toString(), ContentType.Application.Json)
                }

                post("/pair") {
                    val body = call.receiveText()
                    val given = try { JSONObject(body).optString("code", "") } catch (e: Exception) { "" }
                    val name = try { JSONObject(body).optString("device", "phone") } catch (e: Exception) { "phone" }
                    val result = pairing.tryUse(given)
                    if (result != PairResult.ACCEPTED) {
                        val o = JSONObject()
                        o.put("error", when (result) {
                            PairResult.LOCKED -> "too many wrong tries - press new pairing code"
                            PairResult.EXPIRED -> "the code has expired - press new pairing code"
                            else -> "wrong code"
                        })
                        val status = if (result == PairResult.LOCKED) HttpStatusCode.TooManyRequests
                                     else HttpStatusCode.Forbidden
                        call.respondText(o.toString(), ContentType.Application.Json, status)
                    } else {
                        val token = Pairing.newToken()
                        val role = com.swamendu.cckhata.domain.Role.CASHIER
                        Devices.pair(db, name, token)
                        // the phone is told who it is, so it opens the right screen instead of guessing
                        val me = com.swamendu.cckhata.data.WhoAmI.of(db, name, role)
                        val o = JSONObject()
                        o.put("token", token)
                        o.put("name", me.name)
                        o.put("role", me.role.name)
                        o.put("roleLabel", me.role.label)
                        o.put("outlet", me.outlet)
                        o.put("shop", me.shop)
                        o.put("shell", com.swamendu.cckhata.data.WhoAmI.shellFor(role))
                        o.put("canWriteQuote", me.canWriteQuote)
                        o.put("canDecideDiscount", me.canDecideDiscount)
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

                // closing a count that was never signed off, from the manager's phone
                post("/audits/close") {
                    val dev = authorised(call.request.headers["Authorization"])
                    if (dev == null) {
                        val o = JSONObject(); o.put("error", "pair first")
                        call.respondText(o.toString(), ContentType.Application.Json, HttpStatusCode.Unauthorized)
                    } else if (!HubAccess.allowed(dev.role, HubAccess.Call.DECIDE_DISCOUNT)) {
                        val o = JSONObject(); o.put("error", HubAccess.refusal(dev.role, HubAccess.Call.DECIDE_DISCOUNT))
                        call.respondText(o.toString(), ContentType.Application.Json, HttpStatusCode.Forbidden)
                    } else {
                        try {
                            val j = JSONObject(call.receiveText())
                            val why = com.swamendu.cckhata.data.BrandAudit.close(db, j.optLong("auditId"),
                                dev.name, j.optString("reason"))
                            com.swamendu.cckhata.data.Diag.note("audit", "phone closed " + j.optLong("auditId"))
                            val o = JSONObject()
                            o.put("ok", why == null)
                            o.put("text", why ?: ("Closed unfinished by " + dev.name))
                            call.respondText(o.toString(), ContentType.Application.Json)
                        } catch (e: Exception) {
                            val o = JSONObject(); o.put("ok", false); o.put("text", e.message ?: "that could not be taken")
                            call.respondText(o.toString(), ContentType.Application.Json, HttpStatusCode.BadRequest)
                        }
                    }
                }

                // the manager countersigns from his own phone; the PC decides whether he may
                post("/audits/verify") {
                    val dev = authorised(call.request.headers["Authorization"])
                    if (dev == null) {
                        val o = JSONObject(); o.put("error", "pair first")
                        call.respondText(o.toString(), ContentType.Application.Json, HttpStatusCode.Unauthorized)
                    } else if (!HubAccess.allowed(dev.role, HubAccess.Call.DECIDE_DISCOUNT)) {
                        val o = JSONObject(); o.put("error", HubAccess.refusal(dev.role, HubAccess.Call.DECIDE_DISCOUNT))
                        call.respondText(o.toString(), ContentType.Application.Json, HttpStatusCode.Forbidden)
                    } else {
                        try {
                            val j = JSONObject(call.receiveText())
                            val why = com.swamendu.cckhata.data.BrandAudit.verify(db, j.optLong("auditId"),
                                dev.name, j.optBoolean("approve", true), j.optString("note"))
                            com.swamendu.cckhata.data.Diag.note("audit",
                                "phone " + (if (j.optBoolean("approve", true)) "verified " else "disputed ") + j.optLong("auditId"))
                            val o = JSONObject()
                            o.put("ok", why == null)
                            o.put("text", why ?: ("Audit " + (if (j.optBoolean("approve", true)) "verified" else "disputed") + " by " + dev.name))
                            call.respondText(o.toString(), ContentType.Application.Json)
                        } catch (e: Exception) {
                            val o = JSONObject(); o.put("ok", false); o.put("text", e.message ?: "that could not be taken")
                            call.respondText(o.toString(), ContentType.Application.Json, HttpStatusCode.BadRequest)
                        }
                    }
                }

                // the audits a rep may add to: his own brand's, still open
                get("/audits") {
                    val dev = authorised(call.request.headers["Authorization"])
                    if (dev == null) {
                        val o = JSONObject(); o.put("error", "pair first")
                        call.respondText(o.toString(), ContentType.Application.Json, HttpStatusCode.Unauthorized)
                    } else {
                        val outlet = com.swamendu.cckhata.data.Branches.active(db)?.code ?: "S01"
                        // the rep's brand comes from the person the phone belongs to, not the phone
                        val repBrand = com.swamendu.cckhata.data.Users.brandOf(db, dev.name)
                        val arr = JSONArray()
                        val rows = db.query(
                            "SELECT id FROM audits WHERE branch = ? AND IFNULL(state,'') = ? ORDER BY id DESC",
                            outlet, com.swamendu.cckhata.data.BrandAudit.OPEN)
                        for (r in rows) {
                            val id = (r["id"] as Number).toLong()
                            val brand = com.swamendu.cckhata.data.BrandAudit.brandOfAudit(db, id)
                            // a rep is shown his own brand only: the phone must not offer what the PC refuses
                            if (repBrand.isNotBlank() && brand.isNotBlank() && !brand.equals(repBrand, true)) continue
                            val v = com.swamendu.cckhata.data.BrandAudit.variance(db, id)
                            val o = JSONObject()
                            o.put("id", id)
                            o.put("brand", brand)
                            o.put("found", v.found)
                            o.put("refused", v.refused)
                            o.put("expected", v.expected)
                            o.put("missing", v.missing)
                            o.put("line", v.line())
                            arr.put(o)
                        }
                        call.respondText(arr.toString(), ContentType.Application.Json)
                    }
                }

                // one handset scanned into an audit, checked against the brand on the PC
                post("/audits/scan") {
                    val dev = authorised(call.request.headers["Authorization"])
                    if (dev == null) {
                        val o = JSONObject(); o.put("error", "pair first")
                        call.respondText(o.toString(), ContentType.Application.Json, HttpStatusCode.Unauthorized)
                    } else if (!HubAccess.allowed(dev.role, HubAccess.Call.WRITE_QUOTE)) {
                        val o = JSONObject(); o.put("error", HubAccess.refusal(dev.role, HubAccess.Call.WRITE_QUOTE))
                        call.respondText(o.toString(), ContentType.Application.Json, HttpStatusCode.Forbidden)
                    } else {
                        try {
                            val j = JSONObject(call.receiveText())
                            val r = com.swamendu.cckhata.data.BrandAudit.scan(db, j.optLong("auditId"), j.optString("serial"))
                            com.swamendu.cckhata.data.Diag.note("audit",
                                (if (r.ok) "phone found " else "phone refused ") + j.optString("serial"))
                            val o = JSONObject(); o.put("ok", r.ok); o.put("text", r.text)
                            call.respondText(o.toString(), ContentType.Application.Json)
                        } catch (e: Exception) {
                            val o = JSONObject(); o.put("ok", false); o.put("text", e.message ?: "that scan could not be taken")
                            call.respondText(o.toString(), ContentType.Application.Json, HttpStatusCode.BadRequest)
                        }
                    }
                }

                // a phone that has restarted asks who it is, rather than trusting a stale memory
                get("/me") {
                    val dev = authorised(call.request.headers["Authorization"])
                    if (dev == null) {
                        val o = JSONObject(); o.put("error", "pair first")
                        call.respondText(o.toString(), ContentType.Application.Json, HttpStatusCode.Unauthorized)
                    } else {
                        val me = com.swamendu.cckhata.data.WhoAmI.of(db, dev.name, dev.role)
                        val o = JSONObject()
                        o.put("name", me.name)
                        o.put("role", me.role.name)
                        o.put("roleLabel", me.role.label)
                        o.put("outlet", me.outlet)
                        o.put("shop", me.shop)
                        o.put("shell", com.swamendu.cckhata.data.WhoAmI.shellFor(me.role))
                        o.put("canWriteQuote", me.canWriteQuote)
                        o.put("canDecideDiscount", me.canDecideDiscount)
                        o.put("canReadDevices", me.canReadDevices)
                        call.respondText(o.toString(), ContentType.Application.Json)
                    }
                }

                // ---- what the floor may prepare, and who may decide the price

                get("/quotes") {
                    val dev = authorised(call.request.headers["Authorization"])
                    if (dev == null) {
                        val o = JSONObject(); o.put("error", "pair first")
                        call.respondText(o.toString(), ContentType.Application.Json, HttpStatusCode.Unauthorized)
                    } else if (!HubAccess.allowed(dev.role, HubAccess.Call.READ_QUOTES)) {
                        val o = JSONObject(); o.put("error", HubAccess.refusal(dev.role, HubAccess.Call.READ_QUOTES))
                        call.respondText(o.toString(), ContentType.Application.Json, HttpStatusCode.Forbidden)
                    } else {
                        val outlet = com.swamendu.cckhata.data.Branches.active(db)?.code ?: "S01"
                        val arr = JSONArray()
                        for (q in com.swamendu.cckhata.data.Quotes.atCounter(db, outlet)) {
                            val o = JSONObject()
                            o.put("ref", q.ref)
                            o.put("buyer", q.buyerName)
                            o.put("phone", q.buyerPhone)
                            o.put("quoted", q.quotedRupees)
                            o.put("final", q.finalRupees)
                            o.put("state", q.state.name)
                            arr.put(o)
                        }
                        call.respondText(arr.toString(), ContentType.Application.Json)
                    }
                }

                // the floor sends a quote up; no invoice number is touched
                post("/quotes") {
                    val dev = authorised(call.request.headers["Authorization"])
                    if (dev == null) {
                        val o = JSONObject(); o.put("error", "pair first")
                        call.respondText(o.toString(), ContentType.Application.Json, HttpStatusCode.Unauthorized)
                    } else if (!HubAccess.allowed(dev.role, HubAccess.Call.WRITE_QUOTE)) {
                        val o = JSONObject(); o.put("error", HubAccess.refusal(dev.role, HubAccess.Call.WRITE_QUOTE))
                        call.respondText(o.toString(), ContentType.Application.Json, HttpStatusCode.Forbidden)
                    } else {
                        try {
                            val body = call.receiveText()
                            val j = JSONObject(body)
                            val outlet = com.swamendu.cckhata.data.Branches.active(db)?.code ?: "S01"
                            val gstin = com.swamendu.cckhata.data.Branches.active(db)?.gstin ?: ""
                            // the floor sends what it is quoting, not only a price: a quote with no
                            // item on it cannot become a bill, so the manager would have to retype it
                            val model = j.optString("model")
                            val serial = j.optString("serial")
                            val price = j.optDouble("price", 0.0)
                            val lines = if (model.isBlank() && serial.isBlank()) emptyList()
                            else listOf(com.swamendu.cckhata.data.NewBillLine(
                                model = model.ifBlank { "Phone" }, qty = 1.0, rate = price,
                                serial = serial, hsn = "85171300"))
                            val id = com.swamendu.cckhata.data.Quotes.create(db, outlet, gstin,
                                dev.name, j.optString("buyer"), j.optString("phone"),
                                price, System.currentTimeMillis(), lines)
                            com.swamendu.cckhata.data.Quotes.push(db, id, dev.name, outlet)
                            val o = JSONObject(); o.put("ok", true); o.put("id", id)
                            call.respondText(o.toString(), ContentType.Application.Json)
                        } catch (e: Exception) {
                            val o = JSONObject(); o.put("error", e.message ?: "that quote could not be taken")
                            call.respondText(o.toString(), ContentType.Application.Json, HttpStatusCode.BadRequest)
                        }
                    }
                }

                // the counter asks the owner for a price; the owner decides on his own phone
                post("/discounts/request") {
                    val dev = authorised(call.request.headers["Authorization"])
                    if (dev == null) {
                        val o = JSONObject(); o.put("error", "pair first")
                        call.respondText(o.toString(), ContentType.Application.Json, HttpStatusCode.Unauthorized)
                    } else if (!HubAccess.allowed(dev.role, HubAccess.Call.WRITE_QUOTE)) {
                        val o = JSONObject(); o.put("error", HubAccess.refusal(dev.role, HubAccess.Call.WRITE_QUOTE))
                        call.respondText(o.toString(), ContentType.Application.Json, HttpStatusCode.Forbidden)
                    } else {
                        try {
                            val j = JSONObject(call.receiveText())
                            val outlet = com.swamendu.cckhata.data.Branches.active(db)?.code ?: "S01"
                            val listPaise = Math.round(j.optDouble("list", 0.0) * 100.0)
                            val askedPaise = Math.round(j.optDouble("asked", 0.0) * 100.0)
                            val id = com.swamendu.cckhata.data.Discounts.request(db,
                                j.optLong("quoteId"), outlet, j.optString("model"), j.optString("serial"),
                                listPaise, askedPaise, dev.name)
                            val o = JSONObject(); o.put("ok", true); o.put("id", id)
                            call.respondText(o.toString(), ContentType.Application.Json)
                        } catch (e: Exception) {
                            val o = JSONObject(); o.put("error", e.message ?: "that request could not be taken")
                            call.respondText(o.toString(), ContentType.Application.Json, HttpStatusCode.BadRequest)
                        }
                    }
                }

                // what is waiting for a decision - the owner's first screen on the phone
                get("/discounts") {
                    val dev = authorised(call.request.headers["Authorization"])
                    if (dev == null) {
                        val o = JSONObject(); o.put("error", "pair first")
                        call.respondText(o.toString(), ContentType.Application.Json, HttpStatusCode.Unauthorized)
                    } else if (!HubAccess.allowed(dev.role, HubAccess.Call.DECIDE_DISCOUNT)) {
                        val o = JSONObject(); o.put("error", HubAccess.refusal(dev.role, HubAccess.Call.DECIDE_DISCOUNT))
                        call.respondText(o.toString(), ContentType.Application.Json, HttpStatusCode.Forbidden)
                    } else {
                        val arr = JSONArray()
                        for (d in com.swamendu.cckhata.data.Discounts.pending(db)) {
                            val o = JSONObject()
                            o.put("id", d.id)
                            o.put("model", d.model)
                            o.put("serial", d.serial)
                            o.put("outlet", d.outlet)
                            o.put("list", d.listPaise / 100.0)
                            o.put("asked", d.askedPaise / 100.0)
                            // the owner approves a rupee figure, so he is told what it costs him in rupees
                            o.put("effectivePercent", Math.round(d.effectivePercent * 100.0) / 100.0)
                            o.put("requestedBy", d.requestedBy)
                            arr.put(o)
                        }
                        call.respondText(arr.toString(), ContentType.Application.Json)
                    }
                }

                // the owner or a cluster manager decides a discount from the phone
                post("/discounts/decide") {
                    val dev = authorised(call.request.headers["Authorization"])
                    if (dev == null) {
                        val o = JSONObject(); o.put("error", "pair first")
                        call.respondText(o.toString(), ContentType.Application.Json, HttpStatusCode.Unauthorized)
                    } else if (!HubAccess.allowed(dev.role, HubAccess.Call.DECIDE_DISCOUNT)) {
                        val o = JSONObject(); o.put("error", HubAccess.refusal(dev.role, HubAccess.Call.DECIDE_DISCOUNT))
                        call.respondText(o.toString(), ContentType.Application.Json, HttpStatusCode.Forbidden)
                    } else {
                        try {
                            val j = JSONObject(call.receiveText())
                            com.swamendu.cckhata.data.Discounts.decide(db, j.optLong("id"),
                                j.optBoolean("approve"), dev.name, dev.role, j.optString("note"))
                            val o = JSONObject(); o.put("ok", true)
                            call.respondText(o.toString(), ContentType.Application.Json)
                        } catch (e: Exception) {
                            val o = JSONObject(); o.put("error", e.message ?: "that decision could not be taken")
                            call.respondText(o.toString(), ContentType.Application.Json, HttpStatusCode.BadRequest)
                        }
                    }
                }

                get("/devices") {
                    val dev = authorised(call.request.headers["Authorization"])
                    if (dev == null) {
                        val o = JSONObject(); o.put("error", "pair first")
                        call.respondText(o.toString(), ContentType.Application.Json, HttpStatusCode.Unauthorized)
                    } else if (!HubAccess.allowed(dev.role, HubAccess.Call.READ_DEVICES)) {
                        val o = JSONObject(); o.put("error", HubAccess.refusal(dev.role, HubAccess.Call.READ_DEVICES))
                        call.respondText(o.toString(), ContentType.Application.Json, HttpStatusCode.Forbidden)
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

    /**
     * Runs the hub as a server at a name, with a certificate from a real authority.
     *
     * This is the hosted half: no self-signed key is made here, because a phone reaching this hub
     * over the internet must be able to check it the ordinary way. The certificate and its key are
     * loaded from the file the shop's operator put on the machine; the password is read from the
     * environment rather than a file beside the key, so a copy of the directory is not a copy of the
     * password.
     */
    fun startHosted(cfg: com.swamendu.cckhata.data.HubMode.Config,
                    passwordFromEnv: String? = System.getenv("CCKHATA_KEYSTORE_PASSWORD")): Int {
        if (server != null) return port
        com.swamendu.cckhata.data.HubMode.require(cfg)
        val file = java.io.File(cfg.keystorePath)
        if (!file.exists()) {
            throw IllegalStateException("the certificate file is not at " + cfg.keystorePath)
        }
        val pw = passwordFromEnv?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("set CCKHATA_KEYSTORE_PASSWORD so the certificate can be opened")
        val ks = try {
            com.swamendu.cckhata.data.Tls.load(file, pw)
        } catch (e: Exception) {
            throw IllegalStateException("the certificate could not be opened with that password")
        }
        val alias = ks.aliases().asSequence().firstOrNull { ks.isKeyEntry(it) }
            ?: throw IllegalStateException("that file holds no key and certificate")
        // the same shape the counter PC uses for its self-signed hub, so there is one way to start
        // a TLS hub in this code and not two
        val config: ServerConfig = serverConfig { module { routes() } }
        val s = embeddedServer(Netty, config) {
            sslConnector(ks, alias, { pw.toCharArray() }, { pw.toCharArray() }) {
                host = "0.0.0.0"
                port = cfg.port
            }
        }
        s.start(wait = false)
        server = s
        port = cfg.port
        tlsOn = true
        hosted = true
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
        /** The pin the phone will remember, and when the certificate behind it runs out. */
        @Volatile var identityRef: com.swamendu.cckhata.data.HubIdentity.Identity? = null
            private set

        fun pin(): String = identityRef?.pin ?: ""
        fun daysLeft(): Long {
            val i = identityRef ?: return 0L
            return com.swamendu.cckhata.data.HubIdentity.daysLeft(i.keystore)
        }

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
