package com.swamendu.cckhata.data

import com.swamendu.cckhata.domain.BillItem
import com.swamendu.cckhata.domain.InvoiceNumber
import com.swamendu.cckhata.domain.LineProblem
import com.swamendu.cckhata.domain.Paise
import com.swamendu.cckhata.domain.StockEntry
import com.swamendu.cckhata.domain.billLineProblem
import com.swamendu.cckhata.domain.computeBillPaise
import com.swamendu.cckhata.domain.gstrSection
import com.swamendu.cckhata.domain.resolvePlaceOfSupply
import java.io.File

data class Check(
    val group: String,
    val name: String,
    val ok: Boolean,
    val detail: String,
    val fix: String = "",
    val warnOnly: Boolean = false
)

data class HealthReport(val checks: List<Check>) {
    val failed: Int get() = checks.count { !it.ok && !it.warnOnly }
    val warned: Int get() = checks.count { !it.ok && it.warnOnly }
    val passed: Int get() = checks.count { it.ok }
    val healthy: Boolean get() = failed == 0
}

/**
 * Everything this install can check about itself, before anybody logs in.
 *
 * A shop that cannot open the app is not going to read a stack trace. Each check says what it
 * tested, what it found, and what to do about it in words a shopkeeper can act on.
 */
object HealthCheck {

    private val EXPECTED_TABLES = listOf(
        "branches", "people", "bills", "customers", "units", "grn", "grn_lines", "schemes",
        "scheme_claims", "finance", "trade_ins", "audits", "audit_lines", "users", "skus",
        "models", "brands", "categories", "distributors", "vendors", "ledger", "expenses",
        "change_log", "meta"
    )

