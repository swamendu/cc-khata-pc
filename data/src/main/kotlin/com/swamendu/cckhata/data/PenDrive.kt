package com.swamendu.cckhata.data

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/**
 * A copy of the book a shopkeeper can carry on a pen drive.
 *
 * The app runs in WAL mode, which means the database is **three files** on disk: `shop.db` and,
 * beside it, `shop.db-wal` and `shop.db-shm`. Everything billed since the last checkpoint lives in
 * the `-wal` file.
 *
 * So the thing a shop does naturally - open the folder, copy `shop.db` to a pen drive - copies a
 * book with the recent invoices missing. Worse, copying a `shop.db` back over a folder that still
 * holds an orphaned `-wal` makes SQLite replay the wrong log, which is how a book gets destroyed.
 *
 * `VACUUM INTO` writes one consistent, compacted file with no sidecars, while the shop keeps
 * billing. That is the only copy worth trusting, so this is what the button does.
 */
object PenDrive {

    data class Result(
        val ok: Boolean,
        val note: String,
        val file: File? = null,
        val bytes: Long = 0,
        val bills: Int = 0,
        val checksum: String = ""
    )

    /**
     * Writes a single-file snapshot to [target] and proves it opens before returning.
     *
     * VACUUM INTO refuses a target that already exists, so the snapshot is written beside it and
     * moved into place - which also means a half-written copy can never replace a good one.
     */
    fun snapshot(db: Db, target: File): Result {
        val parent = target.absoluteFile.parentFile ?: return Result(false, "That folder does not exist")
        if (!parent.exists()) parent.mkdirs()
        val tmp = File(parent, "." + target.name + ".building")
        tmp.delete()

        return try {
            // no transaction around this: VACUUM cannot run inside one
            db.exec("VACUUM INTO '" + tmp.absolutePath.replace("'", "''") + "'")
            if (!tmp.exists() || tmp.length() == 0L) return Result(false, "The copy came out empty")

            // prove it opens and holds what it should, before it replaces anything
            val copy = Db.open(tmp.absolutePath)
            val check = try {
                val q = copy.query("PRAGMA quick_check").firstOrNull()?.values?.firstOrNull()?.toString() ?: ""
                val bills = (copy.query("SELECT COUNT(*) AS n FROM bills").firstOrNull()?.get("n") as? Number)?.toInt() ?: 0
                q to bills
            } finally { copy.close() }

            if (!check.first.equals("ok", true)) {
                tmp.delete()
                return Result(false, "The copy did not pass its own check: " + check.first)
            }

            Files.move(tmp.toPath(), target.toPath(),
                StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)

            Result(true, "A single file, ready to carry", target, target.length(), check.second, sha256(target))
        } catch (e: Exception) {
            tmp.delete()
            Result(false, "The copy could not be made: " + (e.message ?: e.toString()))
        }
    }

    /**
     * Before a copy is ever written back over the book, the sidecars must go.
     *
     * An orphaned `-wal` beside a restored `shop.db` is replayed into it, which is not a restore -
     * it is two books mixed together.
     */
    fun clearSidecars(dbFile: File): List<String> {
        val removed = mutableListOf<String>()
        for (suffix in listOf("-wal", "-shm", "-journal")) {
            val f = File(dbFile.absolutePath + suffix)
            if (f.exists() && f.delete()) removed.add(f.name)
        }
        return removed
    }

    fun sidecarsPresent(dbFile: File): List<String> =
        listOf("-wal", "-shm", "-journal")
            .map { dbFile.name + it }
            .filter { File(dbFile.absolutePath + it.substring(dbFile.name.length)).exists() }

    fun sha256(f: File): String = try {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        md.digest().joinToString("") { String.format("%02x", it) }
    } catch (e: Exception) { "" }

    /** One sentence for the screen. */
    fun describe(r: Result): String =
        if (r.ok) r.bills.toString() + " bills in one file, " +
            String.format(java.util.Locale.ENGLISH, "%.1f MB", r.bytes / 1_048_576.0) +
            " - copy this file, not the database"
        else r.note
}
