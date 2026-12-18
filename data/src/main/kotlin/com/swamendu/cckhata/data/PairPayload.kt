package com.swamendu.cckhata.data

/**
 * Everything a phone needs to trust this hub, in one string it can scan.
 *
 * The phone cannot ask "which PC is this?" over the network, because the answer would come from
 * whoever is answering. So the address, the port, the hub's name and the fingerprint of its key are
 * carried out of band, on the shop's own screen, and scanned. A phone that scans this knows exactly
 * what it is talking to before it sends a byte.
 */
object PairPayload {

    const val SCHEME = "cckhata://pair"
    const val VERSION = "1"

    /**
     * cckhata://pair?v=1&h=192.168.1.42&p=8787&id=S01&pin=<43>&c=123456
     *
     * The pin is the 43-character Base64URL SHA-256 of the hub's public key - never a 64-character
     * hex fingerprint, which nobody can compare by eye and everybody gets wrong.
     */
    /**
     * How the phone should decide it is talking to the right machine.
     *
     * PIN - the hub has no public name and signs its own certificate, so the phone remembers the
     * fingerprint. CA - the hub is reachable at a name and holds a certificate from a real authority,
     * so the phone uses the ordinary check. Pinning a CA certificate would be worse than useless:
     * it would break the day the certificate is renewed.
     */
    const val MODE_PIN = "pin"
    const val MODE_CA = "ca"

    fun uri(host: String, port: Int, hubId: String, pin: String, code: String,
            mode: String = MODE_PIN): String {
        require(host.isNotBlank()) { "the hub has no address to give" }
        require(port in 1..65535) { "the port is not a port: " + port }
        require(mode == MODE_PIN || mode == MODE_CA) { "the trust mode is pin or ca, not " + mode }
        // a CA-issued certificate has no fingerprint to carry; a pinned one must have exactly one
        if (mode == MODE_PIN) require(pin.length == 43) { "a pin is 43 characters, this one is " + pin.length }
        if (mode == MODE_CA) require(host.any { it.isLetter() }) { "a CA hub is reached by name, not by a bare address" }
        require(pin.all { it.isLetterOrDigit() || it == '-' || it == '_' }) { "the pin is not Base64URL" }
        require(code.length == 6 && code.all { it.isDigit() }) { "the pairing code is six digits" }
        return SCHEME + "?v=" + VERSION +
            "&h=" + enc(host) +
            "&p=" + port +
            "&id=" + enc(hubId) +
            "&pin=" + pin +
            "&c=" + code +
            "&m=" + mode
    }

    /** What the phone reads back, so a half-scanned code can be rejected rather than guessed at. */
    fun parse(uri: String): Map<String, String> {
        require(uri.startsWith(SCHEME)) { "this is not a cc khata pairing code" }
        val q = uri.substringAfter('?', "")
        val out = HashMap<String, String>()
        for (part in q.split('&')) {
            if (part.isBlank()) continue
            val k = part.substringBefore('=')
            val v = part.substringAfter('=', "")
            out[k] = dec(v)
        }
        return out
    }

    private fun enc(s: String): String =
        java.net.URLEncoder.encode(s, "UTF-8")

    private fun dec(s: String): String =
        java.net.URLDecoder.decode(s, "UTF-8")
}
