package com.swamendu.cckhata.domain

import java.security.MessageDigest
import java.security.SecureRandom

/**
 * A phone may only talk to the shop if someone at the counter read out the code.
 * The code is short enough to say aloud and dies the moment it is used.
 */
object Pairing {

    private val HEX = "0123456789abcdef".toCharArray()

    /** Six digits, leading zeros kept, so it can be read down a phone line. */
    fun newCode(random: SecureRandom = SecureRandom()): String =
        String.format("%06d", random.nextInt(1_000_000))

    /** A device token: 32 hex characters. */
    fun newToken(random: SecureRandom = SecureRandom()): String {
        val bytes = ByteArray(16)
        random.nextBytes(bytes)
        val sb = StringBuilder(32)
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            sb.append(HEX[v ushr 4]).append(HEX[v and 0x0F])
        }
        return sb.toString()
    }

    /** Compared without leaking how much of the code was right. */
    fun matches(a: String, b: String): Boolean =
        MessageDigest.isEqual(a.trim().toByteArray(), b.trim().toByteArray())
}
