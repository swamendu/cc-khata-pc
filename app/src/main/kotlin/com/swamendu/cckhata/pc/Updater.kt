package com.swamendu.cckhata.pc

import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/** Fetches the update manifest. The decision itself is made in domain/Version.kt and tested. */
object Updater {

    fun fetch(url: String): String? = try {
        val c = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build()
        val r = c.send(
            HttpRequest.newBuilder(URI(url)).timeout(Duration.ofSeconds(8)).GET().build(),
            HttpResponse.BodyHandlers.ofString()
        )
        if (r.statusCode() == 200) r.body() else null
    } catch (e: Exception) {
        null
    }
}
