package com.swamendu.cckhata.data

import java.io.File

/**
 * The copy that leaves the computer.
 *
 * Ported from the Android app, whose comment says it best: *a backup on the same phone protects
 * against a bad restore, not against a lost phone.* The same is true of a PC - a copy in the same
 * folder survives a mistake, not a dead disk, a stolen machine or a fire.
 *
 * So the shop is asked, once a week, for one copy that goes somewhere else: a pen drive, a second
 * disk, a folder that is synced. Nothing is enforced; it is a nudge with a snooze.
 */
object OffDevice {

    private const val LAST = "lastOffDeviceMs"
    private const val SNOOZED = "offDeviceSnoozedMs"
    private val WEEK = 7L * 24L * 3600L * 1000L

    private fun get(db: Db, key: String): Long =
        (db.query("SELECT v FROM meta WHERE k = ?", key).firstOrNull()?.get("v") as? String)?.toLongOrNull() ?: 0L

    private fun put(db: Db, key: String, v: Long) =
        db.update("INSERT OR REPLACE INTO meta(k, v) VALUES(?, ?)", key, v.toString())

    /** Has a copy left this computer in the last week? */
    fun isDue(db: Db, now: Long = System.currentTimeMillis()): Boolean {
        val last = get(db, LAST)
        val snoozed = get(db, SNOOZED)
        if (now - snoozed < WEEK) return false
        return last == 0L || now - last > WEEK
    }

    /** Days since a copy left this computer, or -1 when none ever has. */
    fun daysAgo(db: Db, now: Long = System.currentTimeMillis()): Int {
        val last = get(db, LAST)
        if (last == 0L) return -1
        return ((now - last) / 86_400_000L).toInt()
    }

    fun markDone(db: Db, now: Long = System.currentTimeMillis()) {
        put(db, LAST, now)
        put(db, SNOOZED, 0L)
    }

    /** Not now - ask again in a week. */
    fun snooze(db: Db, now: Long = System.currentTimeMillis()) = put(db, SNOOZED, now)

    /**
     * Is this place off this computer?
     *
     * A folder under the shop's own data folder is not off-device, however it is named. Anything
     * else - another drive, a mapped network path, a pen drive - counts.
     */
    fun isOffDevice(target: File, dataRoot: File): Boolean = try {
        val t = target.absoluteFile.canonicalFile
        val root = dataRoot.absoluteFile.canonicalFile
        val sameDrive = t.path.substringBefore(':').equals(root.path.substringBefore(':'), true)
        !sameDrive || !t.path.startsWith(root.path)
    } catch (e: Exception) { true }

    /** A sentence for the dashboard. */
    fun line(db: Db, now: Long = System.currentTimeMillis()): String {
        val d = daysAgo(db, now)
        return when {
            d < 0 -> "No copy has ever left this computer. A copy on this PC does not survive a dead disk."
            d == 0 -> "A copy left this computer today."
            d == 1 -> "A copy left this computer yesterday."
            else -> "The last copy to leave this computer was " + d + " days ago."
        }
    }
}
