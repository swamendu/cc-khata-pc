package com.swamendu.cckhata.data

import org.json.JSONArray
import org.json.JSONObject

data class MergeReport(
    val customers: Int = 0,
    val units: Int = 0,
    val bills: Int = 0,
    val skipped: Int = 0,
    val error: String = ""
) {
    val ok: Boolean get() = error.isBlank()
    val total: Int get() = customers + units + bills
}

/**
 * Bringing in what this PC does not have, ported from `mergeJson`.
 *
 * Restore replaces. Merge is the opposite: it adds rows this machine has never seen and **touches
 * nothing it already holds**. Matching is on **natural keys only** - a phone number, an IMEI, an
 * invoice number - because a row id on one machine means nothing on another.
 */
object Merge {

    fun fromJson(db: Db, json: String): MergeReport {
        val root = try { JSONObject(json) } catch (e: Exception) {
            return MergeReport(error = "That is not a backup file: " + (e.message ?: "unreadable"))
        }
        var customers = 0; var units = 0; var bills = 0; var skipped = 0

        fun array(name: String): JSONArray? = root.optJSONArray(name)

        array("customers")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val phone = o.optString("phone").trim()
                if (phone.isBlank()) { skipped++; continue }
                val exists = db.query("SELECT 1 FROM customers WHERE phone = ?", phone).isNotEmpty()
                if (exists) { skipped++; continue }
                db.update("INSERT INTO customers(phone, name, addr1, addr2, pin, gst, state, firstMs, lastMs, bills) VALUES(?,?,?,?,?,?,?,?,?,?)",
                    phone, o.optString("name"), o.optString("addr1"), o.optString("addr2"),
                    o.optString("pin"), o.optString("gst"), o.optString("state"),
                    o.optLong("firstMs"), o.optLong("lastMs"), o.optInt("bills"))
                customers++
            }
        }

        array("units")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val serial = o.optString("serial1").trim()
                if (serial.isBlank()) { skipped++; continue }
                val exists = db.query("SELECT 1 FROM units WHERE serial1 = ?", serial).isNotEmpty()
                if (exists) { skipped++; continue }
                db.update("INSERT INTO units(sku, serial1, serial2, cost, dateIn, status, billMs, branch, mrp, qty) VALUES(?,?,?,?,?,?,?,?,?,?)",
                    o.optString("sku"), serial, o.optString("serial2"), o.optLong("cost"),
                    o.optString("dateIn"), o.optString("status", "IN_STOCK"), o.optLong("billMs"),
                    o.optString("branch"), o.optLong("mrp"), o.optInt("qty", 1))
                units++
            }
        }

        array("bills")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val inv = o.optString("inv").trim()
                if (inv.isBlank()) { skipped++; continue }
                val exists = db.query("SELECT 1 FROM bills WHERE inv = ?", inv).isNotEmpty()
                if (exists) { skipped++; continue }
                // a bill is copied as it stands; it is history, not a new sale
                db.update("""INSERT INTO bills(ms, quote, inv, date, total, taxable, cgst, sgst, igst, tax,
                    interState, cogs, profit, paid, balance, cash, upi, card, buyer, bphone, bgst, bstate,
                    lines, cancelled, branch, series, salesman, gstin)
                    VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)""",
                    o.optLong("ms"), o.optInt("quote"), inv, o.optString("date"),
                    o.optLong("total"), o.optLong("taxable"), o.optLong("cgst"), o.optLong("sgst"),
                    o.optLong("igst"), o.optLong("tax"), o.optInt("interState"), o.optLong("cogs"),
                    o.optLong("profit"), o.optLong("paid"), o.optLong("balance"), o.optLong("cash"),
                    o.optLong("upi"), o.optLong("card"), o.optString("buyer"), o.optString("bphone"),
                    o.optString("bgst"), o.optString("bstate"), o.optString("lines"),
                    o.optInt("cancelled"), o.optString("branch"), o.optString("series"),
                    o.optString("salesman"), o.optString("gstin"))
                bills++
            }
        }

        return MergeReport(customers, units, bills, skipped)
    }
}
