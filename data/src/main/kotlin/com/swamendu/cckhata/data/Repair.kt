package com.swamendu.cckhata.data

/**
 * Putting the books back in order when something has gone wrong.
 *
 * Ported from the Android app's repair tools: `rebuildCustomersFromBills`, `repairAggregates` and
 * `rebuildSalesDay`. These are not features a shop uses every day - they are what you run when a
 * restore, a merge or an old version has left a total that does not add up.
 *
 * Every tool says what it changed. A repair that reports nothing is a repair that found nothing
 * wrong, which is worth knowing too.
 */
object Repair {

    data class Done(val tool: String, val changed: Int, val note: String)

    /**
     * Rebuilds the customer list from the bills.
     *
     * One statement, not one per bill: on a five thousand bill restore the row-by-row version took
     * twenty seconds, and it was all in the loop. `ORDER BY ms` keeps the earliest bill first, so
     * the name that sticks is the first name the shop ever recorded for that number.
     */
    /**
     * Puts the GST back on challans recorded before it was ever stored.
     *
     * Until PP-16.3 every receipt was written with `gst = 0` and its whole cost in `taxable`, so
     * the book held no input credit for any purchase. This walks the old challans - the ones where
     * the tax is zero and the taxable equals the total - and splits them at their own line rates.
     *
     * It only touches a challan that is **still in the old shape**. A challan that already carries
     * tax is left alone, so running this twice changes nothing the second time.
     */
    fun challanGst(db: Db): Done {
        var changed = 0
        var taxPaise = 0L
        db.tx {
            val old = db.query(
                "SELECT id, IFNULL(total,0) AS t FROM grn " +
                    "WHERE IFNULL(gst,0) = 0 AND IFNULL(taxable,0) = IFNULL(total,0) AND IFNULL(total,0) > 0"
            )
            for (row in old) {
                val id = (row["id"] as Number).toLong()
                val total = (row["t"] as Number).toLong()

                // the line rates decide the split; a challan with no lines keeps what it has
                var taxable = 0L
                var any = false
                db.each(
                    "SELECT IFNULL(units,0) AS u, IFNULL(price,0) AS p, IFNULL(gstRate,18) AS r " +
                        "FROM grn_lines WHERE grnId = ?", id
                ) { l ->
                    val lineTotal = Math.round(l.double("p") * l.double("u"))
                    if (lineTotal > 0) {
                        val rate = l.double("r").coerceIn(0.0, 100.0)
                        taxable += if (rate <= 0.0) lineTotal
                        else Math.round(lineTotal * 100.0 / (100.0 + rate))
                        any = true
                    }
                }
                if (!any) continue

                // the two halves must add back to the challan total, whatever the lines say
                val gst = total - taxable
                if (gst < 0) continue
                db.update("UPDATE grn SET taxable = ?, gst = ? WHERE id = ?", taxable, gst, id)
                changed++
                taxPaise += gst
            }
        }
        return Done("Challan GST", changed,
            if (changed == 0) "every challan already carries its tax"
            else changed.toString() + " challans now carry " + String.format(java.util.Locale.ENGLISH, "%.2f", taxPaise / 100.0) + " of input credit")
    }

    fun customers(db: Db): Done {
        val before = count(db, "customers")
        db.tx {
            // One sequential scan of the bills, not three correlated sub-queries per customer.
            //
            // The old shape asked the database 4,000 times "what is this customer's first bill,
            // last bill, and count", and each question walked half a million rows: six and a half
            // minutes for 4,000 customers at five lakh bills.
            //
            // NOT INDEXED is deliberate. Reading the bills in phone order forces a random rowid
            // lookup into the table for every single bill to fetch ms and buyer; a straight
            // sequential scan with a temporary sort is measurably faster for a full rebuild.
            //
            // The name is the FIRST one the customer gave, which is what the shop has always
            // recorded - but chosen deterministically. SQLite binds a bare column arbitrarily when
            // a query carries more than one aggregate, so the name is packed behind a zero-padded
            // timestamp and the minimum of that string is the earliest.
            db.update(
                """INSERT INTO customers(phone, name, addr1, addr2, pin, gst, state,
                   firstMs, lastMs, bills)
                   SELECT TRIM(bphone) AS phone,
                          SUBSTR(MIN(CASE WHEN TRIM(IFNULL(buyer,'')) <> ''
                                     THEN printf('%016d|%s', ms, TRIM(buyer)) END), 18) AS name,
                          IFNULL(MAX(CASE WHEN IFNULL(baddr1,'') <> '' THEN baddr1 END), '') AS a1,
                          IFNULL(MAX(CASE WHEN IFNULL(baddr2,'') <> '' THEN baddr2 END), '') AS a2,
                          IFNULL(MAX(CASE WHEN IFNULL(bpin,'') <> '' THEN bpin END), '') AS pn,
                          SUBSTR(MIN(CASE WHEN TRIM(IFNULL(bgst,'')) <> ''
                                     THEN printf('%016d|%s', ms, TRIM(bgst)) END), 18) AS gst,
                          IFNULL(MAX(CASE WHEN IFNULL(bstate,'') <> '' THEN bstate END), '') AS st,
                          MIN(ms) AS firstMs,
                          MAX(ms) AS lastMs,
                          COUNT(*) AS bills
                   FROM bills NOT INDEXED
                   WHERE bphone IS NOT NULL AND LENGTH(TRIM(bphone)) >= 6
                   GROUP BY TRIM(bphone)
                   ON CONFLICT(phone) DO UPDATE SET
                       name    = CASE WHEN IFNULL(excluded.name,'') <> ''
                                      THEN excluded.name ELSE customers.name END,
                       gst     = CASE WHEN IFNULL(excluded.gst,'') <> ''
                                      THEN excluded.gst ELSE customers.gst END,
                       state   = CASE WHEN IFNULL(excluded.state,'') <> ''
                                      THEN excluded.state ELSE customers.state END,
                       firstMs = excluded.firstMs,
                       lastMs  = excluded.lastMs,
                       bills   = excluded.bills"""
            )
            // A customer whose bills were all deleted keeps their row - their address, their GSTIN
            // and their note are the shopkeeper's, not the bills'. Only the counters go to zero.
            db.update(
                """UPDATE customers SET firstMs = 0, lastMs = 0, bills = 0
                   WHERE IFNULL(bills,0) <> 0 AND phone NOT IN (
                       SELECT TRIM(bphone) FROM bills WHERE bphone IS NOT NULL)"""
            )
        }
        val after = count(db, "customers")
        return Done("Customers", after - before, after.toString() + " customers now")
    }

