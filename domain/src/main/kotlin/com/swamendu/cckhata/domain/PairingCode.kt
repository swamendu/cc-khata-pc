package com.swamendu.cckhata.domain

enum class PairResult { ACCEPTED, WRONG, EXPIRED, LOCKED }

/**
 * A pairing code that dies.
 *
 * A six-digit code that never expires is a six-digit password, and one that can be guessed at
 * volume is no password at all. This one lives ten minutes, allows five wrong tries, and then
 * refuses even the right code until someone presses "new code".
 */
class PairingCode(
    val code: String = Pairing.newCode(),
    val issuedMs: Long = System.currentTimeMillis(),
    val ttlMs: Long = 10L * 60L * 1000L,
    val maxAttempts: Int = 5
) {
    var attempts: Int = 0
        private set

    fun isExpired(now: Long = System.currentTimeMillis()): Boolean = now - issuedMs > ttlMs

    fun isLocked(): Boolean = attempts >= maxAttempts

    fun remainingMs(now: Long = System.currentTimeMillis()): Long =
        maxOf(0L, ttlMs - (now - issuedMs))

    /** Every use is counted, right or wrong, so guessing costs the guesser. */
    fun tryUse(given: String, now: Long = System.currentTimeMillis()): PairResult {
        if (isLocked()) return PairResult.LOCKED
        if (isExpired(now)) return PairResult.EXPIRED
        if (!Pairing.matches(given, code)) {
            attempts++
            return if (isLocked()) PairResult.LOCKED else PairResult.WRONG
        }
        return PairResult.ACCEPTED
    }
}
