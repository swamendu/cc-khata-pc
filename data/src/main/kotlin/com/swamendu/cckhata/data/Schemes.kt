package com.swamendu.cckhata.data

import com.swamendu.cckhata.domain.SchemeSlab
import com.swamendu.cckhata.domain.slabProgress

data class SchemeRow(
    val id: Long,
    val name: String,
    val brand: String,
    val kind: String,
    val perUnitPaise: Long,
    val dealerSharePaise: Long,
    val fromMs: Long,
    val toMs: Long,
    val status: String
)

data class ClaimRow(
    val id: Long,
    val schemeId: Long,
    val billMs: Long,
    val inv: String,
    val qty: Double,
    val amountPaise: Long,
    val status: String
)

/**
 * A scheme is money the brand owes the shop if the shop sells enough.
 *
 * The app keeps the rule, counts what qualifies and shows what is earned but not yet claimed.
 * A claim is recorded when the bill is saved, in the same transaction, so the margin screen is
 * reading a fact and not a guess.
 */
object Schemes {

    fun createPerUnit(
        db: Db,
        name: String,
        brand: String,
        perUnitRupees: Double,
        dealerShareRupees: Double,
        fromMs: Long,
        toMs: Long
    ): Long {
        require(name.isNotBlank()) { "the scheme needs a name" }
        require(perUnitRupees >= 0) { "a negative scheme makes no sense" }
        db.update(
            """INSERT INTO schemes(name, brand, kind, fromMs, toMs, perUnit, dealerShare, status)
               VALUES(?,?, 'PERUNIT', ?,?,?,?, 'OPEN')""",
            name.trim(), brand.trim().uppercase(), fromMs, toMs,
            Math.round(perUnitRupees * 100), Math.round(dealerShareRupees * 100)
        )
        return (db.query("SELECT last_insert_rowid() AS id").firstOrNull()?.get("id") as? Number)?.toLong() ?: 0L
    }

    fun list(db: Db): List<SchemeRow> =
        db.query("SELECT id, name, brand, kind, perUnit, dealerShare, fromMs, toMs, status FROM schemes ORDER BY id DESC")
            .map {
                SchemeRow(
                    id = (it["id"] as? Number)?.toLong() ?: 0L,
                    name = it["name"] as? String ?: "",
                    brand = it["brand"] as? String ?: "",
                    kind = it["kind"] as? String ?: "PERUNIT",
                    perUnitPaise = (it["perUnit"] as? Number)?.toLong() ?: 0L,
                    dealerSharePaise = (it["dealerShare"] as? Number)?.toLong() ?: 0L,
                    fromMs = (it["fromMs"] as? Number)?.toLong() ?: 0L,
                    toMs = (it["toMs"] as? Number)?.toLong() ?: 0L,
                    status = it["status"] as? String ?: "OPEN"
                )
            }

    /**
     * The four states a claim moves through, in order. Ported from the Android app, which cycles
     * them on tap: ELIGIBLE, then the letter goes to the brand, then the brand accepts it, then
     * the money arrives.
     */
    val CLAIM_STATES = listOf("ELIGIBLE", "UPLOADED", "CLAIMED", "SETTLED")

    /** The next state, or null when the claim has nowhere left to go. */
    fun nextClaimStatus(current: String): String? {
        val i = CLAIM_STATES.indexOf(current.uppercase())
        if (i < 0) return CLAIM_STATES.first()
        return CLAIM_STATES.getOrNull(i + 1)
    }

    /**
     * Moves a claim to a named state.
     *
     * The Android app cycles SETTLED back round to ELIGIBLE, which would quietly un-settle money
     * the shop has already received. Here SETTLED is final: a claim that was paid stays paid, and
     * a correction is a fresh note, not a step backwards.
     */
    fun setClaimStatus(db: Db, claimId: Long, status: String): Boolean {
        val wanted = status.trim().uppercase()
        require(wanted in CLAIM_STATES) { "a claim is one of " + CLAIM_STATES.joinToString(", ") + " - not " + status }
        val row = db.query("SELECT status FROM scheme_claims WHERE id = ?", claimId).firstOrNull()
            ?: throw IllegalArgumentException("there is no claim " + claimId)
        val now = (row["status"] as? String ?: "").uppercase()
        require(now != "SETTLED") { "this claim is already settled - money received is not un-received" }
        require(wanted != now) { "the claim is already " + now }
        db.update("UPDATE scheme_claims SET status = ? WHERE id = ?", wanted, claimId)
        return true
    }

