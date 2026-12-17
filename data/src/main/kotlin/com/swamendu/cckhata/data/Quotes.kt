package com.swamendu.cckhata.data

import com.swamendu.cckhata.domain.Action
import com.swamendu.cckhata.domain.Role
import com.swamendu.cckhata.domain.can

/**
 * A quote is not an invoice.
 *
 * The floor staff and the brand's sales rep build a quote on a phone; the manager at the counter
 * opens it, may change the price, and only then does it become an invoice. Because a quote never
 * takes an invoice number, none of this touches the GST series - which is why a phone can prepare a
 * sale without the shop's numbering ever being at risk.
 */
object Quotes {

    /** Where a quote is, and what may happen to it next. */
    enum class State { DRAFT, AT_COUNTER, PARKED, INVOICED, EXPIRED, CANCELLED }

    data class Quote(
        val id: Long,
        val ref: String,
        val state: State,
        val outlet: String,
        val gstin: String,
        val createdBy: String,
        val createdMs: Long,
        val buyerName: String,
        val buyerPhone: String,
        val quotedRupees: Double,
        val finalRupees: Double,
        val inv: String
    ) {
        /** The manager changed the price the rep quoted. */
        val priceChanged: Boolean get() = finalRupees > 0.0 && finalRupees != quotedRupees
        val live: Boolean get() = state == State.DRAFT || state == State.AT_COUNTER || state == State.PARKED
    }

    private fun stateOf(s: String?): State =
        State.entries.firstOrNull { it.name == (s ?: "") } ?: State.DRAFT

    private fun row(m: Map<String, Any?>): Quote = Quote(
        id = (m["id"] as? Number)?.toLong() ?: 0L,
        ref = m["ref"] as? String ?: "",
        state = stateOf(m["state"] as? String),
        outlet = m["outlet"] as? String ?: "",
        gstin = m["gstin"] as? String ?: "",
        createdBy = m["createdBy"] as? String ?: "",
        createdMs = (m["createdMs"] as? Number)?.toLong() ?: 0L,
        buyerName = m["buyerName"] as? String ?: "",
        buyerPhone = m["buyerPhone"] as? String ?: "",
        quotedRupees = (m["quotedRupees"] as? Number)?.toDouble() ?: 0.0,
        finalRupees = (m["finalRupees"] as? Number)?.toDouble() ?: 0.0,
        inv = m["inv"] as? String ?: ""
    )

    private const val COLS =
        "id, ref, state, outlet, gstin, createdBy, createdMs, buyerName, buyerPhone, quotedRupees, finalRupees, inv"

    private fun get(db: Db, id: Long): Quote =
        db.query("SELECT $COLS FROM quotes WHERE id = ?", id).firstOrNull()?.let { row(it) }
            ?: throw IllegalArgumentException("no such quote: " + id)

    private fun event(db: Db, id: Long, kind: String, who: String, detail: String) {
        db.update("INSERT INTO quote_events(quoteId, ms, kind, who, detail) VALUES(?,?,?,?,?)",
            id, System.currentTimeMillis(), kind, who.trim(), detail.trim())
    }

    /** The outlet rule, in one place: a person works at one outlet and cannot reach another. */
    private fun requireSameOutlet(q: Quote, atOutlet: String) {
        if (q.outlet != atOutlet) {
            throw IllegalStateException("this quote belongs to outlet " + q.outlet + ", not " + atOutlet)
        }
    }

    /** A rep builds a quote. Nothing is numbered, nothing is owed, nothing is filed. */
    fun create(db: Db, outlet: String, gstin: String, by: String, buyerName: String,
               buyerPhone: String, quotedRupees: Double, now: Long = System.currentTimeMillis(),
               lines: List<NewBillLine> = emptyList(), buyerAddr: String = ""): Long {
        require(buyerName.isNotBlank()) { "a quote needs a customer name" }
        require(quotedRupees > 0.0) { "a quote needs a price" }
        val id = db.tx {
            db.update(
                """INSERT INTO quotes(ref, state, outlet, gstin, createdBy, createdMs, buyerName,
                   buyerPhone, quotedRupees, finalRupees, inv, lines, buyerAddr)
                   VALUES('','DRAFT',?,?,?,?,?,?,?,0,'',?,?)""",
                outlet, gstin, by.trim(), now, buyerName.trim(), buyerPhone.trim(), quotedRupees,
                Billing.linesJson(lines), buyerAddr.trim()
            )
            (db.query("SELECT last_insert_rowid() AS id").firstOrNull()?.get("id") as? Number)?.toLong() ?: 0L
        }
        val ref = "Q" + outlet + "-" + id.toString().padStart(4, '0')
        db.update("UPDATE quotes SET ref = ? WHERE id = ?", ref, id)
        event(db, id, "CREATED", by, "quoted " + quotedRupees)
        return id
    }

