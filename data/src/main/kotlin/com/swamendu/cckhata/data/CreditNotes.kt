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

    /**
     * The natures a note can have, from Tally's "reason for issuing note": 01 sales return,
     * 02 post-sale discount, 04 correction in invoice, 07 others. The distinction is not cosmetic -
     * a return puts the goods back on the shelf and a discount does not.
     */
    val NATURES = listOf("RETURN", "DISCOUNT", "CORRECTION", "OTHERS")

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

    /**
     * A credit note has its own annual series, exactly as an invoice does:
     *
     *     S01/2627/00001   a tax invoice
     *     C01/2627/00001   a credit note
     *
     * Fourteen characters, one series for the whole financial year. The old form carried the day
     * (S01/2627/0912-01), which started a fresh series every morning and ran out at ninety-nine
     * notes - six hundred series a month in the return instead of one.
     */
    fun nextNumber(db: Db, series: String, now: Long = System.currentTimeMillis()): String {
        val fy = fyStartYear(now)
        // two digits of each year, as a bill number uses: 2627
        val fy4 = (fy % 100).toString().padStart(2, '0') + ((fy + 1) % 100).toString().padStart(2, '0')
        // C in place of the outlet's S, so the branch still shows and the two can never be confused
        val prefix = "C" + series.drop(1) + "/" + fy4 + "/"
        val used = (db.query("SELECT COUNT(*) AS n FROM credit_notes WHERE cnNo LIKE ?", prefix + "%")
            .firstOrNull()?.get("n") as? Number)?.toInt() ?: 0
        val n = prefix + String.format(Locale.ENGLISH, "%05d", used + 1)
        check(n.length <= 16) { "a credit note number may not exceed sixteen characters: " + n }
        return n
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
        now: Long = System.currentTimeMillis(),
        /**
         * What kind of note it is: a return puts the goods back on the shelf, a discount does not.
         * Last on purpose, so every existing call still means what it meant.
         */
        nature: String = "RETURN"
    ): String {
        if (reason.isBlank()) return "A credit note needs a reason"
        require(nature.trim().uppercase() in NATURES) {
            "the nature of a note is one of " + NATURES.joinToString(", ")
        }
        val b = BillView.byInv(db, billInv) ?: return "That bill could not be read"
        val already = db.query("SELECT cnNo FROM credit_notes WHERE billInv = ?", billInv)
        if (already.isNotEmpty()) return "A credit note was already issued for " + billInv

        val cnNo = nextNumber(db, series, now)
        db.update(
            """INSERT INTO credit_notes(cnNo, billInv, billMs, date, ms, taxable, cgst, sgst, igst,
               tax, total, reason, who, nature) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?)""",
            cnNo, b.inv, b.ms, SimpleDateFormat("dd-MMM-yyyy", Locale.ENGLISH).format(Date(now)),
            now, b.taxablePaise, b.cgstPaise, b.sgstPaise, b.igstPaise,
            b.taxPaise(), b.totalPaise, reason.trim(), who.trim(), nature.trim().uppercase()
        )

        // Tally's rule, and the Android app does not do it: goods that came back go back on the
        // shelf. Without this the phone is sold, credited, and never sellable again.
        if (nature.trim().uppercase() == "RETURN") {
            for (line in b.lines) {
                if (line.serial.isBlank()) continue
                db.update(
                    "UPDATE units SET status = 'IN_STOCK', billMs = 0 WHERE serial1 = ? AND status = 'SOLD'",
                    line.serial
                )
            }
        }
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
