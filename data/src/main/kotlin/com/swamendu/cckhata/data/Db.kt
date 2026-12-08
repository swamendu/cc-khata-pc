package com.swamendu.cckhata.data

import java.sql.Connection
import java.sql.DriverManager

/**
 * Replaces android.database.sqlite.SQLiteDatabase. Same raw SQL, same ? bindings -
 * this is the whole point of the port being cheap: not one query changes.
 */
class Db private constructor(val conn: Connection) : AutoCloseable {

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

    override fun close() = conn.close()

    companion object {
        fun open(path: String): Db {
            Class.forName("org.sqlite.JDBC")
            val c = DriverManager.getConnection("jdbc:sqlite:$path")
            c.createStatement().use {
                it.execute("PRAGMA journal_mode=WAL")
                it.execute("PRAGMA foreign_keys=ON")
                it.execute("PRAGMA busy_timeout=5000")
            }
            return Db(c)
        }
    }
}
