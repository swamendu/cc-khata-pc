package com.swamendu.cckhata.pc

/**
 * Telling a barcode gun from a person, so the gun's Enter cannot press a button.
 *
 * A USB gun is a keyboard. It types an IMEI in about a tenth of a second and ends with Enter, into
 * whatever control happens to hold focus. If that control is "Restore from this file", one trigger
 * pull can overwrite the shop's book. This decides, from the rhythm of the keystrokes alone, whether
 * a run came from a gun - and only then is the Enter taken away from the button underneath.
 *
 * The rule is deliberately conservative: **when in doubt, it is a person.** A missed gun burst only
 * means an Enter goes through as usual; a false positive would swallow a real keystroke, and a
 * counter cannot afford that.
 */
object ScanGuard {

    /** A gun emits a keystroke every 5 to 20 ms. A fast human types at 80 to 150 ms. */
    const val BURST_GAP_MS = 35L

    /** Shorter than this is a hand on the keyboard, not a code. */
    const val MIN_LENGTH = 8

    /** A burst older than this is stale - the operator has moved on. */
    const val STALE_MS = 1_500L

    /** What a scanner can emit: digits, and the letters an accessory EAN can carry. */
    private fun plausible(text: String): Boolean =
        text.length >= MIN_LENGTH && text.all { it.isLetterOrDigit() }

    /**
     * Was this run of keystrokes a gun?
     *
     * @param gaps the milliseconds between consecutive keystrokes, oldest first
     * @param text what the run typed
     * @param sinceLast how long ago the last keystroke arrived
     */
    fun isBurst(gaps: List<Long>, text: String, sinceLast: Long): Boolean {
        if (!plausible(text)) return false
        if (gaps.isEmpty()) return false
        if (sinceLast > STALE_MS) return false
        // every gap in the run must be gun-speed, not just the average - one slow keystroke in the
        // middle means a person, and a person's Enter must never be taken away
        return gaps.all { it in 0..BURST_GAP_MS }
    }


    /**
     * Whether the serial field currently has focus.
     *
     * When it does, the gun's Enter belongs to the field and must be left alone - the field's own
     * handler resolves the IMEI. The guard only acts when the Enter is going somewhere else.
     */
    var fieldHasFocus: Boolean = false

    /** Remembers the rhythm of what was typed, so one Enter can be judged. */
    class Feed {
        private val stamps = ArrayDeque<Long>()
        private val typed = StringBuilder()

        fun key(char: Char?, at: Long) {
            if (char == null) return
            stamps.addLast(at)
            typed.append(char)
            // keep the run short: a gun types one code, not a paragraph
            while (stamps.size > 64) { stamps.removeFirst(); typed.deleteCharAt(0) }
        }

        fun clear() { stamps.clear(); typed.clear() }

        /** True when the Enter that just arrived belongs to a gun and must not reach a button. */
        fun enterIsFromGun(at: Long): Boolean {
            if (stamps.size < MIN_LENGTH) { clear(); return false }
            val gaps = stamps.toList().zipWithNext { a, b -> b - a }
            val last = stamps.last()
            val burst = isBurst(gaps, typed.toString(), at - last)
            clear()
            return burst
        }
    }
}
