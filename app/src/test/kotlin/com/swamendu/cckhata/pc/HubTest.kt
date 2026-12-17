package com.swamendu.cckhata.pc

import com.swamendu.cckhata.data.Db
import com.swamendu.cckhata.data.Schema
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * PP-4.4: the hub actually answers - over plain HTTP and over HTTPS - with a real socket.
 * This is the first time anything in this project has been run rather than compiled.
 */
class HubTest {

    private val file: File = File.createTempFile("cckhata-hub", ".db")
    private val hub = Hub(Db.open(file.absolutePath).also { Schema.create(it) })

    @AfterTest fun cleanUp() {
        hub.stop()
        file.delete()
        File(file.absolutePath + "-wal").delete()
        File(file.absolutePath + "-shm").delete()
    }

    private fun client(): HttpClient = HttpClient.newHttpClient()

    @Test fun healthAnswersOverPlainHttp() {
        val port = 18801
        hub.start(port, useTls = false)
        val r = client().send(
            HttpRequest.newBuilder(URI("http://127.0.0.1:" + port + "/health")).GET().build(),
            HttpResponse.BodyHandlers.ofString()
        )
        assertEquals(200, r.statusCode())
        // the hub says it is alive and nothing else: a version on an open port is a gift to a scanner
        assertTrue(r.body().contains("\"status\":\"ok\""), "the hub says it is alive: " + r.body())
        assertFalse(r.body().contains("cc-khata-pc"), "the hub announced itself: " + r.body())
        assertFalse(r.body().contains("version"), "the hub announced its version: " + r.body())
    }

    @Test fun healthAnswersOverHttps() {
        val port = 18802
        hub.start(port, useTls = true)
        assertTrue(hub.tlsOn)

        val trustAll = object : X509TrustManager {
            override fun checkClientTrusted(c: Array<X509Certificate>, a: String) {}
            override fun checkServerTrusted(c: Array<X509Certificate>, a: String) {}
            override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
        }
        val ctx = SSLContext.getInstance("TLS")
        ctx.init(null, arrayOf(trustAll), SecureRandom())
        val httpsClient = HttpClient.newBuilder().sslContext(ctx).build()

        val r = httpsClient.send(
            HttpRequest.newBuilder(URI("https://127.0.0.1:" + port + "/health")).GET().build(),
            HttpResponse.BodyHandlers.ofString()
        )
        assertEquals(200, r.statusCode(), "a real TLS handshake completed")
        assertTrue(r.body().contains("\"status\":\"ok\""))
    }

    @Test fun anUnpairedCallerIsRefused() {
        val port = 18803
        hub.start(port, useTls = false)
        val r = client().send(
            HttpRequest.newBuilder(URI("http://127.0.0.1:" + port + "/summary")).GET().build(),
            HttpResponse.BodyHandlers.ofString()
        )
        assertEquals(401, r.statusCode(), "no token means no data")
    }

    @Test fun pairingGivesATokenThatOpensTheData() {
        val port = 18804
        hub.start(port, useTls = false)
        val code = hub.code

        val pair = client().send(
            HttpRequest.newBuilder(URI("http://127.0.0.1:" + port + "/pair"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"code\":\"" + code + "\",\"device\":\"Pixel\"}"))
                .build(),
            HttpResponse.BodyHandlers.ofString()
        )
        assertEquals(200, pair.statusCode(), "the right code pairs: " + pair.body())
        val token = Regex("\"token\":\"([0-9a-f]{32})\"").find(pair.body())?.groupValues?.get(1)
        assertTrue(token != null, "a 32-hex token comes back")

        val summary = client().send(
            HttpRequest.newBuilder(URI("http://127.0.0.1:" + port + "/summary"))
                .header("Authorization", "Bearer " + token).GET().build(),
            HttpResponse.BodyHandlers.ofString()
        )
        assertEquals(200, summary.statusCode())
        assertTrue(summary.body().contains("\"sales\""), "the summary is real JSON: " + summary.body())
    }

    @Test fun aWrongCodeIsRefused() {
        val port = 18805
        hub.start(port, useTls = false)
        val r = client().send(
            HttpRequest.newBuilder(URI("http://127.0.0.1:" + port + "/pair"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"code\":\"000000\",\"device\":\"x\"}"))
                .build(),
            HttpResponse.BodyHandlers.ofString()
        )
        assertTrue(r.statusCode() == 403 || r.statusCode() == 429,
            "a wrong code is refused, got " + r.statusCode())
    }
}