    /** The rep sends it to the counter. */
    fun push(db: Db, id: Long, by: String, atOutlet: String, now: Long = System.currentTimeMillis()) {
        val q = get(db, id); requireSameOutlet(q, atOutlet)
        if (q.state != State.DRAFT) throw IllegalStateException("only a draft can be sent to the counter")
        db.update("UPDATE quotes SET state='AT_COUNTER', pushedMs=? WHERE id=?", now, id)
        event(db, id, "PUSHED", by, "")
    }

    /**
     * The manager sets the price. This is his call even over a discount a brand rep already gave,
     * and the old figure is kept so the question "why is this 19,500 and not 18,000?" has an answer.
     */
    fun setPrice(db: Db, id: Long, rupees: Double, by: String, role: Role, atOutlet: String) {
        if (!role.can(Action.EDIT_PRICE)) throw IllegalStateException(role.label + " may not change a price")
        require(rupees > 0.0) { "a price must be more than nothing" }
        val q = get(db, id); requireSameOutlet(q, atOutlet)
        if (!q.live) throw IllegalStateException("a " + q.state.name.lowercase() + " quote cannot be repriced")
        db.update("UPDATE quotes SET finalRupees=?, editedBy=?, editedMs=? WHERE id=?",
            rupees, by.trim(), System.currentTimeMillis(), id)
        event(db, id, "REPRICED", by, q.quotedRupees.toString() + " -> " + rupees)
    }

    /** The customer walked out. The quote is parked, never deleted - he may come back. */
    fun park(db: Db, id: Long, by: String, note: String, atOutlet: String,
             now: Long = System.currentTimeMillis()) {
        val q = get(db, id); requireSameOutlet(q, atOutlet)
        if (!q.live) throw IllegalStateException("a " + q.state.name.lowercase() + " quote cannot be parked")
        db.update("UPDATE quotes SET state='PARKED', parkedMs=? WHERE id=?", now, id)
        event(db, id, "PARKED", by, note)
    }

    /**
     * Somebody decided this quote is dead.
     *
     * A manager may cancel any quote at his outlet; a person on the floor may cancel only the one
     * he wrote himself. A reason is required, because "why was this cancelled?" is the question
     * asked when a customer says he was promised a price. The row is never deleted - the shop keeps
     * what it offered.
     */
    fun cancel(db: Db, id: Long, by: String, role: Role, reason: String, atOutlet: String) {
        require(reason.isNotBlank()) { "a cancellation needs a reason" }
        val q = get(db, id); requireSameOutlet(q, atOutlet)
        if (q.state == State.INVOICED) throw IllegalStateException("an invoiced quote cannot be cancelled - credit the bill instead")
        if (q.state == State.CANCELLED) return
        val manager = role.can(Action.CANCEL_BILL)
        if (!manager && !q.createdBy.equals(by.trim(), ignoreCase = true)) {
            throw IllegalStateException(role.label + " may only cancel his own quote, this one is " +
                q.createdBy + "'s")
        }
        db.update("UPDATE quotes SET state='CANCELLED', note=? WHERE id=?", reason.trim(), id)
        event(db, id, "CANCELLED", by, reason)
    }

    /** Too old to hold a handset any longer: it expires and the IMEI is free again. */
    fun expire(db: Db, id: Long, by: String, atOutlet: String) {
        val q = get(db, id); requireSameOutlet(q, atOutlet)
        if (q.state == State.INVOICED) throw IllegalStateException("an invoiced quote cannot expire")
        if (q.state == State.EXPIRED) return
        db.update("UPDATE quotes SET state='EXPIRED', expiredMs=? WHERE id=?", System.currentTimeMillis(), id)
        event(db, id, "EXPIRED", by, "")
    }

