package com.swamendu.cckhata.data

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class RateBucket(val rate: Double, val taxablePaise: Long, val taxPaise: Long)

data class MonthReport(
    val bills: Int,
    val salesPaise: Long,
    val taxablePaise: Long,
    val cgstPaise: Long,
    val sgstPaise: Long,
    val igstPaise: Long,
    val taxPaise: Long,
    val profitPaise: Long,
    val expensePaise: Long,
    val b2bCount: Int,
    val b2bPaise: Long,
    val b2cCount: Int,
    val b2cPaise: Long,
    val rates: List<RateBucket>,
    /** Credit notes issued in this month, whatever month their bills were in. */
    val creditNoteCount: Int = 0,
    val creditNoteTaxablePaise: Long = 0L,
    val creditNoteTaxPaise: Long = 0L
) {
    val netPaise: Long get() = profitPaise - expensePaise
    /** What the return actually says: the month's taxable value less the notes that reverse it. */
    val netTaxablePaise: Long get() = taxablePaise - creditNoteTaxablePaise
    /** And the tax payable after the notes. */
    val netTaxPaise: Long get() = taxPaise - creditNoteTaxPaise
    val interState: Boolean get() = igstPaise > 0
}

/**
 * The month at a glance.
 *
 * Ported from the Android Reports screen: month summary, B2B against B2C, a rate-wise split, and
 * profit less expenses. Quotes and cancelled bills are excluded, exactly as they are there.
 */
object Reports {

    private val OBJECT = Regex("\\{[^{}]*\\}")
    private fun num(json: String, key: String): Double =
        Regex("\"" + key + "\":(-?[0-9.]+)").find(json)?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0