    /** Advance one step. Returns the new state, or null when it cannot move. */
    fun advanceClaim(db: Db, claimId: Long): String? {
        val row = db.query("SELECT status FROM scheme_claims WHERE id = ?", claimId).firstOrNull()
            ?: return null
        val next = nextClaimStatus(row["status"] as? String ?: "") ?: return null
        return if (setClaimStatus(db, claimId, next)) next else null
    }

    /** What is owed by the brands, split by how far each claim has got. */
    fun claimTotals(db: Db): Map<String, Long> =
        db.query("SELECT IFNULL(status,'ELIGIBLE') AS s, IFNULL(SUM(amount),0) AS v FROM scheme_claims GROUP BY s")
            .associate { (it["s"] as? String ?: "ELIGIBLE") to ((it["v"] as? Number)?.toLong() ?: 0L) }

    fun claims(db: Db, limit: Int = 100): List<ClaimRow> =
        db.query("SELECT id, schemeId, billMs, inv, qty, amount, status FROM scheme_claims ORDER BY billMs DESC LIMIT ?", limit)
            .map {
                ClaimRow(
                    id = (it["id"] as? Number)?.toLong() ?: 0L,
                    schemeId = (it["schemeId"] as? Number)?.toLong() ?: 0L,
                    billMs = (it["billMs"] as? Number)?.toLong() ?: 0L,
                    inv = it["inv"] as? String ?: "",
                    qty = (it["qty"] as? Number)?.toDouble() ?: 0.0,
                    amountPaise = (it["amount"] as? Number)?.toLong() ?: 0L,
                    status = it["status"] as? String ?: ""
                )
            }

    /** The slabs of a scheme, for the SLAB kind. */
    fun slabs(db: Db, schemeId: Long): List<SchemeSlab> =
        db.query("SELECT fromQty, toQty, perUnit FROM scheme_slabs WHERE schemeId = ? ORDER BY fromQty", schemeId)
            .map {
                SchemeSlab(
                    (it["fromQty"] as? Number)?.toDouble() ?: 0.0,
                    (it["toQty"] as? Number)?.toDouble() ?: 0.0,
                    ((it["perUnit"] as? Number)?.toLong() ?: 0L) / 100.0
                )
            }

    /**
     * Record what the bill earned. Called inside the bill's transaction.
     *
     * A per-unit scheme pays on every matching unit. A slab scheme pays the difference between
     * the progress before this bill and after it, so the achieved slab's rate applies to every
     * unit without paying twice for the units already claimed.
     */
    fun applyForBill(db: Db, billMs: Long, inv: String, lines: List<NewBillLine>): Int {
        val open = list(db).filter { it.status == "OPEN" && billMs >= it.fromMs && billMs <= it.toMs }
        if (open.isEmpty()) return 0
        var made = 0
        for (s in open) {
            val matching = lines.filter {
                s.brand.isBlank() || it.brand.trim().equals(s.brand, ignoreCase = true)
            }
            if (matching.isEmpty()) continue
            val qty = matching.sumOf { it.qty }

            val amountPaise: Long = when (s.kind) {
                "SLAB" -> {
                    val slabs = slabs(db, s.id)
                    if (slabs.isEmpty()) 0L else {
                        val already = (db.query(
                            "SELECT IFNULL(SUM(qty),0) AS q FROM scheme_claims WHERE schemeId = ?", s.id
                        ).firstOrNull()?.get("q") as? Number)?.toDouble() ?: 0.0
                        val before = slabProgress(already, slabs)
                        val after = slabProgress(already + qty, slabs)
                        Math.round((after - before) * 100)
                    }
                }
                else -> Math.round(s.perUnitPaise.toDouble() * qty)
            }
            if (amountPaise == 0L) continue

            db.update(
                """INSERT INTO scheme_claims(schemeId, billMs, inv, day, modelCode, imei, qty, amount,
                   status, note, createdMs) VALUES(?,?,?,?,?,?,?,?, 'ELIGIBLE', '', ?)""",
                s.id, billMs, inv, Billing.today(billMs),
                matching.first().model, matching.first().serial, qty, amountPaise, billMs
            )
            made++
        }
        return made
    }
}