    /** The manager turns it into a bill. The invoice number is allocated by the bill, not here. */
    fun invoice(db: Db, id: Long, inv: String, by: String, atOutlet: String) {
        val q = get(db, id); requireSameOutlet(q, atOutlet)
        // A parked quote is a customer who went away to think, not a customer who left for good.
        // He comes back, the handset is still there, and the manager invoices it - so PARKED is a
        // valid place to invoice from, and the history keeps the park and the return.
        if (q.state == State.CANCELLED) throw IllegalStateException("this quote was cancelled: " + q.ref)
        if (q.state != State.AT_COUNTER && q.state != State.PARKED) {
            throw IllegalStateException("only a quote at the counter or parked can be invoiced, this one is " +
                q.state.name.lowercase())
        }
        require(inv.isNotBlank()) { "an invoiced quote needs the bill it became" }
        db.update("UPDATE quotes SET state='INVOICED', inv=?, invoicedMs=? WHERE id=?",
            inv.trim(), System.currentTimeMillis(), id)
        event(db, id, "INVOICED", by, inv)
    }

    /**
     * The manager turns the quote into a real bill.
     *
     * This is the only moment a quotation becomes a sale: the invoice number is allocated here, the
     * goods leave the shelf here, and the manager's price - not the rep's - is what the customer is
     * charged. If he changed the price, every line is scaled to the new total so the bill's own
     * arithmetic still adds up.
     */
    fun toBill(db: Db, id: Long, by: String, atOutlet: String, now: Long = System.currentTimeMillis()): String {
        val q = get(db, id); requireSameOutlet(q, atOutlet)
        if (q.state == State.CANCELLED) throw IllegalStateException("this quote was cancelled: " + q.ref)
        if (q.state != State.AT_COUNTER && q.state != State.PARKED) {
            throw IllegalStateException("only a quote at the counter or parked can be billed, this one is " +
                q.state.name.lowercase())
        }
        val stored = db.query("SELECT lines, buyerAddr, note FROM quotes WHERE id = ?", id).firstOrNull()
        val raw = stored?.get("lines") as? String ?: ""
        val lines = BillView.parseLines(raw).map {
            NewBillLine(model = it.model, brand = it.brand, serial = it.serial, hsn = it.hsn,
                qty = it.qty, rate = it.ratePaise / 100.0, discount = it.discount,
                gstRate = it.gstRate, marginCost = it.marginCost)
        }
        if (lines.isEmpty()) throw IllegalStateException("this quote has no items to bill")

        // the price the customer is charged: the manager's if he set one, otherwise the rep's
        val agreed = if (q.finalRupees > 0.0) q.finalRupees else q.quotedRupees

        // A discount below the list price needs an approval that is still live, and the manager may
        // never bill under the figure that was approved - otherwise one approval becomes a licence.
        val approval = Discounts.byQuote(db, id)
        val ceiling = Discounts.ceilingPaise(db, id, now)
        val askedPaise = (agreed * 100).toLong()
        if (approval != null) {
            if (approval.state == Discounts.State.DECLINED) {
                throw IllegalStateException("the owner declined this price - bill at the list price or ask again")
            }
            if (approval.state == Discounts.State.PENDING) {
                throw IllegalStateException("this price is still waiting for approval")
            }
            if (ceiling == null) {
                throw IllegalStateException("the approval for this price has expired - ask again")
            }
            if (askedPaise < ceiling) {
                throw IllegalStateException("this price is below the " +
                    com.swamendu.cckhata.domain.Paise(ceiling).format() + " that was approved")
            }
        }
        val wasTotal = lines.sumOf { it.rate * it.qty }
        val scaled = if (wasTotal > 0.0 && Math.abs(wasTotal - agreed) > 0.005) agreed / wasTotal else 1.0
        val billed = lines.map { it.copy(rate = if (scaled == 1.0) it.rate else it.rate * scaled) }

        val saved = Billing.saveBill(db, atOutlet, NewBill(
            buyerName = q.buyerName, buyerPhone = q.buyerPhone,
            buyerAddr1 = stored?.get("buyerAddr") as? String ?: "",
            buyerState = com.swamendu.cckhata.domain.stateFromGstin(q.gstin) ?: "",
            cash = agreed, lines = billed
        ), now)

        db.update("UPDATE quotes SET state='INVOICED', inv=?, invoicedMs=? WHERE id=?",
            saved.inv, now, id)
        event(db, id, "INVOICED", by, saved.inv + " at " + agreed)
        return saved.inv
    }

