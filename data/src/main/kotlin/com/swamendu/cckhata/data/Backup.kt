package com.swamendu.cckhata.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.SecureRandom
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class ImportResult(val tables: Map<String, Int>, val bills: Int, val totalPaise: Long)

/**
 * The `.pkh` file, read and written.
 *
 * Money crosses this boundary as RUPEES, because that is what the Android app writes and what an
 * existing PenPhata backup holds. Inside this app money is paise. The conversion happens here, in
 * one place, so a restore can never leave a shop with a hundredth of its money.
 */
object Backup {

    private const val MAGIC = "PKH1"

    /** Tables we can carry, with the columns that exist in both apps. */
    /** What a backup carries, table by table. Read by the test that guards it. */
    val TABLES: Map<String, List<String>> = mapOf(
        "branches" to listOf("code", "name", "address", "pincode", "gstin", "phone", "state", "series", "nextSerial", "invCode", "serialMonth", "address2", "landmark", "email", "upi", "bank", "ifsc", "jurisdiction", "defaultTax", "divisor"),
        "people" to listOf("id", "name", "role", "branch", "phone", "active"),
        "customers" to listOf("phone", "name", "addr1", "addr2", "pin", "gst", "state", "firstMs", "lastMs", "bills"),
        "stock" to listOf("id", "model", "imei", "hsn", "cost", "mrp", "qty", "supplier", "addedOn", "brand", "cls", "branch"),
        "units" to listOf("id", "grnId", "lineId", "sku", "serial1", "serial2", "cost", "dateIn", "status", "billMs", "branch", "mrp", "qty", "cls"),
        "schemes" to listOf("id", "name", "brand", "kind", "fromMs", "toMs", "perUnit", "dealerShare", "status", "note"),
        "scheme_claims" to listOf("id", "schemeId", "billMs", "inv", "day", "modelCode", "imei", "qty", "amount", "status", "note", "createdMs"),
        "credit_notes" to listOf("id", "cnNo", "billInv", "billMs", "date", "ms", "taxable", "cgst", "sgst", "igst", "tax", "total", "reason", "who", "nature"),
        "finance" to listOf("ms", "inv", "date", "buyer", "phone", "lender", "tenure", "loanId", "financed", "disbursed", "receivedAmt", "status", "note", "settledDate", "settlementUtr"),

        // Everything below was missing until PP-9.9, when a test that seeds a shop and restores it
        // showed a backup losing its purchases, its ledger, its expenses and its catalogue. A
        // backup that silently drops tables is worse than none: the shop believes it is safe.
        "brands" to listOf("id", "name"),
        "categories" to listOf("id", "name"),
        "models" to listOf("id", "brand", "category", "name", "hsn", "gstRate", "warrantyMonths", "serialised"),
        "skus" to listOf("sku", "brand", "category", "model", "variant", "hsn", "gstRate", "mrp", "identType",
            "modelId", "modelCode", "dp", "mop", "cashPrice", "cardPrice", "financePrice"),
        "distributors" to listOf("id", "name", "gstin", "phone", "address", "creditLimit", "creditDays", "brands", "active"),
        "vendors" to listOf("id", "name", "phone", "note", "active"),
        "dist_brands" to listOf("distributor", "brand", "categories"),
        "filed_months" to listOf("monthMs", "label", "filedMs"),
        "purchases" to listOf("ms", "distributor", "invoiceNo", "date", "branch", "taxable", "gst", "total", "creditDays", "note"),
        "purchase_lines" to listOf("ms", "model", "brand", "category", "hsn", "qty", "cost", "gstRate", "serials"),
        "grn" to listOf("id", "no", "distributor", "brand", "date", "docType", "paperTotal", "taxable", "gst",
            "total", "creditDays", "status", "branch", "createdAt", "createdMs"),
        "grn_lines" to listOf("id", "grnId", "sku", "model", "variant", "category", "hsn", "gstRate", "units", "price", "taxable", "identType"),
        "grn_payments" to listOf("id", "grnId", "distributor", "ms", "amount", "mode", "ref", "note", "kind"),
        "ledger" to listOf("id", "ms", "date", "party", "type", "amt", "descr", "branch"),
        "expenses" to listOf("id", "ms", "note", "amount"),
        "settlements" to listOf("utr", "bank", "date", "amount", "mode", "note", "createdMs"),
        "stock_adjust" to listOf("id", "ms", "model", "brand", "delta", "reason", "by", "branch"),
        "audits" to listOf("id", "ms", "date", "branch", "countedBy", "note", "bookUnits", "countedUnits", "varianceUnits"),
        "audit_lines" to listOf("id", "auditId", "model", "bookQty", "countedQty", "cost"),
        "trade_ins" to listOf("id", "imei", "model", "buyback", "sellerName", "sellerPhone", "condition",
            "declaration", "ms", "resaleMs", "resalePrice", "vendorId", "vendorRate", "note", "branch"),
        "hsn_tax_rates" to listOf("id", "hsn", "rate", "validFrom", "validTo", "note"),
        "sku_price_history" to listOf("id", "sku", "modelCode", "brand", "dp", "mop", "cashPrice",
            "cardPrice", "financePrice", "validFrom", "validTo", "source"),
        "price_drops" to listOf("id", "sku", "model", "oldDp", "newDp", "effectiveMs", "heldUnits", "claimAmt", "note", "createdMs"),
        "debit_notes" to listOf("id", "no", "distributor", "date", "ms", "model", "imei", "qty", "taxable", "gst", "total", "reason"),
        "warranty_claims" to listOf("id", "outSerial", "outModel", "inSerial", "inModel", "brand",
            "customerName", "customerPhone", "claimNo", "ms", "replenished", "note"),
        "sales_day" to listOf("day", "brand", "units", "value", "cogs", "bills", "ms"),
        // a scheme is useless without its slabs and its model codes
        "scheme_slabs" to listOf("id", "schemeId", "fromQty", "toQty", "perUnit"),
        "scheme_models" to listOf("id", "schemeId", "modelCode", "modelName", "perUnit"),
        // and the record of what was changed in the settings, and by whom
        "change_log" to listOf("id", "ms", "who", "action", "detail")
    )

