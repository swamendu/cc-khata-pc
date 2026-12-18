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
import javax.crypto.CipherOutputStream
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
        "people" to listOf("id", "name", "role", "branch", "phone", "active", "brand"),
        // every login. It was not carried at all, so a restore used to leave the shop with no one
        // able to sign in - found while adding the brand to a person.
        "users" to listOf("id", "name", "role", "salt", "hash", "active", "createdMs", "lastLoginMs", "brand", "phone"),
        "customers" to listOf("phone", "name", "addr1", "addr2", "pin", "gst", "state", "firstMs", "lastMs", "bills"),
        "stock" to listOf("id", "model", "imei", "hsn", "cost", "mrp", "qty", "supplier", "addedOn", "brand", "cls", "branch"),
        "units" to listOf("id", "grnId", "lineId", "sku", "serial1", "serial2", "cost", "dateIn", "status", "billMs", "branch", "mrp", "qty", "cls"),
        "schemes" to listOf("id", "name", "brand", "kind", "fromMs", "toMs", "perUnit", "dealerShare", "status", "note"),
        "quotes" to listOf("id", "ref", "state", "outlet", "gstin", "createdBy", "createdMs",
            "pushedMs", "parkedMs", "invoicedMs", "expiredMs", "inv", "buyerName", "buyerPhone",
            "buyerAddr", "lines", "quotedRupees", "finalRupees", "editedBy", "editedMs", "note"),
        "discounts" to listOf("id", "quoteId", "outlet", "model", "serial", "listPaise", "askedPaise",
            "state", "requestedBy", "requestedMs", "decidedBy", "decidedMs", "approvedPaise", "note"),
        "quote_events" to listOf("id", "quoteId", "ms", "kind", "who", "detail"),
        "allocation_events" to listOf("id", "inv", "ms", "amount", "kind", "operator", "reason"),
        "scheme_claims" to listOf("id", "schemeId", "billMs", "inv", "day", "modelCode", "imei", "qty", "amount", "status", "note", "createdMs", "mode"),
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
        // what the e-invoice portal said is a record of the shop's compliance, not machine state
        "einvoice" to listOf("inv", "status", "irn", "ackNo", "ackDate", "qr", "error", "payload", "atMs"),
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
        "audits" to listOf("id", "ms", "date", "branch", "countedBy", "note", "bookUnits", "countedUnits", "varianceUnits",
                           "brand", "state", "verifiedBy", "verifiedMs"),
        "audit_lines" to listOf("id", "auditId", "model", "bookQty", "countedQty", "cost",
                                "serial", "brand", "scannedMs", "result"),
        "trade_ins" to listOf("id", "imei", "model", "buyback", "sellerName", "sellerPhone", "condition", "vendor", "vendorRate",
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
        "baddr1", "baddr2", "blmk", "bpin", "bd", "bpan", "form97",
        // these three were missing: a restore silently lost the finance amount, the round-off and
        // (from PP-19.7d) the exchange, so a bill came back looking different from the one saved
        "finance", "roundOff", "exchange")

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
            withPayload(source, password) { reader -> readPeek(reader) }
        } catch (e: Exception) {
            // anything unreadable is, to the shop, "not a backup of this book" - with the reason
            // kept so a damaged file is not mistaken for a wrong one
            empty.copy(note = "That is not a cc khata backup (" + (e.message ?: e.javaClass.simpleName) + ")")
        }
    }

    /** Counts what a file holds, reading it once and keeping none of it. */
    private fun readPeek(reader: java.io.Reader): Peek {
        val empty = Peek(false, "", "", 0, 0, 0, 0, "")
        val pull = JsonPull(reader)
        var kind = ""; var savedAt = ""; var sourceName = ""
        var bills = 0; var customers = 0; var units = 0; var rows = 0
        if (pull.next() != Tok.BeginObject) return empty.copy(note = "That is not a cc khata backup")

        while (true) {
            when (val t = pull.next()) {
                is Tok.EndObject, Tok.Eof -> break
                is Tok.Str -> when (t.value) {
                    "invoices", "customers", "units" -> {
                        val n = countRows(pull)
                        rows += n
                        when (t.value) {
                            "invoices" -> bills = n
                            "customers" -> customers = n
                            "units" -> units = n
                        }
                    }
                    "type" -> { val v = pull.next(); if (v is Tok.Str) kind = v.value else pull.skipValue() }
                    "savedAt" -> { val v = pull.next(); if (v is Tok.Str) savedAt = v.value else pull.skipValue() }
                    "source" -> { val v = pull.next(); if (v is Tok.Str) sourceName = v.value else pull.skipValue() }
                    else -> if (TABLES.containsKey(t.value)) rows += countRows(pull) else pull.skipValue()
                }
                else -> break
            }
        }
        if (kind != "penkhata-backup") return empty.copy(note = "That is not a cc khata backup")
        return Peek(ok = true, made = savedAt, source = sourceName, bills = bills,
            customers = customers, units = units, rows = rows, note = "")
    }

    /** Counts the objects in an array without keeping any of them. */
    private fun countRows(pull: JsonPull): Int {
        if (pull.next() != Tok.BeginArray) { pull.skipValue(); return 0 }
        var n = 0
        while (true) {
            when (pull.next()) {
                is Tok.EndArray, Tok.Eof -> return n
                is Tok.BeginObject -> { n++; pull.skipRestOfObject() }
                else -> {}
            }
        }
    }

    // ------------------------------------------------------------------ the file

    /**
     * Writes the whole book to one file, streaming the entire way.
     *
     * The old version built the JSON as a String, copied it into a ByteArrayOutputStream, copied
     * that again, and encrypted a third copy - four full books in memory. At five lakh bills that
     * ran out of heap; at fifty lakh the raw text alone passes Java's 2.1 GB array limit.
     *
     * Now: JSON straight into the zip entry, the zip straight into the cipher, the cipher straight
     * into the file. Memory is one row and a 64 KB buffer, whatever the size of the book.
     *
     * The file is written under a temporary name and moved into place only when it is complete and
     * flushed to the disk, so a power cut leaves the previous good backup untouched.
     */
    fun writeFile(db: Db, target: File, password: String?): File {
        val parent = target.absoluteFile.parentFile
        if (parent != null && !parent.exists()) parent.mkdirs()
        val tmp = File(parent, "." + target.name + ".building")
        tmp.delete()

        var moved = false
        try {
            java.nio.channels.FileChannel.open(tmp.toPath(),
                java.nio.file.StandardOpenOption.WRITE,
                java.nio.file.StandardOpenOption.TRUNCATE_EXISTING,
                java.nio.file.StandardOpenOption.CREATE).use { ch ->
                val fileOut = java.io.BufferedOutputStream(
                    java.nio.channels.Channels.newOutputStream(ch), 64 * 1024)
                val plain = object : java.io.FilterOutputStream(fileOut) {
                    override fun close() { flush() }   // the channel is closed by use{}
                }
                // the format puts its own header in front of the ciphertext: the magic, the salt
                // and the IV. It must be written in the clear, before the cipher starts.
                // a new encrypted backup is chunked, so it can be opened again at any size
                val payload: java.io.OutputStream = if (password.isNullOrEmpty()) plain
                    else ChunkedCipher.Encrypting(plain, password)

                ZipOutputStream(payload).use { zos ->
                    // level 1: several times faster than the default, about 15% larger - and this
                    // file is written while the shop is open
                    zos.setLevel(java.util.zip.Deflater.BEST_SPEED)
                    zos.putNextEntry(ZipEntry("backup.json"))
                    val writer = java.io.BufferedWriter(
                        java.io.OutputStreamWriter(zos, Charsets.UTF_8), 32 * 1024)
                    writeJson(db, writer)
                    writer.flush()          // never closes: the zip entry owns this stream
                    zos.closeEntry()
                    zos.finish()
                }
                fileOut.flush()
                ch.force(true)              // on the disk before it is given the real name
            }
            moveIntoPlace(tmp, target)
            moved = true
            return target
        } finally {
            if (!moved) tmp.delete()
        }
    }

    /** JSON, table by table, straight out of the cursor. Nothing is held. */
    private fun writeJson(db: Db, out: java.io.Writer) {
        val j = JsonStream(out)
        j.beginObject()
        j.name("type"); j.value("penkhata-backup")
        j.name("format"); j.number(1)
        j.name("money"); j.value("rupees")
        j.name("source"); j.value("cc-khata-pc")
        j.name("savedAt"); j.value(java.util.Date().toString())

        j.name("invoices")
        j.beginArray()
        db.each("SELECT " + BILL_COLUMNS.joinToString(",") + " FROM bills ORDER BY ms") { row ->
            j.beginObject()
            for (c in BILL_COLUMNS) {
                j.name(c)
                when {
                    row.raw(c) == null -> j.value(null)
                    c in MONEY -> j.value(row.long(c) / 100.0)
                    else -> j.value(row.raw(c))
                }
            }
            j.endObject()
        }
        j.endArray()

        for ((table, cols) in TABLES) {
            j.name(table)
            j.beginArray()
            db.each("SELECT " + cols.joinToString(",") + " FROM " + table) { row ->
                j.beginObject()
                for (c in cols) {
                    j.name(c)
                    val v = row.raw(c)
                    // exactly what putCell(..., toRupees = true) did for a table: money goes out in
                    // RUPEES, not paise, because the reader multiplies by a hundred to bring it
                    // back. Writing paise here would inflate every figure by a hundred on restore.
                    j.value(when {
                        v == null -> null
                        c in MONEY && v is Number -> v.toDouble() / 100.0
                        v is Number -> v
                        else -> v.toString()
                    })
                }
                j.endObject()
            }
            j.endArray()
        }

        j.endObject()
        j.flush()
    }

    /** Windows holds a file briefly after it is written: Defender and Explorer both look at it. */
    private fun moveIntoPlace(tmp: File, target: File) {
        var last: Exception? = null
        for (attempt in 0 until 6) {
            try {
                java.nio.file.Files.move(tmp.toPath(), target.toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE)
                return
            } catch (e: java.nio.file.AccessDeniedException) {
                last = e
                Thread.sleep(50L shl attempt)
            } catch (e: java.nio.file.AtomicMoveNotSupportedException) {
                java.nio.file.Files.move(tmp.toPath(), target.toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING)
                return
            }
        }
        throw last ?: java.io.IOException("the backup could not be moved into place")
    }

    /**
     * The cipher this format already uses, set up for writing, with the header that must precede it.
     *
     * Encryption streams: the cipher emits blocks as they arrive, so memory stays flat. (Decryption
     * does not - see the note on `readFile`.)
     */
    private fun cipherFor(password: String): Pair<Cipher, ByteArray> {
        val salt = ByteArray(16); SecureRandom().nextBytes(salt)
        val iv = ByteArray(12); SecureRandom().nextBytes(iv)
        val spec = PBEKeySpec(password.toCharArray(), salt, 120000, 256)
        val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key.encoded, "AES"), GCMParameterSpec(128, iv))
        val header = ByteArrayOutputStream().apply {
            write(MAGIC.toByteArray()); write(salt); write(iv)
        }.toByteArray()
        return cipher to header
    }

    /**
     * Opens the payload and hands the reader to [block] while the stream is still open.
     *
     * The reader must be used inside this call: closing the file at the end of it is what makes a
     * large restore possible without holding the bytes.
     */
    private fun <T> withPayload(source: File, password: String?, block: (java.io.Reader) -> T): T {
        if (isEncryptedFile(source)) {
            require(!password.isNullOrEmpty()) { "this backup is encrypted - a password is needed" }
            if (isChunked(source)) {
                // streamed: one chunk in memory at a time
                return java.io.BufferedInputStream(source.inputStream(), 64 * 1024).use { raw ->
                    ChunkedCipher.Decrypting(raw, password).use { clear ->
                        openPayload(clear, block)
                    }
                }
            }
            // the older single-tag format still opens; it has to be held whole, by design
            val body = decrypt(source.readBytes(), password)
                ?: throw IllegalStateException("wrong password, or the file is damaged")
            val r = if (looksZipped(body)) unzipToReader(body)
            else java.io.BufferedReader(java.io.StringReader(String(body, Charsets.UTF_8)))
            return block(r)
        }
        return java.io.BufferedInputStream(source.inputStream(), 64 * 1024).use { input ->
            input.mark(4)
            val head = ByteArray(4)
            val n = input.read(head)
            input.reset()
            val zipped = n == 4 && head[0] == 0x50.toByte() && head[1] == 0x4B.toByte()
            val r = if (zipped) {
                val zip = java.util.zip.ZipInputStream(input)
                zip.nextEntry
                java.io.BufferedReader(java.io.InputStreamReader(zip, Charsets.UTF_8), 64 * 1024)
            } else {
                java.io.BufferedReader(java.io.InputStreamReader(input, Charsets.UTF_8), 64 * 1024)
            }
            block(r)
        }
    }

    private fun isEncryptedFile(source: File): Boolean {
        val magic = firstFour(source) ?: return false
        return magic == MAGIC || magic == ChunkedCipher.MAGIC
    }

    private fun isChunked(source: File): Boolean = firstFour(source) == ChunkedCipher.MAGIC

    private fun firstFour(source: File): String? =
        source.inputStream().use { input ->
            val head = ByteArray(4)
            val n = input.read(head)
            if (n == 4) String(head, Charsets.US_ASCII) else null
        }

    /** Opens a payload that may or may not be zipped, over a stream of any kind. */
    private fun <T> openPayload(input: java.io.InputStream, block: (java.io.Reader) -> T): T {
        val buffered = if (input is java.io.BufferedInputStream) input
        else java.io.BufferedInputStream(input, 64 * 1024)
        buffered.mark(4)
        val head = ByteArray(4)
        val n = buffered.read(head)
        buffered.reset()
        val zipped = n == 4 && head[0] == 0x50.toByte() && head[1] == 0x4B.toByte()
        val reader = if (zipped) {
            val zip = java.util.zip.ZipInputStream(buffered)
            zip.nextEntry
            java.io.BufferedReader(java.io.InputStreamReader(zip, Charsets.UTF_8), 64 * 1024)
        } else {
            java.io.BufferedReader(java.io.InputStreamReader(buffered, Charsets.UTF_8), 64 * 1024)
        }
        return block(reader)
    }

    private fun looksZipped(b: ByteArray): Boolean =
        b.size > 2 && b[0] == 0x50.toByte() && b[1] == 0x4B.toByte()

    private fun unzipToReader(body: ByteArray): java.io.Reader {
        val zip = java.util.zip.ZipInputStream(java.io.ByteArrayInputStream(body))
        zip.nextEntry
        return java.io.BufferedReader(java.io.InputStreamReader(zip, Charsets.UTF_8))
    }

    /**
     * Restores a backup without ever holding it.
     *
     * The zip entry is opened as a stream, the JSON is pulled token by token, and each row is
     * written as it arrives. Memory is one row, not one book - which is what makes a
     * five-lakh-bill restore possible at all.
     *
     * An encrypted file is the one exception: AES-GCM verifies one tag over the whole payload, so
     * the JCE must hold it all before `doFinal` can say the file is genuine. That is a property of
     * the format, and it is why a chunked variant is the next change.
     */
    fun readFile(db: Db, source: File, password: String?, progress: RestoreProgress? = null): ImportResult =
        withPayload(source, password) { reader ->
            try {
                restoreFrom(db, reader, progress)
            } catch (e: Exception) {
                throw IllegalStateException((e.message ?: e.javaClass.simpleName), e)
            }
        }

    /** One sentence about what a file holds, for the screen that is about to replace the book. */
    fun describe(p: Peek): String = if (!p.ok) p.note
    else "Made " + p.made.ifBlank { "unknown" } + " by " + p.source.ifBlank { "cc khata" } +
        " - " + p.bills + " bills, " + p.customers + " customers, " + p.units + " units (" + p.rows + " rows)"

    /** Restores from a JSON string. Kept for the tests and for a file already in memory. */
    fun fromJson(db: Db, json: String, progress: RestoreProgress? = null): ImportResult =
        restoreFrom(db, java.io.BufferedReader(java.io.StringReader(json)), progress)

    /** The token-by-token restore. */
    private fun restoreFrom(db: Db, reader: java.io.Reader, progress: RestoreProgress?): ImportResult {
        val pull = JsonPull(reader)
        val counts = LinkedHashMap<String, Int>()
        var kind = ""
        var bills = 0
        var sawInvoices = false

        db.tx {
            // a restore replaces; it does not add
            db.update("DELETE FROM bills")
            for ((table, _) in TABLES) db.update("DELETE FROM " + table)

            if (pull.next() != Tok.BeginObject) throw IllegalStateException("not a PenKhata backup")

            while (true) {
                when (val t = pull.next()) {
                    is Tok.EndObject, Tok.Eof -> return@tx
                    is Tok.Str -> when {
                        t.value == "invoices" -> {
                            sawInvoices = true
                            bills = readRows(pull) { row ->
                                insertRowMap(db, "bills", BILL_COLUMNS, row, fromRupees = true)
                                progress?.tick()
                            }
                            counts["bills"] = bills
                        }
                        TABLES.containsKey(t.value) -> {
                            val cols = TABLES.getValue(t.value)
                            counts[t.value] = readRows(pull) { row ->
                                insertRowMap(db, t.value, cols, row, fromRupees = true)
                                progress?.tick()
                            }
                        }
                        else -> {
                            // a key this build does not know - skip its value whole
                            if (t.value == "type") {
                                val v = pull.next()
                                if (v is Tok.Str) kind = v.value else pull.skipValue()
                            } else {
                                pull.skipValue()
                            }
                        }
                    }
                    else -> throw IllegalStateException("not a PenKhata backup")
                }
            }
        }

        if (kind.isNotEmpty() && kind != "penkhata-backup") throw IllegalStateException("not a PenKhata backup")
        if (!sawInvoices) throw IllegalStateException("that file holds no bills")

        val total = (db.query("SELECT IFNULL(SUM(total),0) AS v FROM bills").firstOrNull()?.get("v") as? Number)?.toLong() ?: 0L
        val billCount = (db.query("SELECT COUNT(*) AS n FROM bills").firstOrNull()?.get("n") as? Number)?.toInt() ?: 0
        return ImportResult(counts, billCount, total)
    }

    /** Reads `[ {...}, {...} ]`, handing one row over at a time. */
    private fun readRows(pull: JsonPull, onRow: (Map<String, Any?>) -> Unit): Int {
        if (pull.next() != Tok.BeginArray) { pull.skipValue(); return 0 }
        var n = 0
        while (true) {
            when (pull.next()) {
                is Tok.EndArray, Tok.Eof -> return n
                is Tok.BeginObject -> {
                    val row = LinkedHashMap<String, Any?>()
                    var done = false
                    while (!done) {
                        when (val t = pull.next()) {
                            is Tok.EndObject, Tok.Eof -> done = true
                            is Tok.Str -> {
                                when (val v = pull.next()) {
                                    is Tok.Str -> row[t.value] = v.value
                                    is Tok.Num -> row[t.value] = v.value
                                    is Tok.Lit -> row[t.value] = v.value
                                    else -> { pull.skipValue(); done = true }
                                }
                            }
                            else -> done = true
                        }
                    }
                    onRow(row)
                    n++
                }
                else -> {}
            }
        }
    }

    /** The same rules as [insertRow], from a map instead of a JSONObject. */
    private fun insertRowMap(db: Db, table: String, cols: List<String>, row: Map<String, Any?>, fromRupees: Boolean) {
        val present = cols.filter { row.containsKey(it) && row[it] != null }
        if (present.isEmpty()) return
        val sql = "INSERT OR REPLACE INTO " + table + "(" + present.joinToString(",") + ") VALUES(" +
            present.joinToString(",") { "?" } + ")"
        val args = present.map { c ->
            val v = row[c]
            when {
                c in MONEY && v is Number -> Math.round(v.toDouble() * 100.0)
                v is Number -> v
                else -> v.toString()
            }
        }.toTypedArray()
        db.update(sql, *args)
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

    /** True for both encrypted formats: the old single-tag one and the chunked one. */
    fun isEncrypted(data: ByteArray): Boolean =
        data.size > 32 && data[0] == 'P'.code.toByte() && data[1] == 'K'.code.toByte() &&
            data[2] == 'H'.code.toByte() && (data[3] == '1'.code.toByte() || data[3] == '2'.code.toByte())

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
