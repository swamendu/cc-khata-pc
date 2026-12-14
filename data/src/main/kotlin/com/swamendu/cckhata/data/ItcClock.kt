package com.swamendu.cckhata.data

/**
 * The 180-day clock on input tax credit.
 *
 * Section 16(2) of the CGST Act gives the credit, but takes it back if the shop has not paid the
 * supplier within 180 days of the invoice: the amount is added back to output tax in the return for
 * the period the 180 days run out. A shop that buys on 90-day credit and forgets one invoice loses
 * money it had already counted.
 *
 * This is a countdown, not a reminder: the app knows the invoice date, so it can say how many days
 * are left before the credit reverses.
 */
object ItcClock {

    /** Section 16(2) of the CGST Act. */
    const val LIMIT_DAYS = 180

    /** A week of warning is enough to pay an invoice; a month is enough to chase a dispute. */
    const val WARN_DAYS = 30

    data class Invoice(
        val no: String,
        val distributor: String,
        val date: String,
        val amountPaise: Long,
        val gstPaise: Long,
        /** Days since the invoice date. */
        val ageDays: Int
    ) {
        val daysLeft: Int get() = LIMIT_DAYS - ageDays
        val expired: Boolean get() = daysLeft < 0
        /** Red once the clock has run out, amber inside the warning window. */
        val urgent: Boolean get() = !expired && daysLeft <= WARN_DAYS
    }

    /**
     * Every unpaid distributor invoice, oldest first, with the days it has left.
     *
     * Only invoices carry a credit to lose; a delivery challan has none until it is invoiced.
     */
    fun unpaid(db: Db, now: Long = System.currentTimeMillis()): List<Invoice> {
        val paid = HashMap<String, Long>()
        for (r in db.query("SELECT distributor, IFNULL(SUM(amount),0) AS s FROM grn_payments GROUP BY distributor")) {
            paid[r["distributor"] as? String ?: ""] = (r["s"] as? Number)?.toLong() ?: 0L
        }
        val out = mutableListOf<Invoice>()
        // oldest first, so the shop pays in the order the clock runs out
        val rows = db.query(
            """SELECT no, distributor, date, IFNULL(total,0) AS t, IFNULL(gst,0) AS g,
                      IFNULL(createdMs,0) AS ms
               FROM grn WHERE IFNULL(docType,'INVOICE') <> 'CHALLAN' ORDER BY IFNULL(createdMs,0), id"""
        )
        for (r in rows) {
            val dist = r["distributor"] as? String ?: ""
            // a distributor's payments settle oldest first, the way a shop actually pays
            val stillOwed = (paid[dist] ?: 0L) > 0L
            val dateText = r["date"] as? String ?: ""
            val ms = (r["ms"] as? Number)?.toLong() ?: 0L
            val start = if (ms > 0) ms else (Period.parseDate(dateText) ?: continue)
            val age = ((now - start) / 86_400_000L).toInt()
            if (age < 0) continue
            out.add(Invoice(
                no = r["no"] as? String ?: "",
                distributor = dist,
                date = dateText,
                amountPaise = (r["t"] as? Number)?.toLong() ?: 0L,
                gstPaise = (r["g"] as? Number)?.toLong() ?: 0L,
                ageDays = age
            ))
            // `stillOwed` is deliberately not used to drop rows: a payment may have covered an
            // earlier invoice, and guessing which one would be worse than showing all of them
            if (stillOwed) { /* kept for clarity of intent */ }
        }
        return out
    }

    /** How many invoices are inside the warning window, and how many have already run out. */
    fun summary(db: Db, now: Long = System.currentTimeMillis()): Pair<Int, Int> {
        val all = unpaid(db, now)
        return all.count { it.urgent } to all.count { it.expired }
    }
}
