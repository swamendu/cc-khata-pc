package com.swamendu.cckhata.data

/**
 * The bill register, a page at a time, the way a deep list has to be read.
 *
 * `LIMIT 50 OFFSET 450000` makes SQLite walk and throw away 450,000 rows on every click, so the
 * deeper the shop scrolls the slower it gets. Keyset pagination asks for "the next 50 older than
 * this one", which the primary key answers directly - page one and page ten thousand cost the same.
 */
object BillPage {

    data class Row(
        val ms: Long,
        val inv: String,
        val date: String,
        val buyer: String,
        val totalPaise: Long,
        val cancelled: Boolean,
        val quote: Boolean
    )

    const val PAGE = 50

    /**
     * One page of bills, newest first, older than [beforeMs].
     *
     * Pass [Long.MAX_VALUE] for the first page, then the last row's `ms` to continue. `ms` is the
     * primary key, so the `ms < ?` becomes an index seek rather than a scan.
     */
    fun page(db: Db, beforeMs: Long = Long.MAX_VALUE, limit: Int = PAGE): List<Row> =
        db.query(
            """SELECT ms, IFNULL(inv,'') AS i, IFNULL(date,'') AS d, IFNULL(buyer,'') AS b,
                      IFNULL(total,0) AS t, IFNULL(cancelled,0) AS x, IFNULL(quote,0) AS q
               FROM bills WHERE ms < ? ORDER BY ms DESC LIMIT ?""",
            beforeMs, limit
        ).map { r ->
            Row(
                ms = (r["ms"] as? Number)?.toLong() ?: 0L,
                inv = r["i"] as? String ?: "",
                date = r["d"] as? String ?: "",
                buyer = r["b"] as? String ?: "",
                totalPaise = (r["t"] as? Number)?.toLong() ?: 0L,
                cancelled = ((r["x"] as? Number)?.toInt() ?: 0) != 0,
                quote = ((r["q"] as? Number)?.toInt() ?: 0) != 0
            )
        }

    /** How many bills there are, so a screen can say "1 of 12,431". */
    fun total(db: Db): Int =
        (db.query("SELECT COUNT(*) AS n FROM bills").firstOrNull()?.get("n") as? Number)?.toInt() ?: 0
}