    fun run(db: Db, dbPath: String, version: String, stage: String): HealthReport {
        val out = mutableListOf<Check>()

        fun check(group: String, name: String, fix: String = "", warnOnly: Boolean = false, body: () -> Pair<Boolean, String>) {
            val r = try { body() } catch (e: Exception) {
                false to ("threw " + (e::class.simpleName ?: "an error") + ": " + (e.message ?: ""))
            }
            out.add(Check(group, name, r.first, r.second, if (r.first) "" else fix, warnOnly))
        }

        // ---- the database itself
        check("Database", "The database opens and answers", "The file may be locked by another copy of the app. Close every other window and try again.") {
            val n = db.query("SELECT COUNT(*) AS n FROM meta").firstOrNull()?.get("n")
            (n != null) to "answered a query on meta"
        }
        check("Database", "SQLite integrity check", "Restore from your last backup. Do not keep billing on this file.") {
            val r = db.query("PRAGMA integrity_check").firstOrNull()?.values?.firstOrNull()?.toString() ?: ""
            (r.equals("ok", true)) to ("integrity_check = " + r)
        }
        check("Database", "Every expected table exists", "The database was made by an older build. Open Settings and save once, or restore a backup.") {
            val have = db.query("SELECT name FROM sqlite_master WHERE type='table'").mapNotNull { it["name"] as? String }.toSet()
            val missing = EXPECTED_TABLES.filter { it !in have }
            missing.isEmpty() to (if (missing.isEmpty()) EXPECTED_TABLES.size.toString() + " tables present" else "missing: " + missing.joinToString(", "))
        }
        check("Database", "The file is on disk", "The path does not exist yet - a brand new install is fine.", warnOnly = true) {
            val f = File(dbPath)
            (f.exists() && f.length() > 0) to (dbPath + "  (" + (f.length() / 1024) + " KB)")
        }

        // ---- money
        check("Money", "Rupees become paise exactly", "This is a code fault. Do not bill on this build - report it.") {
            val p = Paise.of(120497.0)
            (p.value == 12_049_700L) to ("Rs 1,20,497 -> " + p.value + " paise")
        }
        check("Money", "GST is split from the inclusive price exactly", "This is a code fault. Do not bill on this build - report it.") {
            val t = computeBillPaise(listOf(BillItem(qty = 1.0, rate = 1180.0, taxRate = 18.0)),
                cashRupees = 1180.0, sellerState = "21", buyerState = "21")
            val ok = t.taxable.value == 100_000L && t.tax.value == 18_000L && t.grand.value == 118_000L
            ok to ("taxable " + t.taxable.value + ", tax " + t.tax.value + ", grand " + t.grand.value + " paise")
        }
        check("Money", "CGST plus SGST equals the tax", "This is a code fault. Do not bill on this build - report it.") {
            val t = computeBillPaise(listOf(BillItem(qty = 2.0, rate = 590.0, taxRate = 18.0)),
                cashRupees = 1180.0, sellerState = "21", buyerState = "21")
            (t.cgst.value + t.sgst.value == t.tax.value) to ("CGST " + t.cgst.value + " + SGST " + t.sgst.value + " = " + t.tax.value)
        }
        check("Money", "An inter-state sale charges IGST only", "This is a code fault. Do not bill on this build - report it.") {
            val t = computeBillPaise(listOf(BillItem(qty = 1.0, rate = 1180.0, taxRate = 18.0)),
                cashRupees = 1180.0, sellerState = "21", buyerState = "19")
            (t.igst.value > 0 && t.cgst.value == 0L && t.sgst.value == 0L) to ("IGST " + t.igst.value + ", CGST " + t.cgst.value)
        }

        // ---- invoice numbering
        check("Invoice numbering", "A number is 16 characters or fewer", "This is a code fault. Do not bill on this build - report it.") {
            val n = InvoiceNumber.format("S01", "2627", 1)
            (n.length <= InvoiceNumber.MAX_CHARS) to (n + "  (" + n.length + " characters)")
        }
        // The database settings decide whether a power cut costs the shop a bill. Report them,
        // and fail if the two that matter have drifted.
        check("Database", "The book is durable and concurrent",
            "The database settings are not what this build expects. Do not bill until it is fixed.") {
            val st = db.settings()
            val wal = st["journal_mode"]?.lowercase() == "wal"
            val full = st["synchronous"] == "2" || st["synchronous"]?.lowercase() == "full"
            (wal && full) to ("journal " + st["journal_mode"] + ", sync " + st["synchronous"] +
                ", cache " + st["cache_size"] + " KiB, temp " + st["temp_store"])
        }

        check("Invoice numbering", "A seventeen-character number is refused", "This is a code fault. Do not bill on this build - report it.") {
            val bad = "S01/2627/00000001"   // 3+1+4+1+8 = 17 characters
            (!InvoiceNumber.isValid(bad)) to (bad + "  (" + bad.length + " characters, refused)")
        }
        // The serial restarts every April, so the counter can only be compared with the bills of
        // the SAME outlet and the SAME financial year. Comparing it with the largest serial in the
        // whole book raised a false alarm every time the current year was smaller than the best
        // year - which is most shops, most years.
        check("Invoice numbering", "The next number is beyond every number used this year",
            "The series has been disturbed. Check the bills list before issuing another invoice.") {
            val branch = com.swamendu.cckhata.data.Branches.active(db)?.code ?: "S01"
            val fy = com.swamendu.cckhata.data.FiscalYear.current()
            val row = db.query(
                """SELECT IFNULL(MAX(CAST(SUBSTR(inv, LENGTH(inv) - 4) AS INTEGER)),0) AS m
                   FROM bills
                   WHERE SUBSTR(inv, 1, LENGTH(?)) = ? AND SUBSTR(inv, LENGTH(?) + 2, 4) = ?""",
                branch, branch, branch, fy
            ).firstOrNull()
            val maxUsed = (row?.get("m") as? Number)?.toLong() ?: 0L
            val next = (db.query("SELECT nextSerial FROM branches WHERE code = ?", branch)
                .firstOrNull()?.get("nextSerial") as? Number)?.toLong() ?: 1L
            (next > maxUsed) to ("this year: last used " + maxUsed + ", next " + next)
        }

        // the rule the check above is trying to protect, asked directly
        check("Invoice numbering", "No two bills share a number",
            "Two bills with one number is a filing fault. Report it before issuing another invoice.") {
            val dup = db.query(
                "SELECT inv, COUNT(*) AS n FROM bills GROUP BY inv HAVING n > 1 LIMIT 1"
            ).firstOrNull()
            (dup == null) to (dup?.let { "duplicate " + it["inv"] } ?: "every number appears once")
        }

        // ---- GST classification
        check("GST", "B2B, B2C large and B2C small classify correctly", "This is a code fault. Do not bill on this build - report it.") {
            val b2b = gstrSection("21ABCDE1234F1Z5", 1000.0, false, System.currentTimeMillis()) == "B2B"
            val large = gstrSection("", 300000.0, true, System.currentTimeMillis()) == "B2C large"
            val small = gstrSection("", 300000.0, false, System.currentTimeMillis()) == "B2C small"
            (b2b && large && small) to ("B2B, B2C large at Rs 3,00,000 inter-state, B2C small otherwise")
        }

        // ---- the pincode directory
        check("Data files", "The pincode directory loads", "The install is incomplete. Reinstall the app.") {
            val hit = Pincodes.exact("753003")
            (hit != null && hit.state == "21") to ("753003 -> State " + (hit?.state ?: "?") + " " + (hit?.district ?: ""))
        }
        check("Data files", "The catalogue can be read", "The catalogue table is unreadable. Restore a backup.", warnOnly = true) {
            val n = Master.models(db).size
            (true) to (n.toString() + " models")
        }

        // ---- the stock rule
        check("Stock", "A serialised line with no serial is refused", "This is a code fault - the app could bill goods it never received.") {
            val stock = listOf(StockEntry(model = "A57", imei = "350600000000301", qty = 1.0))
            val problem = billLineProblem(stock, "mobile", "", "A57", 1.0)
            (problem != null) to ("refused with " + (problem ?: LineProblem.SERIAL_NEEDED))
        }

        // ---- the machine
        check("Machine", "There is room on the disk", "Free at least 500 MB before billing - a full disk can corrupt the database.") {
            val free = try { File(dbPath).absoluteFile.parentFile?.usableSpace ?: 0L } catch (e: Exception) { 0L }
            (free > 500L * 1024 * 1024) to (String.format(java.util.Locale.ENGLISH, "%.1f GB free", free / 1_073_741_824.0))
        }
        check("Machine", "The clock has not been rolled back", "The system date is earlier than your newest bill. Set the clock right, or the financial year and every GST return will be wrong.") {
            val newest = (db.query("SELECT IFNULL(MAX(ms),0) AS m FROM bills").firstOrNull()?.get("m") as? Number)?.toLong() ?: 0L
            val now = System.currentTimeMillis()
            (newest == 0L || now >= newest - 86_400_000L) to (
                if (newest == 0L) "no bills yet" else "newest bill " + java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale.ENGLISH).format(java.util.Date(newest))
            )
        }

