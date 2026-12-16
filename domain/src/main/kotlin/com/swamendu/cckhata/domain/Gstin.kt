package com.swamendu.cckhata.domain

/**
 * The fifteenth character of a GSTIN is a check digit, and the app never verified it.
 *
 * A mistyped GSTIN still passes the State test - only the first two digits matter there - so a shop
 * could set itself up with a number that is one character wrong and print it on every invoice for a
 * year. The checksum catches that at the moment of typing.
 */
object Gstin {

    private const val ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ"

    /** The character that should sit in position 15, or null if the string is not a GSTIN shape. */
    fun checkDigit(first14: String): Char? {
        if (first14.length != 14) return null
        var sum = 0
        for ((i, c) in first14.uppercase().withIndex()) {
            val v = ALPHABET.indexOf(c)
            if (v < 0) return null
            val product = v * (if (i % 2 == 0) 1 else 2)
            sum += product / 36 + product % 36
        }
        return ALPHABET[(36 - sum % 36) % 36]
    }

    /** True when the GSTIN is 15 characters and its last character is the correct check digit. */
    fun isValid(gstin: String): Boolean {
        val g = gstin.trim().uppercase()
        if (g.length != 15) return false
        val expected = checkDigit(g.substring(0, 14)) ?: return false
        return g[14] == expected
    }

    /** Why it failed, in words a shopkeeper can act on. */
    fun problem(gstin: String): String? {
        val g = gstin.trim().uppercase()
        if (g.isEmpty()) return "the GSTIN is empty"
        if (g.length != 15) return "a GSTIN is 15 characters, this one is " + g.length
        if (g.substring(0, 14).any { ALPHABET.indexOf(it) < 0 }) return "the GSTIN has a character that cannot appear in one"
        val expected = checkDigit(g.substring(0, 14)) ?: return "the GSTIN cannot be read"
        if (g[14] != expected) {
            return "the last character should be " + expected + ", not " + g[14] +
                " - one of the characters before it is wrong"
        }
        return null
    }
}