    /** What the backup carries - exposed so a test can prove it covers the schema. */
    fun tablesCarried(): Set<String> = TABLES.keys + "bills"

    /** The columns named for each table, for the same reason. */
    fun tableColumns(): Map<String, List<String>> = TABLES + ("bills" to BILL_COLUMNS)

    private val BILL_COLUMNS = listOf("ms", "quote", "inv", "date", "payMode", "buyer", "bgst", "bphone", "bstate",
        "total", "taxable", "cgst", "sgst", "igst", "tax", "interState", "cogs", "profit", "paid", "balance",
        "cash", "upi", "card", "seller", "lines", "cancelled", "cancelReason", "branch", "series", "salesman", "gstin",
        "baddr1", "baddr2", "blmk", "bpin", "bd", "bpan", "form97")

    /** Columns that hold money and therefore need converting. */
    private val MONEY = setOf("total", "taxable", "cgst", "sgst", "igst", "tax", "cogs", "profit",
        "paid", "balance", "cash", "upi", "card", "cost", "mrp", "perUnit", "dealerShare", "amount", "bd",
        "financed", "disbursed", "receivedAmt",
        // the tables added in PP-9.9 carry money too, and it must be converted like the rest
        "paperTotal", "gst", "price", "amt", "dp", "mop", "cashPrice", "cardPrice", "financePrice",
        "oldDp", "newDp", "claimAmt", "buyback", "resalePrice", "vendorRate", "creditLimit", "value")

    // ------------------------------------------------------------------ writing

    fun toJson(db: Db): String {
        val root = JSONObject()
        root.put("type", "penkhata-backup")
        root.put("format", 1)
        root.put("money", "rupees")
        root.put("source", "cc-khata-pc")
        root.put("savedAt", java.util.Date().toString())

        val invoices = JSONArray()
        for (r in db.query("SELECT " + BILL_COLUMNS.joinToString(",") + " FROM bills ORDER BY ms")) {
            val o = JSONObject()
            for (c in BILL_COLUMNS) putCell(o, c, r[c], toRupees = true)
            invoices.put(o)
        }
        root.put("invoices", invoices)

        for ((table, cols) in TABLES) {
            val arr = JSONArray()
            for (r in db.query("SELECT " + cols.joinToString(",") + " FROM " + table)) {
                val o = JSONObject()
                for (c in cols) putCell(o, c, r[c], toRupees = true)
                arr.put(o)
            }
            root.put(table, arr)
        }
        return root.toString(1)
    }