        // ---- configuration
        check("Setup", "The shop has been set up", "Open the app and complete the setup screen: shop name, GSTIN and invoice prefix.", warnOnly = true) {
            val s = ShopSettings.load(db)
            (s != null && s.name.isNotBlank() && s.gstin.isNotBlank()) to
                (if (s == null) "no shop yet" else s.name + ", GSTIN " + s.gstin.ifBlank { "not set" })
        }
        check("Setup", "This build knows its own version", "The build was packaged without its version. Report it.", warnOnly = true) {
            (version.isNotBlank() && stage.isNotBlank()) to (version + "  " + stage)
        }

        return HealthReport(out)
    }

    /** The same checks, phrased for the startup self-test that runs without a database. */
    fun runRulesOnly(): HealthReport {
        val out = mutableListOf<Check>()
        fun c(g: String, n: String, body: () -> Pair<Boolean, String>) {
            val r = try { body() } catch (e: Exception) { false to ("threw " + (e.message ?: "")) }
            out.add(Check(g, n, r.first, r.second))
        }
        c("Money", "Rupees become paise exactly") { (Paise.of(1.0).value == 100L) to "Rs 1 = 100 paise" }
        c("Invoice numbering", "A number is 16 characters or fewer") {
            val n = InvoiceNumber.format("S01", "2627", 1); (n.length <= 16) to n
        }
        c("GST", "B2B classifies correctly") { (gstrSection("21ABCDE1234F1Z5", 1.0, false, System.currentTimeMillis()) == "B2B") to "B2B" }
        c("Data files", "The pincode directory loads") {
            val h = Pincodes.exact("753003"); (h?.state == "21") to ("753003 -> " + (h?.state ?: "?"))
        }
        c("Place of supply", "A GSTIN decides the State first") {
            val p = resolvePlaceOfSupply("700001", "21ABCDE1234F1Z5", "", "21", Pincodes)
            (p.state == "21" && p.source == "gstin") to ("State " + p.state + " from the GSTIN")
        }
        return HealthReport(out)
    }
}
