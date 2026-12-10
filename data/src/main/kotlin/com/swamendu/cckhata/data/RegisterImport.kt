package com.swamendu.cckhata.data

import com.swamendu.cckhata.domain.BillItem
import com.swamendu.cckhata.domain.computeBillPaise
import java.text.SimpleDateFormat
import java.util.Locale

data class ImportLine(
    val desc: String, val brand: String, val cls: String,
    val serial: String, val qty: Double, val rateRupees: Double
)

data class ImportBill(
    val inv: String, val date: String, val ms: Long, val name: String, val phone: String,
    val addr: String, val pin: String, val lines: MutableList<ImportLine>, val totalRupees: Double
)

data class ImportPlan(
    val bills: List<ImportBill> = emptyList(),
    val phones: Int = 0,
    val products: Int = 0,
    val zeroValue: Int = 0,
    val noBrand: Int = 0,
    val duplicateSerials: Int = 0,
    val error: String = ""
) {
    val ok: Boolean get() = error.isBlank()
}

/**
 * Bringing a sales register from another billing system, ported from `buildImportPlan`.
 *
 * The rule that matters: **nothing is written until the shop has seen what was found.** The plan
 * is built, counted and shown; only then is it applied. A register that silently half-imports is
 * worse than one that refuses.
 *
 * The Android app reads .xlsx directly. This reads the same register saved as CSV or TSV, which
 * every spreadsheet will do in one step - reading .xlsx itself is still to come.
 */
object RegisterImport {

    private fun norm(h: String): String =
        h.lowercase(Locale.ENGLISH).replace(" ", "").replace(".", "").replace("_", "").trim()

    /**
     * A spreadsheet straight from the shop's old system, read without asking them to save it as
     * CSV first. The rows are turned into the same text the rest of this file already understands,
     * so there is one set of rules and not two.
     */
    fun planXlsx(bytes: ByteArray): ImportPlan {
        if (!XlsxReader.looksLikeXlsx(bytes)) return ImportPlan(error = "That file is not a spreadsheet")
        val rows = XlsxReader.rows(bytes)
        if (rows.isEmpty()) return ImportPlan(error = "The spreadsheet has no rows in its first sheet")
        val sb = StringBuilder()
        for (row in rows) {
            sb.append(row.joinToString(",") { cell ->
                if (cell.contains(',') || cell.contains('"') || cell.contains('\n')) {
                    "\"" + cell.replace("\"", "\"\"") + "\""
                } else cell
            }).append("\n")
        }
        return plan(sb.toString())
    }

    fun plan(text: String): ImportPlan {
        val rows = parseDelimited(text)
        if (rows.isEmpty()) return ImportPlan(error = "The file is empty")

        var headRow = -1
        for ((i, r) in rows.withIndex()) {
            if (r.any { norm(it) == "billnumber" }) { headRow = i; break }
        }
        if (headRow < 0) return ImportPlan(error = "No 'Bill Number' column found - this does not look like a sales register")

        val head = rows[headRow].map { norm(it) }
        fun col(vararg names: String): Int {
            for (n in names) { val k = head.indexOf(norm(n)); if (k >= 0) return k }
            return -1
        }
        val cBill = col("Bill Number"); val cDate = col("Date"); val cName = col("Customer Name")
        val cProd = col("Product Name"); val cMobile = col("Mobile No", "Mobile"); val cAddr = col("Address")
        val cPin = col("Pincode"); val cBrand = col("Brand"); val cClass = col("Class")
        val cValue = col("Product Value", "Value"); val cQty = col("Qty", "Quantity")
        val cSerial = col("Product Srl No.", "Serial")
        if (cBill < 0 || cProd < 0 || cValue < 0) {
            return ImportPlan(error = "Missing Bill Number, Product Name or Product Value")
        }

        val order = LinkedHashMap<String, ImportBill>()
        val serials = HashMap<String, Int>()
        var zero = 0; var noBrand = 0

        for (i in (headRow + 1) until rows.size) {
            val r = rows[i]
            fun cell(c: Int): String = if (c >= 0 && c < r.size) r[c].trim() else ""
            val inv = cell(cBill); if (inv.isBlank()) continue
            val prod = cell(cProd); if (prod.isBlank()) continue
            val qty = cell(cQty).replace(",", "").toDoubleOrNull() ?: 1.0
            val value = cell(cValue).replace(",", "").toDoubleOrNull() ?: 0.0
            if (value <= 0.004) zero++
            val brandRaw = cell(cBrand); if (brandRaw.isBlank()) noBrand++
            val serial = cell(cSerial)
            if (serial.isNotBlank()) serials[serial] = (serials[serial] ?: 0) + 1

            val dateStr = cell(cDate).take(10)
            val ms = try {
                val fmt = if (dateStr.length >= 10 && dateStr[2] == '-') "dd-MM-yyyy" else "yyyy-MM-dd"
                SimpleDateFormat(fmt, Locale.ENGLISH).parse(dateStr)?.time ?: System.currentTimeMillis()
            } catch (e: Exception) { System.currentTimeMillis() }

            val rate = if (qty > 0.0) value / qty else value
            val line = ImportLine(prod, brandRaw.ifBlank { "OTHER" }, cell(cClass), serial, qty, rate)
            val existing = order[inv]
            if (existing == null) {
                order[inv] = ImportBill(inv, dateStr, ms, cell(cName), cell(cMobile), cell(cAddr), cell(cPin),
                    mutableListOf(line), value)
            } else existing.lines.add(line)
        }

        val bills = order.values.map { b -> b.copy(totalRupees = b.lines.sumOf { l -> l.qty * l.rateRupees }) }
        if (bills.isEmpty()) return ImportPlan(error = "No bill rows found under the header")

        return ImportPlan(
            bills = bills,
            phones = bills.map { it.phone }.filter { it.isNotBlank() }.distinct().size,
            products = bills.flatMap { it.lines }.map { it.desc }.distinct().size,
            zeroValue = zero,
            noBrand = noBrand,
            duplicateSerials = serials.count { it.value > 1 }
        )
    }

