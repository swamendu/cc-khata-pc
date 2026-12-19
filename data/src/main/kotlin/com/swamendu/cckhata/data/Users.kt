package com.swamendu.cckhata.data

import com.swamendu.cckhata.domain.Role
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

data class UserRow(val id: Long, val name: String, val role: Role, val active: Boolean,
                   /** The brand this person represents. Blank for anyone who is not a brand rep. */
                   val brand: String = "")

/**
 * People, not a device PIN.
 *
 * One PIN shared by everybody means the app cannot say who cancelled a bill or who changed a
 * price. Each person gets their own PIN, hashed with PBKDF2 and a per-person salt, and their name
 * is written onto every bill they make.
 */
object Users {

    private const val ROUNDS = 120_000

    private fun hex(bytes: ByteArray): String = bytes.joinToString("") { b ->
        val v = b.toInt() and 0xFF
        "" + "0123456789abcdef"[v ushr 4] + "0123456789abcdef"[v and 0x0F]
    }

    fun hash(pin: String, salt: String): String {
        val spec = PBEKeySpec(pin.toCharArray(), salt.toByteArray(), ROUNDS, 256)
        return hex(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded)
    }

    fun create(db: Db, name: String, pin: String, role: Role, now: Long = System.currentTimeMillis(),
               brand: String = "", who: String = ""): Long {
        require(name.isNotBlank()) { "a person needs a name" }
        require(pin.length >= 4) { "a PIN is at least four digits" }
        require(pin.all { it.isDigit() }) { "a PIN is digits only" }
        val saltBytes = ByteArray(16)
        SecureRandom().nextBytes(saltBytes)
        val salt = hex(saltBytes)
        db.update(
            "INSERT INTO users(name, role, salt, hash, active, createdMs, brand) VALUES(?,?,?,?,1,?,?)",
            name.trim(), role.name, salt, hash(pin, salt), now, brand.trim().uppercase()
        )
        // read the new person's id BEFORE writing anything else: last_insert_rowid() answers for the
        // most recent insert on this connection, and the log entry would have taken its place. That
        // returned the log's id instead of the person's, so a caller that then set a brand, a role or
        // deactivated "that person" was aiming at the wrong row - or at nothing at all.
        val id = (db.query("SELECT last_insert_rowid() AS id").firstOrNull()?.get("id") as? Number)?.toLong() ?: 0L
        // who took this person on, and for which brand - a shop asking later has an answer
        ShopSettings.log(db, who.ifBlank { "unknown" }, "person.add",
            name.trim() + " as " + role.label + (if (brand.isBlank()) "" else " for " + brand.trim().uppercase()), now)
        return id
    }

    /** The person behind this name and PIN, or null. A deactivated person is nobody. */
    fun verify(db: Db, name: String, pin: String, now: Long = System.currentTimeMillis()): UserRow? {
        val r = db.query("SELECT id, name, role, salt, hash, active FROM users WHERE name = ?", name.trim())
            .firstOrNull() ?: return null
        if (((r["active"] as? Number)?.toInt() ?: 0) == 0) return null
        val salt = r["salt"] as? String ?: return null
        val stored = r["hash"] as? String ?: return null
        if (!MessageDigest.isEqual(hash(pin, salt).toByteArray(), stored.toByteArray())) return null
        val id = (r["id"] as? Number)?.toLong() ?: 0L
        db.update("UPDATE users SET lastLoginMs = ? WHERE id = ?", now, id)
        return UserRow(id, r["name"] as? String ?: "", roleOf(r["role"] as? String), true)
    }

    /**
     * Sets the brand a person represents. Blank clears it.
     *
     * A brand decides which shelf a person may certify, so a change to it is a change to what he is
     * allowed to do. It is written to the shop's change log with the old value, because "who moved
     * this rep to that brand, and when" is exactly the question asked after a bad audit.
     */
    fun setBrand(db: Db, id: Long, brand: String, who: String = "") {
        val before = db.query("SELECT IFNULL(brand,'') AS b, IFNULL(name,'') AS n FROM users WHERE id = ?", id)
            .firstOrNull()
        val old = before?.get("b") as? String ?: ""
        val name = before?.get("n") as? String ?: ""
        val now = brand.trim().uppercase()
        db.update("UPDATE users SET brand = ? WHERE id = ?", now, id)
        if (!old.equals(now, true)) {
            ShopSettings.log(db, who.ifBlank { "unknown" }, "person.brand",
                name + ": " + old.ifBlank { "(none)" } + " -> " + now.ifBlank { "(none)" })
        }
    }

    /**
     * Changes what a person may do. A role is the whole of a person's authority - a cashier who
     * becomes a manager may verify audits and decide discounts - so a change to it is recorded with
     * the old value, like a brand change.
     */
    fun setRole(db: Db, id: Long, role: Role, who: String = "", now: Long = System.currentTimeMillis()): String? {
        val row = db.query("SELECT IFNULL(name,'') AS n, IFNULL(role,'') AS r FROM users WHERE id = ?", id)
            .firstOrNull() ?: return "That person does not exist."
        val name = row["n"] as? String ?: ""
        val old = roleOf(row["r"] as? String)
        if (old == role) return null
        db.update("UPDATE users SET role = ? WHERE id = ?", role.name, id)
        ShopSettings.log(db, who.ifBlank { "unknown" }, "person.role",
            name + ": " + old.label + " -> " + role.label, now)
        return null
    }

    fun brandOf(db: Db, name: String): String =
        db.query("SELECT IFNULL(brand,'') AS b FROM users WHERE name = ?", name.trim())
            .firstOrNull()?.get("b") as? String ?: ""

    fun list(db: Db): List<UserRow> =
        db.query("SELECT id, name, role, active, IFNULL(brand,'') AS brand FROM users ORDER BY active DESC, name")
            .map {
                UserRow(
                    (it["id"] as? Number)?.toLong() ?: 0L,
                    it["name"] as? String ?: "",
                    roleOf(it["role"] as? String),
                    ((it["active"] as? Number)?.toInt() ?: 0) != 0,
                    it["brand"] as? String ?: ""
                )
            }

    fun deactivate(db: Db, id: Long, who: String = "", now: Long = System.currentTimeMillis()) {
        val row = db.query("SELECT IFNULL(name,'') AS n FROM users WHERE id = ?", id).firstOrNull()
        val name = row?.get("n") as? String ?: ""
        db.update("UPDATE users SET active = 0 WHERE id = ?", id)
        ShopSettings.log(db, who.ifBlank { "unknown" }, "person.left", name, now)
    }

    fun count(db: Db): Int =
        (db.query("SELECT COUNT(*) AS n FROM users WHERE active = 1").firstOrNull()?.get("n") as? Number)?.toInt() ?: 0

    private fun roleOf(s: String?): Role = Role.entries.firstOrNull { it.name == s } ?: Role.CASHIER
}
