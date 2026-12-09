package com.swamendu.cckhata.data

data class BillLineView(
    val model: String,
    val brand: String,
    val serial: String,
    val hsn: String,
    val qty: Double,
    val ratePaise: Long,
    val discount: Double,
    val gstRate: Double,
    val amountPaise: Long
)

data class BillDetail(
    val ms: Long,
    val inv: String,
    val date: String,
    val buyer: String,
    val phone: String,
    val gstin: String,
    val state: String,
    val addr1: String,
    val addr2: String,
    val landmark: String,
    val pin: String,
    val lines: List<BillLineView>,
    val taxablePaise: Long,
    val cgstPaise: Long,
    val sgstPaise: Long,
    val igstPaise: Long,
    val totalPaise: Long,
    val paidPaise: Long,
    val balancePaise: Long,
    val cashPaise: Long,
    val upiPaise: Long,
    val cardPaise: Long,
    val cancelled: Boolean,
    val cancelReason: String
) {
    val interState: Boolean get() = igstPaise > 0
}

/** One bill, read back from the row it was saved as - never from whatever is on a form now. */
object BillView {

    private val OBJECT = Regex("\\{[^{}]*\\}")
    private fun field(json: String, key: String): String =
        Regex("\"" + key + "\":\"((?:[^\"\\\\]|\\\\.)*)\"").find(json)?.groupValues?.get(1)
            ?.replace("\\\\\"", "\"")?.replace("\\\\\\\\", "\\\\") ?: ""
    private fun number(json: String, key: String): Double =
        Regex("\"" + key + "\":(-?[0-9.]+)").find(json)?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0

    fun byInv(db: Db, inv: String): BillDetail? {
        val r = db.query(
            """SELECT ms, inv, date, buyer, bphone, bgst, bstate, lines, taxable, cgst, sgst, igst,
                      total, paid, balance, cash, upi, card, cancelled, cancelReason,
                      IFNULL(baddr1,'') AS a1, IFNULL(baddr2,'') AS a2, IFNULL(blmk,'') AS lm,
                      IFNULL(bpin,'') AS pin
               FROM bills WHERE inv = ?""", inv.trim()
        ).firstOrNull() ?: return null

        val json = r["lines"] as? String ?: "[]"
        val lines = OBJECT.findAll(json).map { m ->
            val o = m.value
            val qty = number(o, "qty")
            val rate = number(o, "rate")
            BillLineView(
                model = field(o, "model"),
                brand = field(o, "brand"),
                serial = field(o, "serial"),
                hsn = field(o, "hsn"),
                qty = qty,
                ratePaise = Math.round(rate * 100),
                discount = number(o, "discount"),
                gstRate = number(o, "gstRate").takeIf { it > 0 } ?: 18.0,
                amountPaise = Math.round(qty * rate * 100)
            )
        }.toList()

        fun l(k: String) = (r[k] as? Number)?.toLong() ?: 0L
        return BillDetail(
            ms = l("ms"), inv = r["inv"] as? String ?: "", date = r["date"] as? String ?: "",
            buyer = r["buyer"] as? String ?: "", phone = r["bphone"] as? String ?: "",
            gstin = r["bgst"] as? String ?: "", state = r["bstate"] as? String ?: "",
            addr1 = r["a1"] as? String ?: "", addr2 = r["a2"] as? String ?: "",
            landmark = r["lm"] as? String ?: "", pin = r["pin"] as? String ?: "",
            lines = lines,
            taxablePaise = l("taxable"), cgstPaise = l("cgst"), sgstPaise = l("sgst"),
            igstPaise = l("igst"), totalPaise = l("total"), paidPaise = l("paid"),
            balancePaise = l("balance"), cashPaise = l("cash"), upiPaise = l("upi"),
            cardPaise = l("card"),
            cancelled = l("cancelled") != 0L, cancelReason = r["cancelReason"] as? String ?: ""
        )
    }
}
