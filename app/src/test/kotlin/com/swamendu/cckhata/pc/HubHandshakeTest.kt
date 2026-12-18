package com.swamendu.cckhata.pc

import com.swamendu.cckhata.data.Branches
import com.swamendu.cckhata.data.Db
import com.swamendu.cckhata.data.PairPayload
import com.swamendu.cckhata.data.Schema
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.Base64
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The whole handshake, in one test, against a real hub over real TLS.
 *
 * Every part of this has been tested on its own - the payload, the pin, the routes, the roles - and
 * that is exactly how a system ends up with parts that work and a whole that does not. This drives
 * what a phone will drive: read the square, pin the fingerprint, pair, ask who it is, send a quote,
 * ask for a price. And then it proves that a phone holding the wrong fingerprint is refused.
 */
class HubHandshakeTest {

    private val root: File = File.createTempFile("cckhata-hs", "").also { it.delete(); it.mkdirs() }
    private var hub: Hub? = null
    private var db: Db? = null

    @AfterTest fun cleanUp() {
        hub?.stop(); db?.close(); root.deleteRecursively()
    }

    private fun open(): Db {
        val d = Db.open(File(root, "shop.db").absolutePath)
        Schema.create(d); Schema.migrateToPaise(d)
        d.update("INSERT INTO branches(code,name,state,series,nextSerial,gstin) VALUES('S01','Mobile Mania','21','S01',1,'21ABCDE1234F1ZC')")
        db = d
        return d
    }

    private fun clientWith(pin: String): HttpClient {
        val tm = object : X509TrustManager {
            override fun checkClientTrusted(c: Array<X509Certificate>, a: String) = throw CertificateException("no client certs")
            override fun checkServerTrusted(chain: Array<X509Certificate>, a: String) {
                val leaf = chain.firstOrNull() ?: throw CertificateException("no certificate")
                leaf.checkValidity()
                val got = Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(MessageDigest.getInstance("SHA-256").digest(leaf.publicKey.encoded))
                if (!MessageDigest.isEqual(got.toByteArray(), pin.toByteArray())) {
                    throw CertificateException("HubIdentityChanged")
                }
            }
            override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
        }
        val ctx = SSLContext.getInstance("TLS")
        ctx.init(null, arrayOf<TrustManager>(tm), SecureRandom())
        return HttpClient.newBuilder().sslContext(ctx).build()
    }

    private fun call(c: HttpClient, port: Int, path: String, method: String = "GET",
                     body: String = "", token: String = ""): Pair<Int, String> {
        val b = HttpRequest.newBuilder(URI("https://127.0.0.1:" + port + path))
        if (token.isNotBlank()) b.header("Authorization", "Bearer " + token)
        if (method == "POST") {
            b.header("Content-Type", "application/json")
            b.POST(HttpRequest.BodyPublishers.ofString(body))
        } else b.GET()
        val r = c.send(b.build(), HttpResponse.BodyHandlers.ofString())
        return r.statusCode() to r.body()
    }

    @Test fun aPhonePairsQuotesAndAsksForAPrice() {
        val d = open()
        val h = Hub(d)
        hub = h
        val port = h.start(18811, useTls = true)

        val pin = Hub.pin()
        assertTrue(pin.length == 43, "the hub has no 43-character fingerprint: " + pin)

        // the square the PC draws, read the way a phone reads it
        val link = PairPayload.uri("127.0.0.1", port, Branches.active(d)?.code ?: "S01", pin, h.code)
        val phone = clientWith(pin)

        val (pairCode, pairBody) = call(phone, port, "/pair", "POST",
            "{\"code\":\"" + h.code + "\",\"device\":\"Android\"}")
        assertEquals(200, pairCode, pairBody)
        assertTrue(pairBody.contains("\"token\""), "no token: " + pairBody)
        assertTrue(pairBody.contains("\"shell\":\"floor\""), "a cashier is not the floor shell: " + pairBody)
        val token = Regex("\"token\":\"([a-f0-9]+)\"").find(pairBody)?.groupValues?.get(1) ?: ""

        val (meCode, meBody) = call(phone, port, "/me", token = token)
        assertEquals(200, meCode, meBody)
        assertTrue(meBody.contains("Mobile Mania"), "the phone was not told its shop: " + meBody)

        val (qCode, qBody) = call(phone, port, "/quotes", "POST",
            "{\"buyer\":\"Ramesh\",\"phone\":\"9820000001\",\"model\":\"Galaxy\",\"serial\":\"3506000000001\",\"price\":18000}",
            token)
        assertEquals(200, qCode, qBody)
        val quoteId = Regex("\"id\":(\\d+)").find(qBody)?.groupValues?.get(1)?.toLong() ?: 0L
        assertTrue(quoteId > 0L, "no quote was created: " + qBody)

        val (listCode, listBody) = call(phone, port, "/quotes", token = token)
        assertEquals(200, listCode, listBody)
        assertTrue(listBody.contains("Ramesh"), "the quote did not reach the counter: " + listBody)

        val (dCode, dBody) = call(phone, port, "/discounts/request", "POST",
            "{\"quoteId\":" + quoteId + ",\"model\":\"Galaxy\",\"serial\":\"3506000000001\",\"list\":18000,\"asked\":17310}",
            token)
        assertEquals(200, dCode, dBody)

        // and a cashier may not decide the discount it just asked for
        val (noCode, noBody) = call(phone, port, "/discounts/decide", "POST",
            "{\"id\":1,\"approve\":true}", token)
        assertEquals(403, noCode, "a cashier approved a discount: " + noBody)

        assertEquals(link.length > 60, true, "the pairing square is too short to carry a fingerprint")
    }

    @Test fun aPhoneHoldingTheWrongFingerprintIsRefused() {
        val d = open()
        val h = Hub(d)
        hub = h
        val port = h.start(18812, useTls = true)

        val wrong = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"
        val phone = clientWith(wrong)
        var refused = false
        try { call(phone, port, "/health") } catch (e: Exception) { refused = true }
        assertTrue(refused, "a phone with the wrong fingerprint was allowed to talk to the shop")
    }
}
