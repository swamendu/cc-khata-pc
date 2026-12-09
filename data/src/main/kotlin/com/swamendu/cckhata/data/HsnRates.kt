package com.swamendu.cckhata.data

data class HsnRate(val hsn: String, val rate: Double, val validFrom: Long, val note: String)

data class HsnPeriod(val rate: Double, val validFrom: Long, val validTo: Long, val note: String) {
    val open: Boolean get() = validTo == 0L
}

/**
 * The GST rate in force for an HSN on a given day, ported from `hsnRateOn` and `setHsnRate`.
 *
 * The lookup answers **null** when nothing is on record, and that is the point. A bill that says
 * 18% because the directory says 18% is a correct bill; a bill that says 18% because nothing was
 * found and 18 was the default is a guess. The screen can only warn about the second if the
 * lookup refuses to hide it.
 */
object HsnRates {

    /** The rate on record for an HSN at that moment, or null when there is none. */
    fun rateOn(db: Db, hsn: String, ms: Long = System.currentTimeMillis()): Double? {
        val h = hsn.trim()
        if (h.isBlank()) return null
        return db.query(
            """SELECT rate FROM hsn_tax_rates WHERE hsn = ? AND validFrom <= ? AND (validTo = 0 OR validTo >= ?)
               ORDER BY validFrom DESC LIMIT 1""",
            h, ms, ms
        ).firstOrNull()?.let { (it["rate"] as? Number)?.toDouble() }
    }

    /** The rate to use, with the caller's fallback when the directory has nothing to say. */
    fun rateOr(db: Db, hsn: String, ms: Long = System.currentTimeMillis(), fallback: Double = 18.0): Double =
        rateOn(db, hsn, ms) ?: fallback

    /**
     * Setting a rate closes the row in force the day before and opens a new one, exactly as a
     * price change does. Running it twice for the same date does not open a second row.
     */
    fun setRate(db: Db, hsn: String, rate: Double, effectiveMs: Long = System.currentTimeMillis(), note: String = "") {
        val h = hsn.trim()
        require(h.isNotBlank()) { "say which HSN the rate is for" }
        require(rate >= 0.0 && rate <= 100.0) { "a GST rate is between 0 and 100" }
        db.tx {
            db.update("UPDATE hsn_tax_rates SET validTo = ? WHERE hsn = ? AND validTo = 0", effectiveMs - 1, h)
            db.update(
                "INSERT INTO hsn_tax_rates(hsn, rate, validFrom, validTo, note) VALUES(?,?,?,0,?)",
                h, rate, effectiveMs, note.trim()
            )
        }
    }

    /** Every code with a rate in force right now, alphabetically. */
    fun current(db: Db): List<HsnRate> =
        db.query("SELECT hsn, rate, validFrom, note FROM hsn_tax_rates WHERE validTo = 0 ORDER BY hsn")
            .map {
                HsnRate(
                    hsn = it["hsn"] as? String ?: "",
                    rate = (it["rate"] as? Number)?.toDouble() ?: 18.0,
                    validFrom = (it["validFrom"] as? Number)?.toLong() ?: 0L,
                    note = it["note"] as? String ?: ""
                )
            }

    fun history(db: Db, hsn: String): List<HsnPeriod> =
        db.query(
            """SELECT rate, validFrom, validTo, note FROM hsn_tax_rates WHERE hsn = ?
               ORDER BY validFrom DESC""", hsn.trim()
        ).map {
            HsnPeriod(
                rate = (it["rate"] as? Number)?.toDouble() ?: 18.0,
                validFrom = (it["validFrom"] as? Number)?.toLong() ?: 0L,
                validTo = (it["validTo"] as? Number)?.toLong() ?: 0L,
                note = it["note"] as? String ?: ""
            )
        }

    /**
     * HSN codes that have been billed in the period but have no rate on record - the ones a
     * GST return would quietly take the default for.
     */
    fun unratedCodes(db: Db, fromMs: Long, toMs: Long): List<String> {
        val billed = db.query(
            """SELECT lines FROM bills WHERE ms >= ? AND ms < ? AND IFNULL(quote,0)=0 AND IFNULL(cancelled,0)=0""",
            fromMs, toMs
        ).flatMap { r ->
            val json = r["lines"] as? String ?: ""
            Regex("\"hsn\":\"((?:[^\"\\\\]|\\\\.)*)\"").findAll(json).map { it.groupValues[1] }.toList()
        }.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        return billed.filter { rateOn(db, it, toMs) == null }.sorted()
    }
}