    fun monthStart(now: Long, offset: Int = 0): Long {
        val c = Calendar.getInstance()
        c.timeInMillis = now
        c.set(Calendar.DAY_OF_MONTH, 1)
        c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0)
        c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
        c.add(Calendar.MONTH, offset)
        return c.timeInMillis
    }

    fun monthEnd(now: Long, offset: Int = 0): Long {
        val c = Calendar.getInstance()
        c.timeInMillis = monthStart(now, offset)
        c.add(Calendar.MONTH, 1)
        return c.timeInMillis
    }

    fun monthLabel(ms: Long): String =
        SimpleDateFormat("MMM yyyy", Locale.ENGLISH).format(Date(ms))

    fun month(db: Db, startMs: Long, endMs: Long): MonthReport {
        val rows = db.query(
            """SELECT total, taxable, cgst, sgst, igst, tax, profit, bgst, lines FROM bills
               WHERE ms >= ? AND ms < ? AND IFNULL(quote,0)=0 AND IFNULL(cancelled,0)=0""",
            startMs, endMs
        )
        var sales = 0L; var taxable = 0L; var cgst = 0L; var sgst = 0L; var igst = 0L
        var tax = 0L; var profit = 0L
        var b2bN = 0; var b2bAmt = 0L; var b2cN = 0; var b2cAmt = 0L
        val buckets = HashMap<Double, Pair<Long, Long>>()

        rows.forEach { r ->
            fun l(k: String) = (r[k] as? Number)?.toLong() ?: 0L
            sales += l("total"); taxable += l("taxable"); cgst += l("cgst"); sgst += l("sgst")
            igst += l("igst"); tax += l("tax"); profit += l("profit")
            val gstin = (r["bgst"] as? String ?: "").trim()
            if (gstin.isNotBlank()) { b2bN++; b2bAmt += l("total") } else { b2cN++; b2cAmt += l("total") }

            // each line falls into the bucket of its own rate, so a mixed bill splits honestly
            val json = r["lines"] as? String ?: ""
            OBJECT.findAll(json).forEach { m ->
                val o = m.value
                val qty = num(o, "qty"); val rate = num(o, "rate")
                val disc = num(o, "discount"); val gst = num(o, "gstRate").takeIf { it > 0 } ?: 18.0
                val gross = qty * rate * (1.0 - disc / 100.0)
                if (gross <= 0.0) return@forEach
                val lineTaxable = gross / (1.0 + gst / 100.0)
                val lineTax = gross - lineTaxable
                val prev = buckets[gst] ?: (0L to 0L)
                buckets[gst] = (prev.first + Math.round(lineTaxable * 100)) to
                    (prev.second + Math.round(lineTax * 100))
            }
        }

        // notes issued in this month, whatever month their bills were in - a credit note is
        // reported where it is issued, so a December note reverses a November bill in December
        val notes = CreditNotes.list(db, startMs, endMs)
        val expense = expensesTotal(db, startMs, endMs)
        return MonthReport(
            bills = rows.size,
            salesPaise = sales, taxablePaise = taxable,
            cgstPaise = cgst, sgstPaise = sgst, igstPaise = igst, taxPaise = tax,
            profitPaise = profit, expensePaise = expense,
            b2bCount = b2bN, b2bPaise = b2bAmt, b2cCount = b2cN, b2cPaise = b2cAmt,
            rates = buckets.entries.sortedBy { it.key }
                .map { RateBucket(it.key, it.value.first, it.value.second) },
            creditNoteCount = notes.size,
            creditNoteTaxablePaise = notes.sumOf { it.taxablePaise },
            creditNoteTaxPaise = notes.sumOf { it.taxPaise }
        )
    }

    fun addExpense(db: Db, note: String, rupees: Double, now: Long = System.currentTimeMillis()): Long {
        require(note.isNotBlank()) { "an expense needs a note" }
        require(rupees > 0) { "an expense must be more than zero" }
        db.update("INSERT INTO expenses(ms, note, amount) VALUES(?,?,?)", now, note.trim(), Math.round(rupees * 100))
        return (db.query("SELECT last_insert_rowid() AS id").firstOrNull()?.get("id") as? Number)?.toLong() ?: 0L
    }

    fun expensesTotal(db: Db, fromMs: Long, toMs: Long): Long =
        (db.query("SELECT IFNULL(SUM(amount),0) AS s FROM expenses WHERE ms >= ? AND ms < ?", fromMs, toMs)
            .firstOrNull()?.get("s") as? Number)?.toLong() ?: 0L

    fun expenses(db: Db, limit: Int = 100): List<Pair<String, Long>> =
        db.query("SELECT note, amount FROM expenses ORDER BY ms DESC LIMIT ?", limit)
            .map { (it["note"] as? String ?: "") to ((it["amount"] as? Number)?.toLong() ?: 0L) }

    /** The last N months of sales, oldest first, for the trend strip. */
    fun trend(db: Db, months: Int = 6, now: Long = System.currentTimeMillis()): List<Pair<String, Long>> =
        (months - 1 downTo 0).map { back ->
            val start = monthStart(now, -back)
            val end = monthEnd(now, -back)
            val sum = (db.query(
                "SELECT IFNULL(SUM(total),0) AS s FROM bills WHERE ms >= ? AND ms < ? AND IFNULL(quote,0)=0 AND IFNULL(cancelled,0)=0",
                start, end
            ).firstOrNull()?.get("s") as? Number)?.toLong() ?: 0L
            monthLabel(start) to sum
        }

    /** This month's bills as CSV - what the Android app's "EXPORT CSV" button writes. */
    fun csv(db: Db, startMs: Long, endMs: Long): String {
        val sb = StringBuilder("Invoice,Date,Buyer,Phone,GSTIN,Taxable,CGST,SGST,IGST,Total,Profit,Cancelled\n")
        db.query(
            """SELECT inv, date, buyer, bphone, bgst, taxable, cgst, sgst, igst, total, profit,
                      IFNULL(cancelled,0) AS c FROM bills
               WHERE ms >= ? AND ms < ? AND IFNULL(quote,0)=0 ORDER BY ms""", startMs, endMs
        ).forEach { r ->
            fun p(k: String) = String.format(Locale.ENGLISH, "%.2f", ((r[k] as? Number)?.toLong() ?: 0L) / 100.0)
            fun t(k: String) = (r[k] as? String ?: "").replace(",", " ")
            sb.append(listOf(
                t("inv"), t("date"), t("buyer"), t("bphone"), t("bgst"),
                p("taxable"), p("cgst"), p("sgst"), p("igst"), p("total"), p("profit"),
                if (((r["c"] as? Number)?.toInt() ?: 0) != 0) "yes" else "no"
            ).joinToString(",")).append("\n")
        }
        return sb.toString()
    }
}
