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
    val marginCost: Double = 0.0,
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
    val finance: String = "",
    val buybackPaise: Long = 0L,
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
    /** The paise between the parts and the rounded total, kept so the bill adds up. */
    val roundOffPaise: Long = 0L,
    val paidPaise: Long,
    val balancePaise: Long,
    val cashPaise: Long,
    val upiPaise: Long,
    val cardPaise: Long,
    val cancelled: Boolean,
    val cancelReason: String,
    /** A quotation: numbered and printed, but never a sale. */
    val quote: Boolean = false,
    /** When a quotation has been turned into a bill, the bill's number. */
    val convertedTo: String = "",
    /** The person who served the customer - on a brand's counter, its own sales rep. */
    val salesman: String = ""
) {
    val interState: Boolean get() = igstPaise > 0
    /** The tax on the bill, which is what a credit note has to reverse exactly. */
    fun taxPaise(): Long = cgstPaise + sgstPaise + igstPaise
}

/** One bill, read back from the row it was saved as - never from whatever is on a form now. */
object BillView {

    private val OBJECT = Regex("\\{[^{}]*\\}")

    /** A bill's stored lines, parsed. One place, so a repair and a reprint always agree. */
    fun parseLines(json: String): List<BillLineView> =
        OBJECT.findAll(json).map { m ->
            val o = m.value
            val qty = number(o, "qty")
            val rate = number(o, "rate")
            BillLineView(
                model = fieldInternal(o, "model"),
                brand = fieldInternal(o, "brand"),
                serial = fieldInternal(o, "serial"),
                hsn = fieldInternal(o, "hsn"),
                qty = qty,
                ratePaise = Math.round(rate * 100),
                discount = number(o, "discount"),
                gstRate = number(o, "gstRate").takeIf { it > 0 } ?: 18.0,
                marginCost = number(o, "marginCost"),
                amountPaise = Math.round(qty * rate * 100)
            )
        }.toList()
    /** The line objects in a saved bill, as raw JSON strings. */
    fun splitObjects(json: String): List<String> {
        val out = mutableListOf<String>()
        var depth = 0; var start = -1; var inStr = false; var esc = false
        for (i in json.indices) {
            val c = json[i]
            if (inStr) {
                if (esc) esc = false else if (c == '\\') esc = true else if (c == '"') inStr = false
                continue
            }
            when (c) {
                '"' -> inStr = true
                '{' -> { if (depth == 0) start = i; depth++ }
                '}' -> { depth--; if (depth == 0 && start >= 0) { out.add(json.substring(start, i + 1)); start = -1 } }
            }
        }
        return out
    }

    /** One string field from a line object. */
    fun field(obj: String, key: String): String {
        val m = Regex("\"" + Regex.escape(key) + "\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").find(obj)
        return m?.groupValues?.get(1)?.replace("\\\"", "\"")?.replace("\\\\", "\\") ?: ""
    }

    /** One numeric field from a line object - rate and qty are numbers, not strings. */
    fun numberField(obj: String, key: String): Double =
        Regex("\"" + Regex.escape(key) + "\"\\s*:\\s*(-?[0-9.]+)").find(obj)
            ?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0

    private fun fieldInternal(json: String, key: String): String =
        Regex("\"" + key + "\":\"((?:[^\"\\\\]|\\\\.)*)\"").find(json)?.groupValues?.get(1)
            ?.replace("\\\\\"", "\"")?.replace("\\\\\\\\", "\\\\") ?: ""
    private fun number(json: String, key: String): Double =
        Regex("\"" + key + "\":(-?[0-9.]+)").find(json)?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0

    fun byInv(db: Db, inv: String): BillDetail? {
        val r = db.query(
            """SELECT ms, inv, date, buyer, bphone, bgst, bstate, lines, taxable, cgst, sgst, igst,
                      total, IFNULL(roundOff,0) AS ro, paid, balance, cash, upi, card, cancelled, cancelReason,
                      IFNULL(baddr1,'') AS a1, IFNULL(baddr2,'') AS a2, IFNULL(blmk,'') AS lm,
                      IFNULL(bpin,'') AS pin, IFNULL(finance,'') AS fin,
                      IFNULL(quote,0) AS q, IFNULL(convertedTo,'') AS conv,
                      IFNULL(salesman,'') AS sm
               FROM bills WHERE inv = ?""", inv.trim()
        ).firstOrNull() ?: return null

        val json = r["lines"] as? String ?: "[]"
        val lines = parseLines(json)

        fun l(k: String) = (r[k] as? Number)?.toLong() ?: 0L
        return BillDetail(
            ms = l("ms"), inv = r["inv"] as? String ?: "", date = r["date"] as? String ?: "",
            buyer = r["buyer"] as? String ?: "", phone = r["bphone"] as? String ?: "",
            gstin = r["bgst"] as? String ?: "", state = r["bstate"] as? String ?: "",
            finance = r["fin"] as? String ?: "",
            quote = ((r["q"] as? Number)?.toInt() ?: 0) != 0,
            convertedTo = r["conv"] as? String ?: "",
            salesman = r["sm"] as? String ?: "",
            buybackPaise = lines.sumOf { Math.round(it.marginCost * 100) },
            addr1 = r["a1"] as? String ?: "", addr2 = r["a2"] as? String ?: "",
            landmark = r["lm"] as? String ?: "", pin = r["pin"] as? String ?: "",
            lines = lines,
            taxablePaise = l("taxable"), cgstPaise = l("cgst"), sgstPaise = l("sgst"),
            igstPaise = l("igst"), totalPaise = l("total"),
            roundOffPaise = l("ro"), paidPaise = l("paid"),
            balancePaise = l("balance"), cashPaise = l("cash"), upiPaise = l("upi"),
            cardPaise = l("card"),
            cancelled = l("cancelled") != 0L, cancelReason = r["cancelReason"] as? String ?: ""
        )
    }
}
