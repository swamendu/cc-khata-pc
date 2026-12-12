package com.swamendu.cckhata.data

import java.sql.Connection
import java.sql.DriverManager

/**
 * Replaces android.database.sqlite.SQLiteDatabase. Same raw SQL, same ? bindings -
 * this is the whole point of the port being cheap: not one query changes.
 */
class Db private constructor(val conn: Connection) : AutoCloseable {

    /** What the database is actually set to, for the Diagnostics screen and the health check. */
    fun settings(): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for (k in listOf("journal_mode", "synchronous", "foreign_keys", "cache_size",
            "temp_store", "mmap_size", "busy_timeout", "page_size")) {
            val v = query("PRAGMA " + k).firstOrNull()?.values?.firstOrNull()
            out[k] = v?.toString() ?: ""
        }
        return out
    }

    fun exec(sql: String) {
        conn.createStatement().use { it.execute(sql) }
    }

    fun update(sql: String, vararg args: Any?): Int =
        conn.prepareStatement(sql).use { ps ->
            args.forEachIndexed { i, a -> ps.setObject(i + 1, a) }
            ps.executeUpdate()
        }

    fun query(sql: String, vararg args: Any?): List<Map<String, Any?>> {
        val out = mutableListOf<Map<String, Any?>>()
        conn.prepareStatement(sql).use { ps ->
            args.forEachIndexed { i, a -> ps.setObject(i + 1, a) }
            ps.executeQuery().use { rs ->
                val md = rs.metaData
                while (rs.next()) {
                    val row = LinkedHashMap<String, Any?>()
                    for (c in 1..md.columnCount) row[md.getColumnName(c)] = rs.getObject(c)
                    out.add(row)
                }
            }
        }
        return out
    }

    fun <T> tx(block: () -> T): T {
        val prev = conn.autoCommit
        conn.autoCommit = false
        try {
            val r = block()
            conn.commit()
            return r
        } catch (e: Exception) {
            conn.rollback()
            throw e
        } finally {
            conn.autoCommit = prev
        }
    }

    /**
     * Closes the book.
     *
     * `PRAGMA optimize` lets SQLite fold what it has learned about this book's queries into the
     * planner's statistics, so the next open starts with good plans instead of relearning them.
     */
    override fun close() {
        runCatching { conn.createStatement().use { it.execute("PRAGMA optimize") } }
        conn.close()
    }

    /** The fast integrity check: page links and index order, not every row. */
    fun quickCheck(): String =
        query("PRAGMA quick_check").firstOrNull()?.values?.firstOrNull()?.toString() ?: ""

    companion object {
        fun open(path: String): Db {
            Class.forName("org.sqlite.JDBC")
            val c = DriverManager.getConnection("jdbc:sqlite:$path")
            c.createStatement().use {
                // WAL: a report can be read while a bill is being written. It also means the
                // database is three files on disk (-wal, -shm beside the .db), so a copy of just
                // shop.db is not a backup - see PenDrive.snapshot.
                it.execute("PRAGMA journal_mode=WAL")
                // FULL, not NORMAL. A power cut must not roll back a printed GST invoice: that
                // leaves a serial gap and an IMEI gone from stock with nothing to show for it.
                // The cost is one flush per commit, which a counter never notices.
                it.execute("PRAGMA synchronous=FULL")
                it.execute("PRAGMA foreign_keys=ON")
                it.execute("PRAGMA busy_timeout=5000")
                // 32 MB of page cache, in kibibytes because the value is negative. A shop PC runs
                // this alongside Compose and its own graphics stack, so the cache stays modest.
                it.execute("PRAGMA cache_size=-32768")
                // sorts and temporary tables go to disk, not to native RAM: the big sorts in this
                // app are the repair rebuilds, which are exactly where memory is tightest
                it.execute("PRAGMA temp_store=FILE")
                // left off deliberately: on Windows it stops VACUUM from truncating the file and
                // turns a disk read fault into a signal that kills the JVM
                it.execute("PRAGMA mmap_size=0")
            }
            return Db(c)
        }
    }
}
