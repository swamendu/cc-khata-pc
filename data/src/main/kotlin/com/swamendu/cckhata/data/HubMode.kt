package com.swamendu.cckhata.data

/**
 * Where the shop's book lives, and therefore how a phone is allowed to trust it.
 *
 * LAN - the hub runs on the counter PC, has no name, and signs its own certificate. The phone pins
 * the fingerprint it scanned.
 *
 * HOSTED - the hub runs on a server reachable at a name, holding a certificate from a real
 * authority. The phone checks it the ordinary way. Pinning here would break on the first renewal.
 *
 * The two are not a preference: they decide what a phone must check, so they are validated rather
 * than merely stored.
 */
object HubMode {

    const val LAN = "lan"
    const val HOSTED = "hosted"

    data class Config(
        val mode: String = LAN,
        /** For a hosted hub: the name a phone dials, and the certificate must carry it. */
        val hostName: String = "",
        val port: Int = 8787,
        /** For a hosted hub: the PKCS#12 holding the authority's certificate and its key. */
        val keystorePath: String = ""
    ) {
        val hosted: Boolean get() = mode == HOSTED
        val trust: String get() = if (hosted) PairPayload.MODE_CA else PairPayload.MODE_PIN
    }

    /**
     * Refuses a configuration that would leave a phone trusting the wrong thing.
     *
     * A hosted hub with no name cannot be checked - a certificate names a host, and a phone told to
     * "trust the certificate for 203.0.113.9" would accept anything that answers there.
     */
    fun validate(c: Config): List<String> {
        val problems = mutableListOf<String>()
        if (c.mode != LAN && c.mode != HOSTED) problems.add("the mode is lan or hosted, not " + c.mode)
        if (c.port !in 1..65535) problems.add("the port is not a port: " + c.port)
        if (c.hosted) {
            if (c.hostName.isBlank()) problems.add("a hosted hub needs the name a phone will dial")
            else if (!c.hostName.any { it.isLetter() }) {
                problems.add("a hosted hub is reached by name, not by a bare address: " + c.hostName)
            }
            if (c.keystorePath.isBlank()) {
                problems.add("a hosted hub needs the certificate from the authority, or it cannot be checked")
            }
        }
        return problems
    }

    fun require(c: Config) {
        val p = validate(c)
        if (p.isNotEmpty()) throw IllegalStateException(p.first())
    }

    private const val K_MODE = "hub.mode"
    private const val K_NAME = "hub.hostName"
    private const val K_PORT = "hub.port"
    private const val K_KS = "hub.keystore"

    /** What the shop chose last time, so a restart does not silently fall back to the counter PC. */
    fun load(db: Db): Config {
        fun m(k: String): String =
            db.query("SELECT v FROM meta WHERE k = ?", k).firstOrNull()?.get("v") as? String ?: ""
        val mode = m(K_MODE).ifBlank { LAN }
        return Config(
            mode = mode,
            hostName = m(K_NAME),
            port = m(K_PORT).toIntOrNull() ?: 8787,
            keystorePath = m(K_KS)
        )
    }

    fun save(db: Db, c: Config) {
        fun put(k: String, v: String) {
            db.update("INSERT OR REPLACE INTO meta(k, v) VALUES(?, ?)", k, v)
        }
        put(K_MODE, c.mode)
        put(K_NAME, c.hostName)
        put(K_PORT, c.port.toString())
        put(K_KS, c.keystorePath)
    }

    /** What the square carries: a hosted hub needs no fingerprint, a LAN hub needs nothing else. */
    fun pairingHost(c: Config, lanAddress: String): String =
        if (c.hosted) c.hostName else lanAddress
}
