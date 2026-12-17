package com.swamendu.cckhata.data

/**
 * How long a paired phone stays trusted.
 *
 * A phone that has not spoken to the shop for three months is not a phone that is coming back; it
 * is a phone that was lost, sold, or forgotten in a drawer. Its token keeps working forever unless
 * something ends it, and nothing did.
 */
object DeviceTrust {

    const val IDLE_DAYS = 90L

    fun idleLimitMs(): Long = IDLE_DAYS * 86_400_000L

    /** True when this device has been quiet too long to keep its token. */
    fun isStale(lastSeenMs: Long, now: Long = System.currentTimeMillis()): Boolean {
        if (lastSeenMs <= 0L) return true
        return now - lastSeenMs > idleLimitMs()
    }

    /**
     * What the hub says when asked whether it is alive.
     *
     * Nothing else. A version number on an open port tells a scanner which build to attack, and the
     * shop gains nothing from announcing itself to the whole Wi-Fi.
     */
    fun health(): Map<String, String> = mapOf("status" to "ok")
}