    /**
     * How long a parked quote may keep a handset out of reach.
     *
     * A parked quote holds the phone it quotes: while it lives, that IMEI cannot be sold to anyone
     * else. Left forever, one forgotten quote quietly takes a handset off the shelf. The shop sets
     * the number of hours; the default is 48 - long enough for a customer to think it over, short
     * enough that a phone is not dead for a week.
     */
    object Hold {
        const val DEFAULT_HOURS = 48
        private const val KEY = "quote.holdHours"

        fun hours(db: Db): Int =
            (db.query("SELECT v FROM meta WHERE k = ?", KEY).firstOrNull()?.get("v") as? String)
                ?.toIntOrNull()?.takeIf { it in 1..720 } ?: DEFAULT_HOURS

        fun setHours(db: Db, hours: Int) {
            require(hours in 1..720) { "a hold is between 1 hour and 30 days" }
            db.update("INSERT OR REPLACE INTO meta(k, v) VALUES(?, ?)", KEY, hours.toString())
        }
    }

    /**
     * Expires every parked quote that has held its handset past the shop's limit.
     *
     * Returns the references it closed, so the caller can say what happened rather than silently
     * changing a screen.
     */
    fun expireDue(db: Db, now: Long = System.currentTimeMillis(), hours: Int = -1): List<String> {
        val hold = if (hours > 0) hours else Hold.hours(db)
        val cutoff = now - hold * 3_600_000L
        val due = db.query(
            "SELECT id, ref, IFNULL(parkedMs,0) AS p, IFNULL(createdMs,0) AS c FROM quotes " +
            "WHERE state = 'PARKED'").mapNotNull { r ->
            val id = (r["id"] as? Number)?.toLong() ?: return@mapNotNull null
            // the query aliases these as p and c; reading them by their real names returned null
            // and every parked quote looked brand new, so nothing ever expired
            val parked = (r["p"] as? Number)?.toLong() ?: 0L
            val created = (r["c"] as? Number)?.toLong() ?: 0L
            val since = if (parked > 0L) parked else created
            if (since > 0L && since < cutoff) Triple(id, r["ref"] as? String ?: "", since) else null
        }
        val closed = mutableListOf<String>()
        for ((id, ref, since) in due) {
            db.update("UPDATE quotes SET state='EXPIRED', expiredMs=? WHERE id=?", now, id)
            val days = Math.max(1, ((now - since) / 86_400_000L).toInt())
            event(db, id, "EXPIRED", "system", "held " + days + " day(s), limit is " + hold + " hour(s)")
            closed.add(ref)
        }
        return closed
    }

    /** What is waiting at this counter, oldest first. */
    fun atCounter(db: Db, outlet: String): List<Quote> =
        db.query("SELECT $COLS FROM quotes WHERE outlet = ? AND state IN ('AT_COUNTER','PARKED') ORDER BY createdMs", outlet)
            .map { row(it) }

    fun list(db: Db, outlet: String, limit: Int = 100): List<Quote> =
        db.query("SELECT $COLS FROM quotes WHERE outlet = ? ORDER BY createdMs DESC LIMIT ?", outlet, limit)
            .map { row(it) }

    /** Everything that happened to a quote, in order - the proof of who changed what. */
    fun history(db: Db, id: Long): List<String> =
        db.query("SELECT ms, kind, who, detail FROM quote_events WHERE quoteId = ? ORDER BY id", id)
            .map {
                Period.iso((it["ms"] as? Number)?.toLong() ?: 0L) + "  " + (it["kind"] as? String ?: "") +
                    "  " + (it["who"] as? String ?: "") + "  " + (it["detail"] as? String ?: "")
            }
}
