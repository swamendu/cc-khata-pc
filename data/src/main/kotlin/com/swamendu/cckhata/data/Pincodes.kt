package com.swamendu.cckhata.data

import com.swamendu.cckhata.domain.PinHit
import com.swamendu.cckhata.domain.PincodeSource
import java.io.BufferedReader
import java.util.zip.GZIPInputStream

/**
 * The India Post directory that ships with the Android app, 19,252 pincodes, 56 KB compressed.
 * A pincode that covers more than one district carries none, and an unknown pincode gives
 * nothing at all - both print blank rather than a guess.
 */
object Pincodes : PincodeSource {

    private var exactMap: Map<String, PinHit>? = null
    private var prefixMap: Map<String, Set<String>>? = null

    @Synchronized
    private fun exactAll(): Map<String, PinHit> {
        exactMap?.let { return it }
        val out = HashMap<String, PinHit>(24_000)
        read("pincodes.csv.gz") { line ->
            val parts = line.split(',')
            if (parts.size >= 2 && parts[0].length == 6) {
                out[parts[0]] = PinHit(parts[1].trim(), if (parts.size >= 3) parts[2].trim() else "")
            }
        }
        exactMap = out
        return out
    }

    @Synchronized
    private fun prefixAll(): Map<String, Set<String>> {
        prefixMap?.let { return it }
        val out = HashMap<String, MutableSet<String>>()
        read("pincode_prefixes.csv.gz") { line ->
            val parts = line.split(',')
            if (parts.size >= 2) out.getOrPut(parts[0].trim()) { mutableSetOf() }.add(parts[1].trim())
        }
        prefixMap = out
        return out
    }

    private fun read(name: String, onLine: (String) -> Unit) {
        val stream = Pincodes::class.java.getResourceAsStream("/" + name) ?: return
        try {
            GZIPInputStream(stream).bufferedReader().use { r: BufferedReader ->
                r.lineSequence().forEach { if (it.isNotBlank()) onLine(it) }
            }
        } catch (e: Exception) {
            // a missing or damaged directory must not stop a bill; the State box stays manual
        }
    }

    override fun exact(pin: String): PinHit? {
        val p = pin.trim()
        if (p.length != 6) return null
        return try { exactAll()[p] } catch (e: Exception) { null }
    }

    override fun candidates(pin: String): Set<String> {
        val p = pin.trim()
        if (p.length < 3) return emptySet()
        return try { prefixAll()[p.take(3)] ?: emptySet() } catch (e: Exception) { emptySet() }
    }

    fun district(pin: String): String = exact(pin)?.district ?: ""
}
