package com.swamendu.cckhata.data

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class CreditNote(
    val id: Long, val cnNo: String, val billInv: String, val billMs: Long,
    val date: String, val ms: Long, val taxablePaise: Long, val cgstPaise: Long,
    val sgstPaise: Long, val igstPaise: Long, val taxPaise: Long, val totalPaise: Long,
    val reason: String, val who: String
)

/**
 * A credit note, ported from `createCreditNote`.
 *
 * **It reverses the exact tax of the bill it corrects** - copied, never recomputed. A note that
 * rounds differently from its bill leaves a residue in the return that never clears.
 *
 * It is **reported in the month it is issued**, not the month of the bill it reverses, and it
 * carries its own number in the same sixteen characters: the hyphen before the serial marks a
 * credit note, so it can never collide with a bill number.
 */
object CreditNotes {

    /** The window to correct a bill: to 30 November following that financial year. */
    fun deadline(billMs: Long): Long {
        val c = Calendar.getInstance().apply { timeInMillis = billMs }
        val y = c.get(Calendar.YEAR)
        val m = c.get(Calendar.MONTH) + 1
        val fyStart = if (m >= 4) y else y - 1
        return Calendar.getInstance().apply {
            set(Calendar.YEAR, fyStart + 1); set(Calendar.MONTH, Calendar.NOVEMBER)
            set(Calendar.DAY_OF_MONTH, 30); set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59); set(Calendar.SECOND, 59); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    fun nextNumber(db: Db, series: String, now: Long = System.currentTimeMillis()): String {
        val c = Calendar.getInstance().apply { timeInMillis = now }
        val ddmm = String.format(Locale.ENGLISH, "%02d%02d",
            c.get(Calendar.DAY_OF_MONTH), c.get(Calendar.MONTH) + 1)
        val fy = fyStartYear(now)
        // two digits of each year, as a bill number uses: 2627
        val fy4 = (fy % 100).toString().padStart(2, '0') + ((fy + 1) % 100).toString().padStart(2, '0')
        val prefix = series + "/" + fy4 + "/" + ddmm + "-"
        val used = (db.query("SELECT COUNT(*) AS n FROM credit_notes WHERE cnNo LIKE ?", prefix + "%")
            .firstOrNull()?.get("n") as? Number)?.toInt() ?: 0
        // the hyphen before the serial marks a credit note, and the whole thing is sixteen
        // characters - the same width as a bill number, so the two can never collide
        return prefix + String.format(Locale.ENGLISH, "%02d", (used + 1).coerceAtMost(99))
    }

    /**
     * Issues a credit note for a bill. Returns the note's number, or a sentence saying why not.
     */
    fun issue(
        db: Db,
        billInv: String,
        reason: String,
        who: String = "",
        series: String = "S01",
        now: Long = System.currentTimeMillis()
    ): String {
        if (reason.isBlank()) return "A credit note needs a reason"
        val b = BillView.byInv(db, billInv) ?: return "That bill could not be read"
        val already = db.query("SELECT cnNo FROM credit_notes WHERE billInv = ?", billInv)
        if (already.isNotEmpty()) return "A credit note was already issued for " + billInv

        val cnNo = nextNumber(db, series, now)
        db.update(
            """INSERT INTO credit_notes(cnNo, billInv, billMs, date, ms, taxable, cgst, sgst, igst,
               tax, total, reason, who) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?)""",
            cnNo, b.inv, b.ms, SimpleDateFormat("dd-MMM-yyyy", Locale.ENGLISH).format(Date(now)),
            now, b.taxablePaise, b.cgstPaise, b.sgstPaise, b.igstPaise,
            b.taxPaise(), b.totalPaise, reason.trim(), who.trim()
        )
        return cnNo
    }

    fun list(db: Db, fromMs: Long, toMs: Long): List<CreditNote> =
        db.query(
            """SELECT id, IFNULL(cnNo,'') AS cn, IFNULL(billInv,'') AS bi, IFNULL(billMs,0) AS bm,
                      IFNULL(date,'') AS d, IFNULL(ms,0) AS m, IFNULL(taxable,0) AS tx,
                      IFNULL(cgst,0) AS c, IFNULL(sgst,0) AS s, IFNULL(igst,0) AS i,
                      IFNULL(tax,0) AS t, IFNULL(total,0) AS to_, IFNULL(reason,'') AS r, IFNULL(who,'') AS w
               FROM credit_notes WHERE ms >= ? AND ms < ? ORDER BY ms DESC""", fromMs, toMs
        ).map {
            CreditNote(
                id = (it["id"] as? Number)?.toLong() ?: 0L,
                cnNo = it["cn"] as? String ?: "",
                billInv = it["bi"] as? String ?: "",
                billMs = (it["bm"] as? Number)?.toLong() ?: 0L,
                date = it["d"] as? String ?: "",
                ms = (it["m"] as? Number)?.toLong() ?: 0L,
                taxablePaise = (it["tx"] as? Number)?.toLong() ?: 0L,
                cgstPaise = (it["c"] as? Number)?.toLong() ?: 0L,
                sgstPaise = (it["s"] as? Number)?.toLong() ?: 0L,
                igstPaise = (it["i"] as? Number)?.toLong() ?: 0L,
                taxPaise = (it["t"] as? Number)?.toLong() ?: 0L,
                totalPaise = (it["to_"] as? Number)?.toLong() ?: 0L,
                reason = it["r"] as? String ?: "",
                who = it["w"] as? String ?: ""
            )
        }

    fun taxablePaise(db: Db, fromMs: Long, toMs: Long): Long =
        list(db, fromMs, toMs).sumOf { it.taxablePaise }

    fun taxPaise(db: Db, fromMs: Long, toMs: Long): Long =
        list(db, fromMs, toMs).sumOf { it.taxPaise }

    private fun fyStartYear(ms: Long): Int {
        val c = Calendar.getInstance().apply { timeInMillis = ms }
        val y = c.get(Calendar.YEAR)
        return if (c.get(Calendar.MONTH) + 1 >= 4) y else y - 1
    }
}
