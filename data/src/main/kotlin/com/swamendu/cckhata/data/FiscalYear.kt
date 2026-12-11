package com.swamendu.cckhata.data

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Which year the app is looking through.
 *
 * Ported from the Android app's `activeFy` / `availableFys`. The bills never move - changing the
 * year only changes the window, which is why this is a setting and not a filter buried in a report.
 *
 * A year is named the way an invoice names it: 2627 means 1 April 2026 to 31 March 2027.
 */
object FiscalYear {

    private const val KEY = "activeFy"

    fun label(startYear: Int): String =
        (startYear % 100).toString().padStart(2, '0') + ((startYear + 1) % 100).toString().padStart(2, '0')

    /** The year a date falls in - April to March, never the calendar year. */
    fun of(ms: Long): String {
        val c = Calendar.getInstance().apply { timeInMillis = ms }
        val y = c.get(Calendar.YEAR)
        return label(if (c.get(Calendar.MONTH) + 1 >= 4) y else y - 1)
    }

    fun current(now: Long = System.currentTimeMillis()): String = of(now)

    /** The first moment of a year, from its four-digit label. */
    fun start(fy: String): Long {
        val startYear = 2000 + (fy.take(2).toIntOrNull() ?: 0)
        val c = Calendar.getInstance().apply {
            clear()
            set(startYear, Calendar.APRIL, 1, 0, 0, 0)
        }
        return c.timeInMillis
    }

    fun end(fy: String): Long {
        val c = Calendar.getInstance().apply {
            timeInMillis = start(fy)
            add(Calendar.YEAR, 1)
        }
        return c.timeInMillis
    }

    /** The years the books actually hold, newest first. */
    fun available(db: Db, now: Long = System.currentTimeMillis()): List<String> {
        val lo = (db.query("SELECT IFNULL(MIN(ms),0) AS v FROM bills").firstOrNull()?.get("v") as? Number)?.toLong() ?: 0L
        val hi = (db.query("SELECT IFNULL(MAX(ms),0) AS v FROM bills").firstOrNull()?.get("v") as? Number)?.toLong() ?: 0L
        val here = current(now)
        if (lo <= 0L || hi <= 0L) return listOf(here)
        val out = LinkedHashSet<String>()
        out.add(here)
        var t = lo
        while (t <= hi) {
            out.add(of(t))
            val c = Calendar.getInstance().apply { timeInMillis = t; add(Calendar.YEAR, 1) }
            t = c.timeInMillis
        }
        return out.sortedDescending()
    }

    fun active(db: Db, now: Long = System.currentTimeMillis()): String {
        val v = db.query("SELECT v FROM meta WHERE k = ?", KEY).firstOrNull()?.get("v") as? String ?: ""
        val clean = v.trim()
        return if (clean.length == 4 && clean.all { it.isDigit() }) clean else current(now)
    }

    fun setActive(db: Db, fy: String) {
        val clean = fy.trim()
        require(clean.length == 4 && clean.all { it.isDigit() }) { "a financial year is four digits, like 2627" }
        db.update("INSERT OR REPLACE INTO meta(k, v) VALUES(?, ?)", KEY, clean)
    }

    /** A sentence for the screen. */
    fun describe(fy: String): String {
        val s = 2000 + (fy.take(2).toIntOrNull() ?: 0)
        return "FY " + fy + "  ·  1 Apr " + s + " to 31 Mar " + (s + 1)
    }

    fun monthLabel(ms: Long): String =
        SimpleDateFormat("MMM yyyy", Locale.ENGLISH).format(Date(ms))
}
