package com.swamendu.cckhata.data

/**
 * Turning a quotation into a sale.
 *
 * Ported from `convertQuoteToInvoice`: the quotation keeps its own number and stays in the books as
 * the record of what was offered, and a **new** bill is written with its own number, because a tax
 * invoice may not reuse a number that has already gone out.
 *
 * The goods leave the shelf at this moment, not when the quotation was written - a quotation
 * promises nothing.
 */
object Quotations {

    /**
     * Writes the bill for a quotation. Returns the new invoice number, or a sentence saying why not.
     */
    fun convert(db: Db, quoteInv: String, branch: String? = null, now: Long = System.currentTimeMillis()): String {
        val q = BillView.byInv(db, quoteInv)
            ?: return "There is no quotation " + quoteInv
        if (!q.quote) return quoteInv + " is already a bill, not a quotation"
        if (q.cancelled) return quoteInv + " was cancelled - write a fresh quotation"
        if (q.convertedTo.isNotBlank()) return quoteInv + " has already become bill " + q.convertedTo
        if (q.lines.isEmpty()) return quoteInv + " has no lines to bill"

        val lines = q.lines.map {
            NewBillLine(
                model = it.model, brand = it.brand, serial = it.serial, hsn = it.hsn,
                qty = it.qty, rate = it.ratePaise / 100.0, discount = it.discount,
                gstRate = it.gstRate, marginCost = it.marginCost
            )
        }

        val bill = NewBill(
            buyerName = q.buyer, buyerPhone = q.phone, buyerGst = q.gstin, buyerState = q.state,
            buyerAddr1 = q.addr1, buyerAddr2 = q.addr2, buyerLandmark = q.landmark, buyerPin = q.pin,
            cash = q.cashPaise / 100.0, upi = q.upiPaise / 100.0, card = q.cardPaise / 100.0,
            finance = q.finance,
            lines = lines
        )

        val outlet = branch ?: Branches.active(db)?.code ?: "S01"
        val saved = try {
            Billing.saveBill(db, outlet, bill, now)
        } catch (e: Exception) {
            return "Could not bill it: " + (e.message ?: e.toString())
        }

        db.update("UPDATE bills SET convertedTo = ? WHERE inv = ?", saved.inv, q.inv)
        return saved.inv
    }

    /** Quotations not yet turned into a sale, newest first. */
    fun open(db: Db, limit: Int = 100): List<BillDetail> =
        db.query(
            "SELECT inv FROM bills WHERE IFNULL(quote,0) <> 0 AND IFNULL(cancelled,0) = 0 " +
                "AND IFNULL(convertedTo,'') = '' ORDER BY ms DESC LIMIT ?", limit
        ).mapNotNull { BillView.byInv(db, it["inv"] as? String ?: "") }
}
