package com.swamendu.cckhata.data

import java.io.InputStream
import java.io.OutputStream
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.CipherInputStream
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * An encrypted backup that can be written and read a megabyte at a time.
 *
 * AES-GCM carries **one** authentication tag for the whole message. That is fine for a settings
 * file and impossible for a book of five lakh bills: the reader has to hold the entire payload
 * before `doFinal` can say whether any of it is genuine. The JCE buffers it internally, capped at
 * about 2.15 GB, so a large encrypted backup could be written but never opened.
 *
 * So the payload is cut into 1 MB chunks, each with its own tag. Every chunk is bound to its
 * position and to whether it is the last one, which stops a file being reordered, truncated, or
 * spliced from another backup:
 *
 *   magic "PKH2" | salt 16 | base IV 12 | [ length 4 | ciphertext + tag ] ...
 *
 * The nonce for a chunk is the base IV with the chunk number XOR-ed into its last four bytes, so
 * every chunk gets a different nonce without storing one per chunk. AAD is the chunk number plus a
 * last-chunk flag.
 *
 * Files written by the older single-tag format ("PKH1") are still read - see [Backup.readFile].
 */
object ChunkedCipher {

    const val MAGIC = "PKH2"
    private const val CHUNK = 1 shl 20          // 1 MB
    private const val TAG_BITS = 128
    private const val ITERATIONS = 120_000
    private const val SALT = 16
    private const val IV = 12

    data class Header(val salt: ByteArray, val iv: ByteArray)

    fun key(password: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(password.toCharArray(), salt, ITERATIONS, 256)
        return SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES")
    }

    private fun nonceFor(iv: ByteArray, index: Int): ByteArray {
        val n = iv.copyOf()
        n[8] = (n[8].toInt() xor (index ushr 24 and 0xFF)).toByte()
        n[9] = (n[9].toInt() xor (index ushr 16 and 0xFF)).toByte()
        n[10] = (n[10].toInt() xor (index ushr 8 and 0xFF)).toByte()
        n[11] = (n[11].toInt() xor (index and 0xFF)).toByte()
        return n
    }

    private fun aad(index: Int, last: Boolean): ByteArray = byteArrayOf(
        (index ushr 24 and 0xFF).toByte(), (index ushr 16 and 0xFF).toByte(),
        (index ushr 8 and 0xFF).toByte(), (index and 0xFF).toByte(),
        if (last) 1 else 0
    )

    /** Writes the header, then each chunk as it fills. */
    class Encrypting(private val out: OutputStream, password: String) : OutputStream() {
        private val salt = ByteArray(SALT).also { SecureRandom().nextBytes(it) }
        private val iv = ByteArray(IV).also { SecureRandom().nextBytes(it) }
        private val key = key(password, salt)
        private val buffer = ByteArray(CHUNK)
        private var used = 0
        private var index = 0
        private var closed = false

        init {
            out.write(MAGIC.toByteArray(Charsets.US_ASCII))
            out.write(salt)
            out.write(iv)
        }

        override fun write(b: Int) { write(byteArrayOf(b.toByte()), 0, 1) }

        override fun write(b: ByteArray, off: Int, len: Int) {
            var o = off
            var remaining = len
            while (remaining > 0) {
                val take = minOf(remaining, CHUNK - used)
                System.arraycopy(b, o, buffer, used, take)
                used += take; o += take; remaining -= take
                if (used == CHUNK) flushChunk(last = false)
            }
        }

        private fun flushChunk(last: Boolean) {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, nonceFor(iv, index)))
            cipher.updateAAD(aad(index, last))
            val enc = cipher.doFinal(buffer, 0, used)
            out.write(byteArrayOf(if (last) 1 else 0))
            out.write(byteArrayOf(
                (enc.size ushr 24 and 0xFF).toByte(), (enc.size ushr 16 and 0xFF).toByte(),
                (enc.size ushr 8 and 0xFF).toByte(), (enc.size and 0xFF).toByte()))
            out.write(enc)
            index++
            used = 0
        }

        override fun flush() { out.flush() }

        override fun close() {
            if (closed) return
            closed = true
            flushChunk(last = true)     // always a final chunk, even when it is empty
            out.flush()
            // the caller owns the file: this closes only the cipher layer
        }
    }

    /**
     * Reads one chunk at a time.
     *
     * Only the chunk being handed over is in memory, so an encrypted restore of a large book costs
     * a megabyte, not a gigabyte.
     */
    class Decrypting(private val input: InputStream, password: String) : InputStream() {
        private val key: SecretKeySpec
        private val iv: ByteArray
        private var buffer: ByteArray = ByteArray(0)
        private var pos = 0
        private var index = 0
        private var finished = false

        init {
            val magic = ByteArray(4)
            if (input.read(magic) != 4 || String(magic, Charsets.US_ASCII) != MAGIC) {
                throw IllegalStateException("not a chunked backup")
            }
            val salt = ByteArray(SALT)
            if (input.read(salt) != SALT) throw IllegalStateException("the file ends early")
            iv = ByteArray(IV)
            if (input.read(iv) != IV) throw IllegalStateException("the file ends early")
            key = key(password, salt)
        }

        private fun fill(): Boolean {
            if (finished) return false
            val flag = input.read()
            if (flag == -1) { finished = true; return false }
            val head = ByteArray(4)
            var got = 0
            while (got < 4) {
                val n = input.read(head, got, 4 - got)
                if (n <= 0) throw IllegalStateException("the file is damaged")
                got += n
            }
            val len = ((head[0].toInt() and 0xFF) shl 24) or ((head[1].toInt() and 0xFF) shl 16) or
                ((head[2].toInt() and 0xFF) shl 8) or (head[3].toInt() and 0xFF)
            if (len < 0 || len > CHUNK + 64) throw IllegalStateException("the file is damaged")

            val enc = ByteArray(len)
            var read = 0
            while (read < len) {
                val n = input.read(enc, read, len - read)
                if (n <= 0) throw IllegalStateException("the file is damaged")
                read += n
            }

            val last = flag == 1
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, nonceFor(iv, index)))
            cipher.updateAAD(aad(index, last))
            buffer = try { cipher.doFinal(enc) } catch (e: Exception) {
                throw IllegalStateException("wrong password, or the file is damaged")
            }
            pos = 0
            index++
            if (last) finished = true
            return true
        }

        override fun read(): Int {
            while (pos >= buffer.size) {
                if (!fill()) return -1
            }
            return buffer[pos++].toInt() and 0xFF
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            while (pos >= buffer.size) {
                if (!fill()) return -1
            }
            val n = minOf(len, buffer.size - pos)
            System.arraycopy(buffer, pos, b, off, n)
            pos += n
            return n
        }

        override fun close() { /* the caller owns the file */ }
    }
}