    private fun putCell(o: JSONObject, col: String, v: Any?, toRupees: Boolean) {
        when {
            v == null -> o.put(col, JSONObject.NULL)
            col in MONEY && v is Number ->
                o.put(col, if (toRupees) v.toLong() / 100.0 else v.toDouble())
            v is Number -> o.put(col, v)
            else -> o.put(col, v.toString())
        }
    }

    // ------------------------------------------------------------------ reading

    /**
     * What a backup holds, read without writing anything.
     *
     * A shop is about to replace its whole book. It should see what the file holds, and when it was
     * made, *before* that happens - not a progress bar afterwards.
     */
    data class Peek(
        val ok: Boolean,
        val made: String,
        val source: String,
        val bills: Int,
        val customers: Int,
        val units: Int,
        val rows: Int,
        val note: String
    )

    fun peek(source: File, password: String? = null): Peek {
        val empty = Peek(false, "", "", 0, 0, 0, 0, "")
        return try {
            val raw = source.readBytes()
            val body = when {
                isEncrypted(raw) -> {
                    if (password.isNullOrEmpty()) return empty.copy(note = "This backup is encrypted - a password is needed")
                    decrypt(raw, password) ?: return empty.copy(note = "Wrong password, or the file is damaged")
                }
                else -> raw
            }
            val json = unzipOrPlain(body)
            val root = try { JSONObject(json) } catch (e: Exception) {
                return empty.copy(note = "That is not a cc khata backup")
            }
            if (root.optString("type") != "penkhata-backup") {
                return empty.copy(note = "That is not a cc khata backup")
            }
            var rows = root.optJSONArray("invoices")?.length() ?: 0
            for ((table, _) in TABLES) rows += root.optJSONArray(table)?.length() ?: 0
            Peek(
                ok = true,
                made = root.optString("savedAt"),
                source = root.optString("source"),
                bills = root.optJSONArray("invoices")?.length() ?: 0,
                customers = root.optJSONArray("customers")?.length() ?: 0,
                units = root.optJSONArray("units")?.length() ?: 0,
                rows = rows,
                note = ""
            )
        } catch (e: Exception) {
            empty.copy(note = "Could not read the file: " + (e.message ?: e.toString()))
        }
    }

    /** A sentence for the screen. */
    fun describe(p: Backup.Peek): String = if (!p.ok) p.note
    else "Made " + p.made.ifBlank { "unknown" } + " by " + p.source.ifBlank { "cc khata" } +
        " - " + p.bills + " bills, " + p.customers + " customers, " + p.units + " units (" + p.rows + " rows)"

