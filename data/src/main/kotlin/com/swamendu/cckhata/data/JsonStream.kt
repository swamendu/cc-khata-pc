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
        if (first) first = false else out.append(',')
    }

    fun beginObject() { comma(); out.append('{'); first = true }
    fun endObject() { out.append('}'); first = false }
    fun beginArray() { comma(); out.append('['); first = true }
    fun endArray() { out.append(']'); first = false }

    /** A key inside an object. The value that follows must be written next. */
    fun name(key: String) {
        comma()
        writeString(key)
        out.append(':')
        first = true
    }

    fun value(v: Any?) {
        comma()
        when (v) {
            null -> out.append("null")
            is Int, is Long, is Short -> out.append(v.toString())
            is Double -> out.append(if (v.isFinite()) v.toString() else "null")
            is Float -> out.append(if (v.isFinite()) v.toString() else "null")
            is Boolean -> out.append(v.toString())
            is ByteArray -> writeString(java.util.Base64.getEncoder().encodeToString(v))
            else -> writeString(v.toString())
        }
        first = false
    }

    fun number(v: Long) { comma(); out.append(v.toString()); first = false }

    fun flush() = out.flush()

    /**
     * JSON strings: quotes and backslashes escape, control characters become \u00XX, and everything
     * else - rupee signs, Tamil, emoji from a customer's name - passes through as UTF-8.
     */
    private fun writeString(s: String) {
        out.append('"')
        for (ch in s) {
            when (ch) {
                '"' -> out.append("\\\"")
                '\\' -> out.append("\\\\")
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                '\t' -> out.append("\\t")
                '\b' -> out.append("\\b")
                '\u000C' -> out.append("\\f")
                else ->
                    if (ch.code < 0x20) out.append(String.format("\\u%04x", ch.code))
                    else out.append(ch)
            }
        }
        out.append('"')
    }
}
