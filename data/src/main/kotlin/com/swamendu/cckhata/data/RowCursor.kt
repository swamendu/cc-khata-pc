package com.swamendu.cckhata.data

import java.sql.ResultSet
import java.util.concurrent.CancellationException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * One row at a time, without building a list of them.
 *
 * `Db.query` returns `List<Map<String, Any?>>`, and that habit has two costs. The first is memory:
 * a fifteen-column row in a `LinkedHashMap` costs about 1.4 KB, so five lakh bills is over half a
 * gigabyte before any export code runs. The second is a crash waiting for a good year: JDBC returns
 * an `Integer` for a number that fits in 32 bits and a `Long` for one that does not, so
 * `row["total"] as Int` works all year and then throws on the one bill that crosses
 * twenty-one crore paise.
 *
 * This cursor is a view over the row the driver is holding *right now*. It is valid only inside the
 * lambda it was handed to, and it says so if anyone keeps it.
 */
class RowCursor internal constructor(
    private val rs: ResultSet,
    val columnNames: Array<String>,
    private val indexByName: Map<String, Int>
) {
    internal var active: Boolean = true

    private fun check() {
        check(active) { "This row is no longer valid - read what you need inside the block" }
    }

    fun long(name: String): Long { check(); return rs.getLong(col(name)) }
    fun longOrNull(name: String): Long? { check(); val v = rs.getLong(col(name)); return if (rs.wasNull()) null else v }
    fun int(name: String): Int { check(); return rs.getInt(col(name)) }
    fun intOrNull(name: String): Int? { check(); val v = rs.getInt(col(name)); return if (rs.wasNull()) null else v }
    fun double(name: String): Double { check(); return rs.getDouble(col(name)) }
    fun string(name: String): String { check(); return rs.getString(col(name)) ?: "" }
    fun stringOrNull(name: String): String? { check(); return rs.getString(col(name)) }

    /** Only for a column whose type genuinely varies, such as a JSON blob. */
    fun raw(name: String): Any? { check(); return rs.getObject(col(name)) }

    private fun col(name: String): Int =
        indexByName[name] ?: error("No column '" + name + "' in this query. Have: " + columnNames.joinToString())
}

/**
 * A streaming read on the write connection.
 *
 * It is serialised against writes by the caller, so a long export on this connection still holds
 * the counter up. That is why the heavy ones are meant to move to a read-only snapshot later.
 */
fun Db.each(
    sql: String,
    vararg args: Any?,
    cancelled: AtomicBoolean? = null,
    onRow: (RowCursor) -> Unit
): Long {
    conn.prepareStatement(sql).use { ps ->
        args.forEachIndexed { i, a -> ps.setObject(i + 1, a) }
        ps.executeQuery().use { rs ->
            val md = rs.metaData
            val n = md.columnCount
            val names = Array(n) { i -> md.getColumnLabel(i + 1) }
            val index = HashMap<String, Int>(n * 2)
            for (i in 0 until n) index[names[i]] = i + 1
            val cursor = RowCursor(rs, names, index)
            var count = 0L
            try {
                while (rs.next()) {
                    // cooperative, every 1024 rows: Statement.cancel() on a shared sqlite
                    // connection interrupts every statement on it, including a bill being saved
                    if (cancelled != null && (count and 0x3FFL) == 0L && cancelled.get()) {
                        throw CancellationException("Stopped after " + count + " rows")
                    }
                    onRow(cursor)
                    count++
                }
            } finally {
                cursor.active = false
            }
            return count
        }
    }
}