    /** Writes the plan. Only ever called after the shop has seen the preview. */
    fun apply(db: Db, plan: ImportPlan, sellerState: String = "21"): Int {
        require(plan.ok) { "this plan has an error and cannot be applied" }
        var written = 0
        db.tx {
            for (b in plan.bills) {
                val exists = db.query("SELECT ms FROM bills WHERE inv = ?", b.inv)
                if (exists.isNotEmpty()) continue
                val items = b.lines.map { BillItem(it.qty, it.rateRupees, 0.0, 18.0) }
                val t = computeBillPaise(items = items, sellerState = sellerState, buyerState = "")
                val linesJson = Billing.linesJson(b.lines.map {
                    NewBillLine(model = it.desc, brand = it.brand, serial = it.serial, qty = it.qty,
                        rate = it.rateRupees, gstRate = 18.0, cost = 0.0,
                        category = if (it.serial.isNotBlank()) "mobile" else "accessories")
                })
                db.update(
                    """INSERT OR IGNORE INTO bills(ms, quote, inv, date, total, taxable, cgst, sgst, igst, tax,
                       interState, cogs, profit, paid, balance, cash, upi, card, buyer, bphone, baddr1, bpin,
                       branch, series, gstin, lines, bd)
                       VALUES(?,0,?,?,?,?,?,?,?,?,0,0,0,?,0,?,0,0,?,?,?,?,'S01',?,?,?,0)""",
                    b.ms, b.inv, b.date, t.grand.value, t.taxable.value, t.cgst.value, t.sgst.value,
                    t.igst.value, t.tax.value, t.paid.value, t.paid.value, b.name, b.phone, b.addr, b.pin,
                    b.inv.substringBeforeLast('/', ""), "", linesJson
                )
                written++
            }
        }
        return written
    }

    /** CSV, TSV or semicolon separated, with quotes honoured. */
    private fun parseDelimited(text: String): List<List<String>> {
        val clean = text.replace("\r\n", "\n").replace('\r', '\n')
        if (clean.isBlank()) return emptyList()
        val firstLine = clean.lineSequence().firstOrNull { it.isNotBlank() } ?: ""
        val delim = when {
            firstLine.count { it == '\t' } >= firstLine.count { it == ',' } && firstLine.contains('\t') -> '\t'
            firstLine.count { it == ';' } > firstLine.count { it == ',' } -> ';'
            else -> ','
        }
        val rows = mutableListOf<List<String>>()
        var cur = mutableListOf<String>()
        val cell = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < clean.length) {
            val c = clean[i]
            when {
                inQuotes && c == '"' && i + 1 < clean.length && clean[i + 1] == '"' -> { cell.append('"'); i++ }
                c == '"' -> inQuotes = !inQuotes
                !inQuotes && c == delim -> { cur.add(cell.toString()); cell.setLength(0) }
                !inQuotes && c == '\n' -> { cur.add(cell.toString()); rows.add(cur); cur = mutableListOf(); cell.setLength(0) }
                else -> cell.append(c)
            }
            i++
        }
        if (cell.isNotEmpty() || cur.isNotEmpty()) { cur.add(cell.toString()); rows.add(cur) }
        return rows.filter { r -> r.any { it.isNotBlank() } }
    }
}
