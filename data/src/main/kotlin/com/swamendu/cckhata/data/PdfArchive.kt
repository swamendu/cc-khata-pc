package com.swamendu.cckhata.data

import java.security.MessageDigest

/**
 * The invoice as it was actually issued.
 *
 * The Android app rebuilds every PDF from the stored record and keeps nothing on disk, which is
 * why a reprint can differ from the paper the customer walked out with: a font falls back, a
 * rounding changes, the layout shifts by a point. Nothing is wrong - it is simply not the same
 * document.
 *
 * Here the bytes that were produced are kept, so a reprint is the original. It is a convenience,
 * not part of the books: the archive is **not** carried in a `.pkh` backup, because a PDF of a bill
 * can always be rebuilt from the bill, and carrying thousands of them would make the backup file
 * enormous.
 */
object PdfArchive {

    const val KEEP = 300

    fun sha(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    fun store(db: Db, inv: String, bytes: ByteArray, now: Long = System.currentTimeMillis()): Boolean = try {
        require(inv.isNotBlank()) { "say which bill" }
        require(bytes.isNotEmpty()) { "there is nothing to keep" }
        db.update(
            "INSERT OR REPLACE INTO bill_pdfs(inv, ms, bytes, sha, madeMs) VALUES(?,?,?,?,?)",
            inv.trim(), now, bytes, sha(bytes), now
        )
        prune(db)
        true
    } catch (e: Exception) { false }

    fun get(db: Db, inv: String): ByteArray? =
        try {
            (db.query("SELECT bytes FROM bill_pdfs WHERE inv = ?", inv.trim()).firstOrNull()?.get("bytes")) as? ByteArray
        } catch (e: Exception) { null }

    fun has(db: Db, inv: String): Boolean =
        (db.query("SELECT COUNT(*) AS n FROM bill_pdfs WHERE inv = ?", inv.trim())
            .firstOrNull()?.get("n") as? Number)?.toInt()?.let { it > 0 } ?: false

    fun count(db: Db): Int =
        (db.query("SELECT COUNT(*) AS n FROM bill_pdfs").firstOrNull()?.get("n") as? Number)?.toInt() ?: 0

    /** The newest [keep] are kept; a shop's disk is not infinite. */
    fun prune(db: Db, keep: Int = KEEP): Int {
        val total = count(db)
        if (total <= keep) return 0
        val drop = total - keep
        db.update(
            "DELETE FROM bill_pdfs WHERE inv IN (SELECT inv FROM bill_pdfs ORDER BY madeMs ASC LIMIT ?)", drop
        )
        return drop
    }

    fun clear(db: Db): Int {
        val n = count(db)
        db.update("DELETE FROM bill_pdfs")
        return n
    }
}
