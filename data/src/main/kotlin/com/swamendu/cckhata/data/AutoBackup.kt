package com.swamendu.cckhata.data

import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The copy the shop never has to remember to take, ported from `autoBackupIfDue`.
 *
 * Two details from the Android code are kept exactly:
 *  - **twenty hours, not twenty-four**, because "a shop that opens early still gets its copy that
 *    morning" - a fixed 24-hour clock would drift later every day.
 *  - **the newest seven are kept**, and the eighth oldest is deleted.
 */
object AutoBackup {

    const val DUE_AFTER_MS = 20L * 3600L * 1000L
    const val KEEP = 7
    private const val KEY = "lastAutoBackupMs"

    fun lastMs(db: Db): Long =
        (db.query("SELECT v FROM meta WHERE k = ?", KEY).firstOrNull()?.get("v") as? String)?.toLongOrNull() ?: 0L

    fun isDue(db: Db, now: Long = System.currentTimeMillis()): Boolean = now - lastMs(db) >= DUE_AFTER_MS

    fun dir(root: File): File = File(root, "auto-backups").apply { mkdirs() }

    fun files(root: File): List<File> =
        try { dir(root).listFiles()?.sortedByDescending { it.lastModified() } ?: emptyList() } catch (e: Exception) { emptyList() }

    /** Writes a dated copy if one is due. Returns the file, or null when nothing was needed. */
    fun runIfDue(db: Db, root: File, now: Long = System.currentTimeMillis()): File? {
        if (!isDue(db, now)) return null
        return run(db, root, now)
    }

    fun run(db: Db, root: File, now: Long = System.currentTimeMillis()): File? = try {
        val d = dir(root)
        val name = "auto-" + SimpleDateFormat("yyyyMMdd-HHmm", Locale.ENGLISH).format(Date(now)) + ".pkh"
        val f = File(d, name)
        Backup.writeFile(db, f, password = null)
        // keep the newest seven and let the rest go
        files(root).drop(KEEP).forEach { it.delete() }
        db.update("INSERT OR REPLACE INTO meta(k, v) VALUES(?, ?)", KEY, now.toString())
        f
    } catch (e: Exception) { null }
}
