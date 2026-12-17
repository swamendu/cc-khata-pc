package com.swamendu.cckhata.data

import com.swamendu.cckhata.domain.Discount
import com.swamendu.cckhata.domain.Role

/**
 * A discount big enough to need someone else's agreement.
 *
 * The outlet manager asks; the owner or a cluster manager decides. The approval is a **ceiling**,
 * not a target: once ₹17,310 is agreed, the manager may bill ₹17,310 or more, never less. Without
 * that rule one approval becomes a licence to keep going down.
 */
object Discounts {

    enum class State { PENDING, APPROVED, DECLINED, EXPIRED, WITHDRAWN }

    /** How long an approval may be used for. A price agreed at 11 is not good at 6. */
    const val VALID_MINUTES = 30

    data class Request(
        val id: Long,
        val quoteId: Long,
        val outlet: String,
        val model: String,
        val serial: String,
        val listPaise: Long,
        val askedPaise: Long,
        val state: State,
        val requestedBy: String,
        val requestedMs: Long,
        val decidedBy: String,
        val decidedMs: Long,
        val approvedPaise: Long,
        val note: String
    ) {
        /** What the customer actually saves, as a share of what he pays. */
        val effectivePercent: Double get() = Discount.effectivePercent(listPaise, askedPaise)
        val live: Boolean get() = state == State.APPROVED
    }

    private fun stateOf(s: String?): State = State.entries.firstOrNull { it.name == (s ?: "") } ?: State.PENDING

    private fun row(m: Map<String, Any?>) = Request(
        id = (m["id"] as? Number)?.toLong() ?: 0L,
        quoteId = (m["quoteId"] as? Number)?.toLong() ?: 0L,
        outlet = m["outlet"] as? String ?: "",
        model = m["model"] as? String ?: "",
        serial = m["serial"] as? String ?: "",
        listPaise = (m["listPaise"] as? Number)?.toLong() ?: 0L,
        askedPaise = (m["askedPaise"] as? Number)?.toLong() ?: 0L,
        state = stateOf(m["state"] as? String),
        requestedBy = m["requestedBy"] as? String ?: "",
        requestedMs = (m["requestedMs"] as? Number)?.toLong() ?: 0L,
        decidedBy = m["decidedBy"] as? String ?: "",
        decidedMs = (m["decidedMs"] as? Number)?.toLong() ?: 0L,
        approvedPaise = (m["approvedPaise"] as? Number)?.toLong() ?: 0L,
        note = m["note"] as? String ?: ""
    )

    private const val COLS = "id, quoteId, outlet, model, serial, listPaise, askedPaise, state, " +
        "requestedBy, requestedMs, decidedBy, decidedMs, approvedPaise, note"

    fun byQuote(db: Db, quoteId: Long): Request? =
        db.query("SELECT $COLS FROM discounts WHERE quoteId = ? ORDER BY id DESC", quoteId)
            .firstOrNull()?.let { row(it) }

    /** Everything waiting on a decision, oldest first - what the owner's phone shows. */
    fun pending(db: Db): List<Request> =
        db.query("SELECT $COLS FROM discounts WHERE state = 'PENDING' ORDER BY requestedMs").map { row(it) }

    /**
     * The manager asks for a price. The list price comes from the shelf, not from him, so the
     * owner can compare two figures he did not both receive from the same person.
     */
    fun request(db: Db, quoteId: Long, outlet: String, model: String, serial: String,
                listPaise: Long, askedPaise: Long, by: String,
                now: Long = System.currentTimeMillis()): Long {
        require(listPaise > 0L) { "the list price is not known" }
        require(askedPaise > 0L) { "the asked price must be more than nothing" }
        require(askedPaise < listPaise) { "a discount must be below the list price" }
        require(askedPaise >= listPaise / 2) { "half the list price is not a discount, it is a mistake" }
        val id = db.tx {
            db.update(
                """INSERT INTO discounts(quoteId, outlet, model, serial, listPaise, askedPaise, state,
                   requestedBy, requestedMs, decidedBy, decidedMs, approvedPaise, note)
                   VALUES(?,?,?,?,?,?,'PENDING',?,?,'',0,0,'')""",
                quoteId, outlet, model, serial, listPaise, askedPaise, by.trim(), now)
            (db.query("SELECT last_insert_rowid() AS id").firstOrNull()?.get("id") as? Number)?.toLong() ?: 0L
        }
        return id
    }

    /**
     * The owner or a cluster manager decides. An outlet manager may not approve his own discount -
     * that is the whole point of asking.
     */
    fun decide(db: Db, id: Long, approve: Boolean, by: String, role: Role, note: String = "",
               now: Long = System.currentTimeMillis()) {
        if (role != Role.OWNER && role != Role.CLUSTER_MANAGER) {
            throw IllegalStateException(role.label + " may not decide a discount - ask the owner or a cluster manager")
        }
        val r = db.query("SELECT $COLS FROM discounts WHERE id = ?", id).firstOrNull()?.let { row(it) }
            ?: throw IllegalArgumentException("no such discount request: " + id)
        if (r.state != State.PENDING) {
            throw IllegalStateException("this request was already " + r.state.name.lowercase())
        }
        db.update(
            "UPDATE discounts SET state=?, decidedBy=?, decidedMs=?, approvedPaise=?, note=? WHERE id=?",
            if (approve) State.APPROVED.name else State.DECLINED.name,
            by.trim(), now, if (approve) r.askedPaise else 0L, note.trim(), id)
    }

    /**
     * The lowest price this quote may be billed at, or null when no approval is in force.
     * An expired approval is treated as no approval.
     */
    fun ceilingPaise(db: Db, quoteId: Long, now: Long = System.currentTimeMillis()): Long? {
        val r = byQuote(db, quoteId) ?: return null
        if (r.state != State.APPROVED) return null
        if (now - r.decidedMs > VALID_MINUTES * 60_000L) return null
        return r.approvedPaise
    }

    /** Called when the counter opens, so a stale approval is shown as expired rather than used. */
    fun expireStale(db: Db, now: Long = System.currentTimeMillis()): Int {
        val stale = db.query("SELECT id, decidedMs FROM discounts WHERE state = 'APPROVED'").count {
            val d = (it["decidedMs"] as? Number)?.toLong() ?: 0L
            now - d > VALID_MINUTES * 60_000L
        }
        if (stale > 0) {
            db.update("UPDATE discounts SET state='EXPIRED' WHERE state='APPROVED' AND decidedMs < ?",
                now - VALID_MINUTES * 60_000L)
        }
        return stale
    }
}