    /** Rebuilds the per-day, per-brand sales totals the reports read. */
    fun salesDay(db: Db): Done {
        val before = count(db, "sales_day")
        val n = SalesDay.rebuild(db)
        return Done("Sales per day", n, n.toString() + " day rows rebuilt, " + before + " before")
    }

    /**
     * Recomputes the tax on bills that carry none.
     *
     * A bill with a total but no tax is either a bill saved by a broken version or one whose lines
     * were lost. Where the lines are still there, the tax is recomputed from them; where they are
     * not, the bill is left alone and counted, because guessing would be worse.
     */
    fun taxFromLines(db: Db): Done {
        var fixed = 0
        var unrepairable = 0
        db.tx {
            val rows = db.query(
                "SELECT ms, IFNULL(lines,'') AS l, IFNULL(tax,0) AS t, IFNULL(total,0) AS tot FROM bills"
            )
            for (r in rows) {
                val tax = (r["t"] as? Number)?.toDouble() ?: 0.0
                val total = (r["tot"] as? Number)?.toDouble() ?: 0.0
                if (tax > 0.004 || total <= 0.004) continue
                val lines = r["l"] as? String ?: ""
                if (lines.isBlank() || lines == "[]") { unrepairable++; continue }
                val d = BillView.parseLines(lines)
                if (d.isEmpty()) { unrepairable++; continue }
                // the same engine that made the bill, so a repaired bill agrees with a new one
                val t = Billing.totalsFor(NewBill(lines = d.map {
                    NewBillLine(model = it.model, qty = it.qty, rate = it.ratePaise / 100.0,
                        discount = it.discount, gstRate = it.gstRate, marginCost = it.marginCost)
                }), sellerState = "21")
                val sum = t.tax.value
                if (sum <= 0L) { unrepairable++; continue }
                db.update("UPDATE bills SET tax = ? WHERE ms = ?", sum / 100.0, r["ms"])
                fixed++
            }
        }
        val note = if (unrepairable == 0) fixed.toString() + " bills had their tax recomputed"
        else fixed.toString() + " recomputed, " + unrepairable + " left alone - their lines are gone"
        return Done("Tax from lines", fixed, note)
    }

    /** Bills whose stored total does not equal what their own lines say. */
    fun disagreeingBills(db: Db): List<String> {
        val out = mutableListOf<String>()
        val rows = db.query("SELECT inv, IFNULL(lines,'') AS l, IFNULL(total,0) AS tot FROM bills")
        for (r in rows) {
            val lines = r["l"] as? String ?: ""
            if (lines.isBlank() || lines == "[]") continue
            val d = BillView.parseLines(lines)
            if (d.isEmpty()) continue
            val sum = d.sumOf { it.ratePaise * it.qty.toLong() }
            val total = (r["tot"] as? Number)?.toDouble() ?: 0.0
            if (total > 0.004 && sum > 0 && Math.abs(sum / 100.0 - total) > 1.0) {
                out.add(r["inv"] as? String ?: "")
            }
        }
        return out
    }

    /** Runs everything, in the order that makes sense: customers, then days, then tax. */
    fun all(db: Db): List<Done> = listOf(customers(db), salesDay(db), taxFromLines(db))

    private fun count(db: Db, table: String): Int =
        (db.query("SELECT COUNT(*) AS n FROM " + table).firstOrNull()?.get("n") as? Number)?.toInt() ?: 0
}
