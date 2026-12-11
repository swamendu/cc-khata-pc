package com.swamendu.cckhata.data

import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The copy the shop never has to remember to make.
 *
 * Ported from `autoBackupIfDue`. The moment is the launch, and only the launch: the app is running,
 * nobody is halfway through a bill, and the file is quiet. A timer during the day would fire in the
 * middle of a sale; closing time never comes, because a counter's app is never closed.
 *
 * Twenty hours, not twenty-four, so a shop that opens early still gets its copy that morning.
 */
object StartupBackup {

    /** Writes a copy if one is due, and says what happened. Null means nothing was needed. */
    fun runOnce(db: Db, root: File, now: Long = System.currentTimeMillis()): String? = try {
        val f = AutoBackup.runIfDue(db, root, now)
        if (f == null) null else "Automatic copy: " + f.name
    } catch (e: Exception) {
        "Automatic copy failed: " + (e.message ?: e.toString())
    }

    /** When the last copy was made, and how many are kept - what the dashboard shows. */
    fun lastLine(db: Db, root: File, now: Long = System.currentTimeMillis()): String {
        val last = AutoBackup.lastMs(db)
        val kept = AutoBackup.files(root).size
        if (last <= 0L) return "No automatic copy yet"
        val days = ((now - last) / 86_400_000L).toInt()
        val when_ = SimpleDateFormat("d MMM, HH:mm", Locale.ENGLISH).format(Date(last))
        val age = when {
            days <= 0 -> "today"
            days == 1 -> "yesterday"
            else -> days.toString() + " days ago"
        }
        return "Last copy " + when_ + " (" + age + ") - " + kept + " kept"
    }

    /** Should the shop be told the copy is getting old? */
    fun isStale(db: Db, now: Long = System.currentTimeMillis()): Boolean {
        val last = AutoBackup.lastMs(db)
        if (last <= 0L) return false
        return now - last >= 3L * AutoBackup.DUE_AFTER_MS
    }
}
