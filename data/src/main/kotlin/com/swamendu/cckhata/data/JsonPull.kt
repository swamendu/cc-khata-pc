package com.swamendu.cckhata.data

import java.io.Reader

/**
 * Reads JSON one token at a time, straight off the stream.
 *
 * `org.json` builds the whole document as a tree, which is fine for a settings file and impossible
 * for a book with five lakh bills: the tree is several times the size of the text it came from.
 *
 * This knows only what a backup contains - objects, arrays, names and scalars - and holds nothing
 * but the token it just read.
 */
class JsonPull(private val input: Reader) {

    private var pushed = -2
    private var line = 1

    private fun read(): Int {
        if (pushed != -2) { val c = pushed; pushed = -2; return c }
        val c = input.read()
        if (c == '\n'.code) line++
        return c
    }

    private fun push(c: Int) { pushed = c }

    private fun skipSpace() {
        while (true) {
            val c = read()
            if (c == -1) return
            if (c != ' '.code && c != '\n'.code && c != '\r'.code && c != '\t'.code) { push(c); return }
        }
    }

    /** The next token. [Tok.Eof] at the end. */
    fun next(): Tok {
        skipSpace()
        val c = read()
        return when (c) {
            -1 -> Tok.Eof
            '{'.code -> Tok.BeginObject
            '}'.code -> Tok.EndObject
            '['.code -> Tok.BeginArray
            ']'.code -> Tok.EndArray
            ','.code, ':'.code -> next()
            '"'.code -> Tok.Str(readString())
            't'.code -> { expect("rue"); Tok.Lit(true) }
            'f'.code -> { expect("alse"); Tok.Lit(false) }
            'n'.code -> { expect("ull"); Tok.Lit(null) }
            else -> { push(c); Tok.Num(readNumber()) }
        }
    }

    private fun expect(rest: String) {
        for (ch in rest) {
            val c = read()
            if (c != ch.code) throw IllegalStateException("not JSON at line " + line)
        }
    }

    private fun readString(): String {
        val sb = StringBuilder()
        while (true) {
            val c = read()
            if (c == -1) throw IllegalStateException("the file ends inside a string")
            when (c) {
                '"'.code -> return sb.toString()
                '\\'.code -> when (val e = read()) {
                    '"'.code -> sb.append('"')
                    '\\'.code -> sb.append('\\')
                    '/'.code -> sb.append('/')
                    'b'.code -> sb.append('\b')
                    'f'.code -> sb.append('\u000C')
                    'n'.code -> sb.append('\n')
                    'r'.code -> sb.append('\r')
                    't'.code -> sb.append('\t')
                    'u'.code -> {
                        val hex = StringBuilder()
                        for (i in 0 until 4) hex.append(read().toChar())
                        sb.append(hex.toString().toInt(16).toChar())
                    }
                    else -> throw IllegalStateException("bad escape at line " + line)
                }
                else -> sb.append(c.toChar())
            }
        }
    }

    /**
     * A number stays whole when it has no point or exponent.
     *
     * This matters: `bills.ms` is the primary key, and writing it back as 1.8E12 instead of
     * 1800000000000 would put a real number where an integer belongs.
     */
    private fun readNumber(): Number {
        val sb = StringBuilder()
        var whole = true
        while (true) {
            val c = read()
            if (c == -1) break
            val ch = c.toChar()
            if (ch.isDigit() || ch == '-' || ch == '+') { sb.append(ch); continue }
            if (ch == '.' || ch == 'e' || ch == 'E') { whole = false; sb.append(ch); continue }
            push(c); break
        }
        val s = sb.toString()
        return if (whole) (s.toLongOrNull() ?: s.toDouble()) else (s.toDoubleOrNull() ?: 0.0)
    }

    /** Skips to the end of an object whose `{` has already been read. */
    fun skipRestOfObject() {
        var depth = 1
        while (depth > 0) {
            when (next()) {
                is Tok.BeginObject, is Tok.BeginArray -> depth++
                is Tok.EndObject, is Tok.EndArray -> depth--
                Tok.Eof -> return
                else -> {}
            }
        }
    }

    /** Skips a value of any shape, for a key this build does not know. */
    fun skipValue() {
        when (val t = next()) {
            is Tok.BeginObject -> {
                var depth = 1
                while (depth > 0) {
                    when (next()) {
                        is Tok.BeginObject, is Tok.BeginArray -> depth++
                        is Tok.EndObject, is Tok.EndArray -> depth--
                        Tok.Eof -> return
                        else -> {}
                    }
                }
            }
            is Tok.BeginArray -> {
                var depth = 1
                while (depth > 0) {
                    when (next()) {
                        is Tok.BeginObject, is Tok.BeginArray -> depth++
                        is Tok.EndObject, is Tok.EndArray -> depth--
                        Tok.Eof -> return
                        else -> {}
                    }
                }
            }
            else -> {}
        }
    }
}

sealed class Tok {
    object BeginObject : Tok()
    object EndObject : Tok()
    object BeginArray : Tok()
    object EndArray : Tok()
    object Eof : Tok()
    data class Name(val value: String) : Tok()
    data class Str(val value: String) : Tok()
    data class Num(val value: Number) : Tok()
    data class Lit(val value: Any?) : Tok()
}
