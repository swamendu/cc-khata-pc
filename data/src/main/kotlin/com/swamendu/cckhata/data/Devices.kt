package com.swamendu.cckhata.data

import java.security.MessageDigest

data class DeviceRow(
    val id: Long,
    val name: String,
    val pairedMs: Long,
    val lastSeenMs: Long,
    val revoked: Boolean,
    /** What this phone may do; set from the person it belongs to, checked on every route. */
    val role: com.swamendu.cckhata.domain.Role = com.swamendu.cckhata.domain.Role.CASHIER
)

/**
 * A paired phone.
 *
 * Only a hash of the token is stored, so a copy of the database cannot be used to talk to the hub.
 * A revoked device is refused immediately and stays refused across a restart.
 */
object Devices {

    fun hash(token: String): String {
        val d = MessageDigest.getInstance("SHA-256").digest(token.trim().toByteArray())
        val sb = StringBuilder(64)
        for (b in d) {
            val v = b.toInt() and 0xFF
            sb.append("0123456789abcdef"[v ushr 4]).append("0123456789abcdef"[v and 0x0F])
        }
        return sb.toString()
    }

    fun pair(db: Db, name: String, token: String, now: Long = System.currentTimeMillis()): Long {
        require(token.isNotBlank()) { "a device needs a token" }
        db.update(
            "INSERT INTO devices(name, tokenHash, pairedMs, lastSeenMs, revoked) VALUES(?,?,?,?,0)",
            name.trim().ifBlank { "phone" }, hash(token), now, now
        )
        return (db.query("SELECT last_insert_rowid() AS id").firstOrNull()?.get("id") as? Number)?.toLong() ?: 0L
    }

    /** The device this token belongs to, or null when it is unknown or revoked. */
    fun find(db: Db, token: String, now: Long = System.currentTimeMillis()): DeviceRow? {
        if (token.isBlank()) return null
        val r = db.query(
            "SELECT id, name, pairedMs, lastSeenMs, revoked, IFNULL(role,'CASHIER') AS r FROM devices WHERE tokenHash = ?",
            hash(token)
        ).firstOrNull() ?: return null
        val revoked = ((r["revoked"] as? Number)?.toInt() ?: 0) != 0
        if (revoked) return null
        // a phone silent for months is a phone that was lost, sold, or left in a drawer
        val lastSeen = (r["lastSeenMs"] as? Number)?.toLong() ?: 0L
        if (DeviceTrust.isStale(lastSeen, now)) return null
        return DeviceRow(
            (r["id"] as? Number)?.toLong() ?: 0L,
            r["name"] as? String ?: "",
            (r["pairedMs"] as? Number)?.toLong() ?: 0L,
            (r["lastSeenMs"] as? Number)?.toLong() ?: 0L,
            false,
            HubAccess.roleOf(r["r"] as? String)
        )
    }

    fun touch(db: Db, id: Long, now: Long = System.currentTimeMillis()) {
        db.update("UPDATE devices SET lastSeenMs = ? WHERE id = ?", now, id)
    }

    fun revoke(db: Db, id: Long) {
        db.update("UPDATE devices SET revoked = 1 WHERE id = ?", id)
    }

    fun list(db: Db): List<DeviceRow> =
        db.query("SELECT id, name, pairedMs, lastSeenMs, revoked, IFNULL(role,'CASHIER') AS r FROM devices ORDER BY pairedMs DESC")
            .map {
                DeviceRow(
                    (it["id"] as? Number)?.toLong() ?: 0L,
                    it["name"] as? String ?: "",
                    (it["pairedMs"] as? Number)?.toLong() ?: 0L,
                    (it["lastSeenMs"] as? Number)?.toLong() ?: 0L,
                    ((it["revoked"] as? Number)?.toInt() ?: 0) != 0,
                    HubAccess.roleOf(it["r"] as? String)
                )
            }

    fun active(db: Db): Int = list(db).count { !it.revoked }
}
