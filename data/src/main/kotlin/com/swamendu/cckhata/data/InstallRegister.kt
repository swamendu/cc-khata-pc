package com.swamendu.cckhata.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The Installation Register, ported from `buildRegisterXlsx`.
 *
 * This is not a generic export: it is **the sheet the shop files**, one row per item sold, in the
 * column order the brand claim teams ask for. The header block carries the shop, the branch and
 * its GSTIN, and the period, because a register without them is rejected.
 */
object InstallRegister {

    val HEADERS = listOf(
        "Sl.", "Branch", "Date", "Bill Number", "Product Name", "Customer Name", "Address", "Pincode",
        "District", "Delivery Address", "Near Location", "Mobile No", "Phone", "Delivery Dt", "Remarks",
        "Brand", "Class", "Salesman", "Salesman MobNo", "Product Value", "Qty", "Product Srl No."
    )

    fun rows(db: Db, shop: Shop, startMs: Long, endMs: Long): List<List<String>> {
        val fmt = SimpleDateFormat("dd-MM-yyyy", Locale.ENGLISH)
        val out = mutableListOf<List<String>>()
        out.add(listOf(shop.name))
        out.add(listOf("REGD OFFICE : " + shop.address))
        out.add(listOf("Branch : " + shop.code + (if (shop.gstin.isBlank()) "" else " (GSTIN : " + shop.gstin + ")")))
        out.add(listOf("BRANCH ADDRESS : " + listOf(shop.address, shop.address2).filter { it.isNotBlank() }.joinToString(", ")))
        out.add(listOf("Installation Register"))
        val fy = fyLabel(startMs)
        out.add(listOf("Period : " + fmt.format(Date(startMs)) + " To " + fmt.format(Date(endMs - 1)) + " (Financial Year : " + fy + ")"))
        out.add(HEADERS)

        val people = db.query("SELECT name, IFNULL(phone,'') AS p FROM users")
            .associate { (it["name"] as? String ?: "") to (it["p"] as? String ?: "") }

        var sl = 0
        val bills = db.query(
            """SELECT inv, date, buyer, IFNULL(baddr1,'') AS a1, IFNULL(baddr2,'') AS a2, IFNULL(bpin,'') AS pin,
                      IFNULL(bstate,'') AS st, IFNULL(blmk,'') AS lm, bphone, branch, IFNULL(salesman,'') AS sm,
                      IFNULL(cancelReason,'') AS cr, IFNULL(lines,'') AS ln
               FROM bills WHERE IFNULL(quote,0)=0 AND IFNULL(cancelled,0)=0 AND ms >= ? AND ms < ? ORDER BY ms""",
            startMs, endMs
        )
        for (b in bills) {
            val addr = listOf(b["a1"] as? String ?: "", b["a2"] as? String ?: "")
                .filter { it.isNotBlank() }.joinToString(", ")
            for (o in BillView.splitObjects(b["ln"] as? String ?: "")) {
                val qty = BillView.numberField(o, "qty").let { if (it <= 0.0) 1.0 else it }
                val value = BillView.numberField(o, "rate") * qty
                val salesman = b["sm"] as? String ?: ""
                sl++
                out.add(listOf(
                    sl.toString(), b["branch"] as? String ?: "", b["date"] as? String ?: "",
                    b["inv"] as? String ?: "", BillView.field(o, "model"), b["buyer"] as? String ?: "",
                    addr, b["pin"] as? String ?: "", b["st"] as? String ?: "",
                    addr, b["lm"] as? String ?: "", b["bphone"] as? String ?: "", b["bphone"] as? String ?: "",
                    "", b["cr"] as? String ?: "", BillView.field(o, "brand"), "", salesman,
                    people[salesman] ?: "", money(value), if (qty == qty.toLong().toDouble()) qty.toLong().toString() else money(qty),
                    BillView.field(o, "serial")
                ))
            }
        }
        return out
    }

    fun build(db: Db, shop: Shop, startMs: Long, endMs: Long): ByteArray =
        Xlsx.bytes(listOf("Register" to rows(db, shop, startMs, endMs)))

    private fun money(v: Double): String = String.format(Locale.ENGLISH, "%.2f", v)

    private fun fyLabel(ms: Long): String {
        val c = java.util.Calendar.getInstance().apply { timeInMillis = ms }
        val y = c.get(java.util.Calendar.YEAR)
        val m = c.get(java.util.Calendar.MONTH) + 1
        val start = if (m >= 4) y else y - 1
        return start.toString() + "-" + ((start + 1) % 100).toString().padStart(2, '0')
    }
}