    fun fromJson(db: Db, json: String, progress: RestoreProgress? = null): ImportResult {
        val root = JSONObject(json)
        require(root.optString("type") == "penkhata-backup") { "not a PenKhata backup" }
        val counts = LinkedHashMap<String, Int>()

        // how many rows the file holds, counted before the first one is written
        var rowCount = (root.optJSONArray("invoices")?.length() ?: 0)
        for ((table, _) in TABLES) rowCount += root.optJSONArray(table)?.length() ?: 0
        progress?.begin("Reading the file", rowCount)

        db.tx {
            // a restore replaces, it does not add. Everything the file carries is cleared first,
            // inside the same transaction, so a failure leaves the old book exactly as it was.
            db.update("DELETE FROM bills")
            for ((table, _) in TABLES) db.update("DELETE FROM " + table)

            val invoices = root.optJSONArray("invoices") ?: JSONArray()
            var n = 0
            for (i in 0 until invoices.length()) {
                val o = invoices.optJSONObject(i) ?: continue
                insertRow(db, "bills", BILL_COLUMNS, o, fromRupees = true)
                n++
                progress?.tick()
            }
            counts["bills"] = n

            for ((table, cols) in TABLES) {
                val arr = root.optJSONArray(table) ?: continue
                var c = 0
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    insertRow(db, table, cols, o, fromRupees = true)
                    progress?.tick()
                    c++
                }
                counts[table] = c
            }
        }
        val total = (db.query("SELECT IFNULL(SUM(total),0) AS v FROM bills").firstOrNull()?.get("v") as? Number)?.toLong() ?: 0L
        val bills = (db.query("SELECT COUNT(*) AS n FROM bills").firstOrNull()?.get("n") as? Number)?.toInt() ?: 0
        return ImportResult(counts, bills, total)
    }

    private fun insertRow(db: Db, table: String, cols: List<String>, o: JSONObject, fromRupees: Boolean) {
        val present = cols.filter { o.has(it) && !o.isNull(it) }
        if (present.isEmpty()) return
        val sql = "INSERT OR REPLACE INTO " + table + "(" + present.joinToString(",") + ") VALUES(" +
            present.joinToString(",") { "?" } + ")"
        val args = present.map { c ->
            val v = o.get(c)
            when {
                c in MONEY && v is Number -> Math.round(v.toDouble() * 100.0)
                v is Number -> v
                else -> v.toString()
            }
        }.toTypedArray()
        db.update(sql, *args)
    }

    // ------------------------------------------------------------------ the file

    fun writeFile(db: Db, target: File, password: String?): File {
        val json = toJson(db).toByteArray(Charsets.UTF_8)
        val zip = ByteArrayOutputStream()
        ZipOutputStream(zip).use { z ->
            z.putNextEntry(ZipEntry("backup.json"))
            z.write(json)
            z.closeEntry()
        }
        val bytes = if (password.isNullOrEmpty()) zip.toByteArray() else encrypt(zip.toByteArray(), password)
        target.writeBytes(bytes)
        return target
    }

    fun readFile(db: Db, source: File, password: String?, progress: RestoreProgress? = null): ImportResult {
        val raw = source.readBytes()
        val body = when {
            isEncrypted(raw) -> {
                require(!password.isNullOrEmpty()) { "this backup is encrypted - a password is needed" }
                decrypt(raw, password) ?: throw IllegalStateException("wrong password, or the file is damaged")
            }
            else -> raw
        }
        val json = unzipOrPlain(body)
        return fromJson(db, json, progress)
    }

    private fun unzipOrPlain(bytes: ByteArray): String {
        // a zip starts with PK\u0003\u0004
        if (bytes.size > 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) {
            ZipInputStream(bytes.inputStream()).use { z ->
                var e = z.nextEntry
                while (e != null) {
                    if (e.name == "backup.json") return z.readBytes().toString(Charsets.UTF_8)
                    e = z.nextEntry
                }
            }
            throw IllegalStateException("the zip holds no backup.json")
        }
        return bytes.toString(Charsets.UTF_8)
    }

    // ------------------------------------------------------------------ encryption, same as Android

    fun isEncrypted(data: ByteArray): Boolean =
        data.size > 32 && data[0] == 'P'.code.toByte() && data[1] == 'K'.code.toByte() &&
            data[2] == 'H'.code.toByte() && data[3] == '1'.code.toByte()

    fun encrypt(data: ByteArray, password: String): ByteArray {
        val salt = ByteArray(16); SecureRandom().nextBytes(salt)
        val iv = ByteArray(12); SecureRandom().nextBytes(iv)
        val spec = PBEKeySpec(password.toCharArray(), salt, 120000, 256)
        val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key.encoded, "AES"), GCMParameterSpec(128, iv))
        val out = ByteArrayOutputStream()
        out.write(MAGIC.toByteArray()); out.write(salt); out.write(iv); out.write(cipher.doFinal(data))
        return out.toByteArray()
    }

    fun decrypt(data: ByteArray, password: String): ByteArray? = try {
        val salt = data.copyOfRange(4, 20)
        val iv = data.copyOfRange(20, 32)
        val body = data.copyOfRange(32, data.size)
        val spec = PBEKeySpec(password.toCharArray(), salt, 120000, 256)
        val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key.encoded, "AES"), GCMParameterSpec(128, iv))
        cipher.doFinal(body)
    } catch (e: Exception) {
        null
    }
}
