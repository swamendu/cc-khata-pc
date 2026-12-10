package com.swamendu.cckhata.data

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class DebitNote(
    val id: Long, val no: String, val distributor: String, val date: String, val ms: Long,
    val model: String, val imei: String, val qty: Int,
    val taxablePaise: Long, val gstPaise: Long, val totalPaise: Long, val reason: String
)

/**
 * A phone going back to the distributor, ported from `saveDebitNote`.
 *
 * The rule is the same as a sale, in reverse: **the unit leaves the shelf**. A phone sent back is
 * not stock, and leaving it there would have the shop believe it owns something it posted away.
 *
 * The note carries its own number in the same sixteen characters - `DRN` in the series slot, so a
 * debit note can never be mistaken for a bill or a credit note.
 */
object DebitNotes {

    /**
     * A debit note has its own annual series, exactly as an invoice does:
     *
     *     S01/2627/00001   a tax invoice
     *     D01/2627/00001   a debit note
     *
     * Fourteen characters, one series for the whole financial year, no date in the number.
     */
    fun nextNumber(db: Db, branch: String = "S01", now: Long = System.currentTimeMillis()): String {
        val c = Calendar.getInstance().apply { timeInMillis = now }
        val y = c.get(Calendar.YEAR)
        val fy = if (c.get(Calendar.MONTH) + 1 >= 4) y else y - 1
        val fy4 = (fy % 100).toString().padStart(2, '0') + ((fy + 1) % 100).toString().padStart(2, '0')
        val prefix = "D" + branch.drop(1) + "/" + fy4 + "/"
        val used = (db.query("SELECT COUNT(*) AS n FROM debit_notes WHERE no LIKE ?", prefix + "%")
            .firstOrNull()?.get("n") as? Number)?.toInt() ?: 0
        val n = prefix + String.format(Locale.ENGLISH, "%05d", used + 1)
        check(n.length <= 16) { "a debit note number may not exceed sixteen characters: " + n }
        return n
    }

    /**
     * Raises a debit note and takes the unit off the shelf.
     * Returns the note's number, or a sentence saying why it could not be raised.
     */
    fun issue(
        db: Db,
        distributor: String,
        model: String,
        imei: String,
        qty: Int = 1,
        taxableRupees: Double = 0.0,
        gstRupees: Double = 0.0,
        reason: String = "",
        branch: String = "S01",
        now: Long = System.currentTimeMillis()
    ): String {
        if (distributor.isBlank()) return "Say which distributor the stock went back to"
        if (model.isBlank()) return "Say which model went back"
        if (qty <= 0) return "A return needs at least one unit"
        if (reason.isBlank()) return "A debit note needs a reason"

        val serial = imei.trim()
        if (serial.isNotBlank()) {
            val row = db.query("SELECT status FROM units WHERE serial1 = ?", serial).firstOrNull()
                ?: return "Serial " + serial + " is not on the shelf"
            val status = row["status"] as? String ?: ""
            if (status != "IN_STOCK") return "Serial " + serial + " is not in stock (" + status + ")"
        }

        val no = nextNumber(db, branch, now)
        val taxable = Math.round(taxableRupees * 100)
        val gst = Math.round(gstRupees * 100)
        return db.tx {
            db.update(
                """INSERT INTO debit_notes(no, distributor, date, ms, model, imei, qty, taxable, gst, total, reason)
                   VALUES(?,?,?,?,?,?,?,?,?,?,?)""",
                no, distributor.trim(), SimpleDateFormat("dd-MMM-yyyy", Locale.ENGLISH).format(Date(now)),
                now, model.trim(), serial, qty, taxable, gst, taxable + gst, reason.trim()
            )
            // the unit leaves the shelf, the same way a sale takes it
            if (serial.isNotBlank()) {
                db.update("UPDATE units SET status = 'RETURNED' WHERE serial1 = ? AND IFNULL(status,'') = 'IN_STOCK'", serial)
            } else {
                db.update(
                    "UPDATE units SET status = 'RETURNED' WHERE id IN (" +
                        "SELECT id FROM units WHERE sku = ? AND IFNULL(status,'') = 'IN_STOCK' LIMIT ?)",
                    model.trim(), qty
                )
            }
            no
        }
    }

    fun list(db: Db, limit: Int = 100): List<DebitNote> =
        db.query(
            """SELECT id, IFNULL(no,'') AS n, IFNULL(distributor,'') AS d, IFNULL(date,'') AS dt,
                      IFNULL(ms,0) AS m, IFNULL(model,'') AS mo, IFNULL(imei,'') AS im, IFNULL(qty,0) AS q,
                      IFNULL(taxable,0) AS tx, IFNULL(gst,0) AS g, IFNULL(total,0) AS t, IFNULL(reason,'') AS r
               FROM debit_notes ORDER BY ms DESC LIMIT ?""", limit
        ).map {
            DebitNote(
                id = (it["id"] as? Number)?.toLong() ?: 0L,
                no = it["n"] as? String ?: "",
                distributor = it["d"] as? String ?: "",
                date = it["dt"] as? String ?: "",
                ms = (it["m"] as? Number)?.toLong() ?: 0L,
                model = it["mo"] as? String ?: "",
                imei = it["im"] as? String ?: "",
                qty = (it["q"] as? Number)?.toInt() ?: 0,
                taxablePaise = (it["tx"] as? Number)?.toLong() ?: 0L,
                gstPaise = (it["g"] as? Number)?.toLong() ?: 0L,
                totalPaise = (it["t"] as? Number)?.toLong() ?: 0L,
                reason = it["r"] as? String ?: ""
            )
        }

    fun totalPaise(db: Db, fromMs: Long, toMs: Long): Long =
        (db.query("SELECT IFNULL(SUM(total),0) AS v FROM debit_notes WHERE ms >= ? AND ms < ?", fromMs, toMs)
            .firstOrNull()?.get("v") as? Number)?.toLong() ?: 0L
}
