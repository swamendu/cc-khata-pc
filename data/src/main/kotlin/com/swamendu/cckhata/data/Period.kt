package com.swamendu.cckhata.data

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * The period every figure is read through - the way Tally does it.
 *
 * Tally's F2 is not a "financial year selector": it is **From date and To date**, and every report
 * on screen obeys it. That matters in a shop, because the questions are not always yearly - *what
 * did I sell last week*, *what did this month come to before I file*, *what was the Diwali fortnight
 * worth*. A year-only switch cannot answer any of those.
 *
 * So the window is a pair of dates, held in one place, with the presets a shop actually asks for.
 * The financial year is still known - it is derived from the period, not the other way round.
 */
object Period {

    private const val FROM = "period.from"
    private const val TO = "period.to"
    private val DAY = SimpleDateFormat("d MMM yyyy", Locale.ENGLISH)
    private val ISO = SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH)

    private fun get(db: Db, key: String): Long =
        (db.query("SELECT v FROM meta WHERE k = ?", key).firstOrNull()?.get("v") as? String)?.toLongOrNull() ?: 0L

    private fun put(db: Db, key: String, v: Long) =
        db.update("INSERT OR REPLACE INTO meta(k, v) VALUES(?, ?)", key, v.toString())

    fun startOfDay(ms: Long): Long = Calendar.getInstance().apply {
        timeInMillis = ms
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    fun startOfMonth(ms: Long): Long = Calendar.getInstance().apply {
        timeInMillis = startOfDay(ms)
        set(Calendar.DAY_OF_MONTH, 1)
    }.timeInMillis

    fun addMonths(ms: Long, n: Int): Long = Calendar.getInstance().apply {
        timeInMillis = ms
        add(Calendar.MONTH, n)
    }.timeInMillis

    fun addDays(ms: Long, n: Int): Long = Calendar.getInstance().apply {
        timeInMillis = ms
        add(Calendar.DAY_OF_MONTH, n)
    }.timeInMillis

    data class Span(val from: Long, val to: Long) {
        val label: String get() = DAY.format(Date(from)) + "  to  " + DAY.format(Date(addDays(to, -1)))
        fun contains(ms: Long): Boolean = ms >= from && ms < to
        val days: Int get() = ((to - from) / 86_400_000L).toInt().coerceAtLeast(1)
        /** The year the period mostly sits in. */
        val fy: String get() = FiscalYear.of(from)
    }

    /** What the app is reading through now. Defaults to the financial year that contains today. */
    fun current(db: Db, now: Long = System.currentTimeMillis()): Span {
        val from = get(db, FROM)
        val to = get(db, TO)
        if (from > 0L && to > from) return Span(from, to)
        val fy = FiscalYear.current(now)
        return Span(FiscalYear.start(fy), FiscalYear.end(fy))
    }

    fun set(db: Db, from: Long, to: Long) {
        val f = startOfDay(from)
        val t = startOfDay(to)
        require(t > f) { "the period must end after it starts" }
        put(db, FROM, f); put(db, TO, t)
    }

    /** Back to the financial year that contains today. */
    fun reset(db: Db, now: Long = System.currentTimeMillis()) {
        val fy = FiscalYear.current(now)
        set(db, FiscalYear.start(fy), FiscalYear.end(fy))
    }

    // ---- the presets a shop asks for, in the order it asks for them

    fun thisMonth(now: Long = System.currentTimeMillis()): Pair<Long, Long> {
        val s = startOfMonth(now)
        return s to addMonths(s, 1)
    }

    fun lastMonth(now: Long = System.currentTimeMillis()): Pair<Long, Long> {
        val s = addMonths(startOfMonth(now), -1)
        return s to addMonths(s, 1)
    }

    fun thisFy(now: Long = System.currentTimeMillis()): Pair<Long, Long> {
        val fy = FiscalYear.current(now)
        return FiscalYear.start(fy) to FiscalYear.end(fy)
    }

    fun lastFy(now: Long = System.currentTimeMillis()): Pair<Long, Long> {
        val fy = FiscalYear.of(addMonths(startOfMonth(now), -12))
        return FiscalYear.start(fy) to FiscalYear.end(fy)
    }

    fun last30(now: Long = System.currentTimeMillis()): Pair<Long, Long> {
        val t = addDays(startOfDay(now), 1)
        return addDays(t, -30) to t
    }

    fun today(now: Long = System.currentTimeMillis()): Pair<Long, Long> {
        val s = startOfDay(now)
        return s to addDays(s, 1)
    }

    /** A date the way a shop types one: 2026-12-11, or 11-12-2026, or 11/12/2026. */
    fun parseDate(text: String): Long? {
        val t = text.trim()
        if (t.isEmpty()) return null
        for (pattern in listOf("yyyy-MM-dd", "dd-MM-yyyy", "dd/MM/yyyy", "d MMM yyyy")) {
            try {
                val f = SimpleDateFormat(pattern, Locale.ENGLISH).apply { isLenient = false }
                val d = f.parse(t) ?: continue
                return startOfDay(d.time)
            } catch (e: Exception) { }
        }
        return null
    }

    fun iso(ms: Long): String = ISO.format(Date(ms))
}
