package com.swamendu.cckhata.data

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * The month that has gone to the government.
 *
 * Ported from the Android app's `reported` flag and its two triggers. Once a return is filed, the
 * bills behind it must stop moving: an invoice that has been declared and then quietly edited is a
 * mismatch between the shop's book and its return, and that is the thing a notice is made of.
 *
 * The freeze is enforced by the database itself, not by the screen, so a repair tool or a merge
 * cannot step around it either.
 */
object Filed {

    private val MONTH = SimpleDateFormat("MMM yyyy", Locale.ENGLISH)
    private val ISO = SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH)

    /** The first moment of the month that [ms] falls in. */
    fun monthStart(ms: Long): Long {
        val c = Calendar.getInstance().apply {
            timeInMillis = ms
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        return c.timeInMillis
    }

    fun monthEnd(ms: Long): Long {
        val c = Calendar.getInstance().apply {
            timeInMillis = monthStart(ms)
            add(Calendar.MONTH, 1)
        }
        return c.timeInMillis
    }

    fun monthLabel(ms: Long): String = MONTH.format(Date(monthStart(ms)))

    /** Marks every real bill in the month as reported, and puts the freeze in place. */
    fun markMonth(db: Db, anyMsInMonth: Long): Int {
        val from = monthStart(anyMsInMonth)
        val to = monthEnd(anyMsInMonth)
        installFreeze(db)
        val n = db.query(
            "SELECT COUNT(*) AS n FROM bills WHERE ms >= ? AND ms < ? AND IFNULL(reported,0)=0",
            from, to
        ).firstOrNull()?.get("n") as? Number ?: 0
        db.update("UPDATE bills SET reported = 1 WHERE ms >= ? AND ms < ? AND IFNULL(reported,0)=0", from, to)
        db.update(
            "INSERT OR REPLACE INTO filed_months(monthMs, label, filedMs) VALUES(?,?,?)",
            from, monthLabel(from), System.currentTimeMillis()
        )
        return n.toInt()
    }

    /** A month that has been filed cannot be unfiled from the app: that is a correction, not a toggle. */
    fun isFiled(db: Db, anyMsInMonth: Long): Boolean =
        (db.query("SELECT COUNT(*) AS n FROM filed_months WHERE monthMs = ?", monthStart(anyMsInMonth))
            .firstOrNull()?.get("n") as? Number)?.toInt()?.let { it > 0 } ?: false

    fun filedMonths(db: Db): List<Pair<Long, String>> =
        db.query("SELECT monthMs, label FROM filed_months ORDER BY monthMs DESC")
            .map { ((it["monthMs"] as? Number)?.toLong() ?: 0L) to (it["label"] as? String ?: "") }

    fun reportedBills(db: Db): Int =
        (db.query("SELECT COUNT(*) AS n FROM bills WHERE IFNULL(reported,0)=1").firstOrNull()?.get("n") as? Number)?.toInt() ?: 0

    /**
     * The triggers that make the freeze real.
     *
     * Installed on demand and re-installed after a restore, because a restore rebuilds the database
     * and a trigger is part of it.
     */
    fun installFreeze(db: Db): Boolean = try {
        db.update(
            """CREATE TRIGGER IF NOT EXISTS trg_bills_frozen_update
               BEFORE UPDATE ON bills WHEN OLD.reported = 1
               BEGIN SELECT RAISE(ABORT, 'This bill is in a filed return. Issue a credit note instead.'); END"""
        )
        db.update(
            """CREATE TRIGGER IF NOT EXISTS trg_bills_frozen_delete
               BEFORE DELETE ON bills WHEN OLD.reported = 1
               BEGIN SELECT RAISE(ABORT, 'This bill is in a filed return and cannot be deleted.'); END"""
        )
        true
    } catch (e: Exception) { false }

    fun hasFreeze(db: Db): Boolean =
        (db.query("SELECT COUNT(*) AS n FROM sqlite_master WHERE type='trigger' AND name='trg_bills_frozen_update'")
            .firstOrNull()?.get("n") as? Number)?.toInt()?.let { it > 0 } ?: false
}
