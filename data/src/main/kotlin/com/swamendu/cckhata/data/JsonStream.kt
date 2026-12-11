package com.swamendu.cckhata.data

import java.io.Writer

/**
 * Writes JSON straight to a stream, one value at a time.
 *
 * The backup used to be assembled as one `String` and then copied into a zip and then encrypted,
 * so a five-lakh-bill book held four full copies in memory before a byte reached the disk. At fifty
 * lakh the raw text alone passes Java's 2.1 GB array limit, and no heap size saves it.
 *
 * This writes as it goes, so the memory used is one row plus a buffer, whatever the size of the book.
 * The format is unchanged: same keys, same values, same `format: 1`.
 */
class JsonStream(private val out: Writer) {

    private var first = true

    private fun comma() {
        if (first) first = false else out.write(',')
    }

    fun beginObject() { comma(); out.write('{'.code); first = true }
    fun endObject() { out.write('}'.code); first = false }
    fun beginArray() { comma(); out.write('['.code); first = true }
    fun endArray() { out.write(']'.code); first = false }

    /** A key inside an object. The value that follows must be written next. */
    fun name(key: String) {
        comma()
        writeString(key)
        out.write(':'.code)
        first = true
    }

    fun value(v: Any?) {
        comma()
        when (v) {
            null -> out.write("null")
            is Int, is Long, is Short -> out.write(v.toString())
            is Double -> out.write(if (v.isFinite()) v.toString() else "null")
            is Float -> out.write(if (v.isFinite()) v.toString() else "null")
            is Boolean -> out.write(v.toString())
            is ByteArray -> writeString(java.util.Base64.getEncoder().encodeToString(v))
            else -> writeString(v.toString())
        }
        first = false
    }

    fun number(v: Long) { comma(); out.write(v.toString()); first = false }

    fun flush() = out.flush()

    /**
     * JSON strings: quotes and backslashes escape, control characters become \u00XX, and everything
     * else - rupee signs, Tamil, emoji from a customer's name - passes through as UTF-8.
     */
    private fun writeString(s: String) {
        out.write('"'.code)
        for (ch in s) {
            when (ch) {
                '"' -> out.write("\\\"")
                '\\' -> out.write("\\\\")
                '\n' -> out.write("\\n")
                '\r' -> out.write("\\r")
                '\t' -> out.write("\\t")
                '\b' -> out.write("\\b")
                '\u000C' -> out.write("\\f")
                else ->
                    if (ch.code < 0x20) out.write(String.format("\\u%04x", ch.code))
                    else out.write(ch.code)
            }
        }
        out.write('"'.code)
    }
}
