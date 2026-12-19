package com.swamendu.cckhata.pc

import com.swamendu.cckhata.data.*
import com.swamendu.cckhata.domain.Gstin
import com.swamendu.cckhata.domain.Role
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test

/**
 * A wide, fast sweep of the details that are easy to get wrong and expensive to get wrong.
 *
 * Every probe writes a sentence, so a failure says what the shop would have seen rather than a line
 * number. Nothing here is slow: no scale run, no screenshots, so the whole sweep can run inside the
 * CI step's time.
 */
class DeepProbeTest {

    private val root: File = File.createTempFile("cckhata-deep", "").also { it.delete(); it.mkdirs() }
    private var n = 0
    private val findings = StringBuilder()

    @AfterTest fun report() {
        if (findings.isNotEmpty()) {
            File("build/cosmetic-failures.txt").apply { parentFile?.mkdirs() }.appendText(findings.toString())
            File("build/data-failures.txt").apply { parentFile?.mkdirs() }.appendText(findings.toString())
        }
        root.deleteRecursively()
    }

    private fun fail(what: String, detail: String) { findings.append("  - " + what + ": " + detail + "\n") }

    private fun shop() = Shop(
        code = "S01", name = "Mobile Mania", address = "College Square",
        address2 = "Station Road, Cuttack", landmark = "Infront of Ravenshaw University",
        pincode = "753003", phone = "9776172542", email = "mobilemaniashop11@gmail.com",
        gstin = "21ATOHY8756F1ZI", state = "21", upi = "mobilemania@upi",
        bank = "PUNJAB NATIONAL BANK", ifsc = "PUNB0024420",
        jurisdiction = "CUTTACK", defaultTax = 18.0, invoicePrefix = "S01"
    )

    private fun open(): Db {
        n++
        val db = Db.open(File(root, "shop$n.db").absolutePath)
        Schema.create(db); Schema.migrateToPaise(db)
        db.update("INSERT INTO branches(code,name,address,pincode,gstin,phone,state,series,nextSerial,invCode,serialMonth) " +
                  "VALUES('S01','Mobile Mania','College Square','753003','21ATOHY8756F1ZI','9776172542','21','S01',1,'S01','')")
        ShopSettings.save(db, shop(), who = "Ramesh")
        db.update("INSERT INTO people(name, role, branch, phone, active, brand) VALUES('Ramesh','Owner','S01','9000000001',1,'')")
        Users.create(db, "Rehan", "1234", Role.CASHIER, brand = "SAMSUNG", who = "Ramesh")
        Users.create(db, "Ramesh", "1234", Role.OWNER, who = "Ramesh")
        Master.addCategory(db, "mobile")
        Master.addModel(db, "SAMSUNG", "mobile", "GALAXY A57", hsn = "85171300")
        Master.addModel(db, "VIVO", "mobile", "V27", hsn = "85171300")
        Purchase.receive(db, GrnDraft(distributor = "Mobiworld", invoiceNo = "G1", branch = "S01",
            date = "01/06/2026", lines = listOf(
                GrnLine(model = "GALAXY A57", qty = 2.0, costRupees = 18000.0, hsn = "85171300",
                    serials = "111111111111111\n111111111111112"),
                GrnLine(model = "V27", qty = 1.0, costRupees = 17000.0, hsn = "85171300", serials = "222222222222222")
            )))
        return db
    }

    private fun bill(db: Db, inv: String = "111111111111111") = Billing.saveBill(db, "S01", NewBill(
        buyerName = "Sandhyarani Samal", buyerPhone = "9776124931", buyerState = "21",
        buyerAddr1 = "Kumarpada", cash = 21999.0, salesman = "Rehan Khan (Samsung rep)",
        lines = listOf(NewBillLine(model = "GALAXY A57", qty = 1.0, rate = 21999.0, cost = 18000.0,
            serial = inv, brand = "SAMSUNG", hsn = "85171300", gstRate = 18.0))
    ), 1_780_000_000_000L)

    // ---------- the paper ----------

    @Test fun p01_theA4FrameMatchesThePhoneInvoice() {
        val db = open()
        try {
            val b = bill(db)
            val d = BillView.byInv(db, b.inv) ?: run { fail("the bill was not written", b.inv); return }
            val html = InvoiceA4.render(d, shop())
            if (!html.contains("margin: 7mm 7mm 7mm 7mm")) fail("A4 margins are not 7mm", "the phone's are")
            if (!html.contains("min-height: 283mm")) fail("the A4 frame does not reach the paper's edge", "")
            if (!html.contains("width: 196mm")) fail("the A4 sheet is not 196mm", "")
        } finally { db.close() }
    }

    @Test fun p02_aQuotationNeverPrintsAsATaxInvoice() {
        val db = open()
        try {
            val q = Billing.saveBill(db, "S01", NewBill(quote = true, buyerName = "Walk-in",
                buyerState = "21", lines = listOf(NewBillLine(model = "GALAXY A57", qty = 1.0,
                    rate = 21999.0, cost = 18000.0, serial = "111111111111111", brand = "SAMSUNG",
                    hsn = "85171300", gstRate = 18.0))))
            val d = BillView.byInv(db, q.inv) ?: run { fail("the quotation was not written", ""); return }
            val html = InvoiceA4.render(d, shop())
            if (!html.contains("QUOTATION")) fail("a quotation printed without the word QUOTATION", "")
            if (html.contains("TAX INVOICE")) fail("a quotation printed as a TAX INVOICE", "")
        } finally { db.close() }
    }

    @Test fun p03_theGeneratedLineIsInTheBodyNotTheMargin() {
        val db = open()
        try {
            val b = bill(db)
            val d = BillView.byInv(db, b.inv) ?: run { fail("the bill was not written", ""); return }
            val html = InvoiceA4.render(d, shop())
            // a page-margin box is invisible in Firefox; it must be inside the sheet
            if (!html.contains("class=\"genline\"")) fail("the generated line is still a margin box", "")
            if (html.contains("@bottom-center")) fail("a margin box still carries the generated line", "")
        } finally { db.close() }
    }

    @Test fun p04_theRepIsPrintedAndAnAbsentOnePrintsNothing() {
        val db = open()
        try {
            val b = bill(db)
            val d = BillView.byInv(db, b.inv) ?: run { fail("the bill was not written", ""); return }
            if (!InvoiceA4.render(d, shop()).contains("Served by: <b>Rehan Khan (Samsung rep)</b>")) {
                fail("the rep is not printed on the bill", d.salesman)
            }
            val plain = d.copy(salesman = "")
            if (InvoiceA4.render(plain, shop()).contains("Served by:")) {
                fail("an empty rep printed an empty Served by", "")
            }
        } finally { db.close() }
    }

    @Test fun p05_theModernTemplateIsActuallyDifferent() {
        val db = open()
        try {
            val b = bill(db)
            val d = BillView.byInv(db, b.inv) ?: run { fail("the bill was not written", ""); return }
            val standard = InvoiceA4.render(d, shop())
            val modern = InvoiceA4.render(d, shop(), modern = true)
            if (standard == modern) fail("the modern template renders identically to the standard", "")
            if (!modern.contains("#4A3B8C")) fail("the modern template has no accent", "")
        } finally { db.close() }
    }

    // ---------- the audit ----------

    @Test fun p10_aSamsungRepIsRefusedAVivo() {
        val db = open()
        try {
            val id = BrandAudit.start(db, "S01", "Rehan", 1L)
            val r = BrandAudit.scan(db, id, "222222222222222", 2L)
            if (r.ok) fail("a Samsung rep certified a Vivo", r.text)
            if (!r.text.contains("VIVO") || !r.text.contains("SAMSUNG")) {
                fail("the refusal does not name both brands", r.text)
            }
        } finally { db.close() }
    }

    @Test fun p11_theVarianceIsTheDifference() {
        val db = open()
        try {
            val id = BrandAudit.start(db, "S01", "Rehan", 1L)
            BrandAudit.scan(db, id, "111111111111111", 2L)
            val v = BrandAudit.variance(db, id)
            if (v.expected != 2) fail("two Samsung handsets on the shelf, not " + v.expected, "")
            if (v.found != 1) fail("one found, not " + v.found, "")
            if (v.missing != 1) fail("one missing, not " + v.missing, "")
        } finally { db.close() }
    }

    @Test fun p12_closingWritesTheFiguresIntoTheRecord() {
        val db = open()
        try {
            val id = BrandAudit.start(db, "S01", "Rehan", 1L)
            BrandAudit.close(db, id, "Ramesh", "rep went home", 2L)
            val note = db.query("SELECT IFNULL(note,'') AS n FROM audits WHERE id = ?", id)
                .firstOrNull()?.get("n") as? String ?: ""
            if (!note.contains("shelf 2")) fail("the shelf count is not in the record", note)
            if (!note.contains("rep went home")) fail("the reason is not in the record", note)
        } finally { db.close() }
    }

    @Test fun p13_aClosedAuditRefusesScans() {
        val db = open()
        try {
            val id = BrandAudit.start(db, "S01", "Rehan", 1L)
            BrandAudit.verify(db, id, "Ramesh", true, "ok", 2L)
            if (BrandAudit.scan(db, id, "111111111111111", 3L).ok) fail("a closed audit took a scan", "")
        } finally { db.close() }
    }

    // ---------- people and the trail ----------

    @Test fun p20_everyPeopleChangeIsRecorded() {
        val db = open()
        try {
            val id = Users.create(db, "Sunita", "1234", Role.CASHIER, brand = "VIVO", who = "Ramesh")
            Users.setBrand(db, id, "SAMSUNG", "Ramesh")
            val why = Users.setRole(db, id, Role.MANAGER, "Ramesh")
            if (why != null) fail("the role could not be changed", why)
            val stored = db.query("SELECT IFNULL(role,'') AS r FROM users WHERE id = ?", id)
                .firstOrNull()?.get("r") as? String ?: ""
            if (stored != Role.MANAGER.name) fail("the role was not stored", stored)
            Users.deactivate(db, id, "Ramesh")
            val actions = ShopSettings.changes(db, 50).map { it.action }.toSet()
            for (a in listOf("person.add", "person.brand", "person.role", "person.left")) {
                if (a !in actions) fail("the change log has no " + a, actions.toString())
            }
        } finally { db.close() }
    }

    @Test fun p21_aRepsBrandComesFromWherePeopleAreKept() {
        val db = open()
        try {
            val b = BrandAudit.brandOf(db, "Rehan")
            if (b != "SAMSUNG") fail("the brand is not read from the people table the screen writes", b)
        } finally { db.close() }
    }

    @Test fun p22_theBackupCarriesEveryLogin() {
        val db = open()
        try {
            val cols = Backup.TABLES["users"]
            if (cols == null) { fail("the backup does not carry users at all", ""); return }
            for (c in listOf("name", "role", "salt", "hash", "active", "brand", "phone")) {
                if (c !in cols) fail("the backup drops users." + c, cols.toString())
            }
        } finally { db.close() }
    }

    // ---------- money and numbers ----------

    @Test fun p30_thePartsAddUpToTheTotal() {
        val db = open()
        try {
            val b = bill(db)
            val d = BillView.byInv(db, b.inv) ?: run { fail("the bill was not written", ""); return }
            val parts = d.taxablePaise + d.cgstPaise + d.sgstPaise + d.igstPaise
            val gap = d.totalPaise - parts
            if (gap != 0L && gap != 1L) fail("the parts do not add to the total", "gap " + gap + " paise")
        } finally { db.close() }
    }

    @Test fun p31_theInvoiceNumberIsFourteenCharacters() {
        val db = open()
        try {
            val b = bill(db)
            if (b.inv.length != 14) fail("the invoice number is not 14 characters", b.inv)
            if (b.inv.length >= 16) fail("the invoice number would breach a 16-character limit", b.inv)
        } finally { db.close() }
    }

    @Test fun p32_theGstinCheckDigitIsEnforced() {
        if (!Gstin.isValid("21ATOHY8756F1ZI")) fail("a valid GSTIN was refused", "21ATOHY8756F1ZI")
        if (Gstin.isValid("21ATOHY8756F1Z5")) fail("a wrong check digit was accepted", "21ATOHY8756F1Z5")
    }

    // ---------- diagnostics ----------

    @Test fun p40_theTrailKeepsTheNewestAndIsCapped() {
        val db = open()
        try {
            Diag.install(root)
            for (i in 1..450) Diag.note("probe", "event " + i)
            val recent = Diag.recent(5)
            if (recent.size != 5) fail("the trail did not return five", recent.size.toString())
            if (!recent.first().text.contains("450")) fail("the newest event is not first", recent.first().text)
            if (Diag.count() > 400) fail("the trail is not capped", Diag.count().toString())
        } finally { db.close() }
    }

    @Test fun p41_theExportCarriesBothHalves() {
        val db = open()
        try {
            Diag.install(root)
            Diag.note("probe", "one event")
            val out = File(root, "export.txt")
            Diag.export(out, "1.0.0", "PROBE", "person.brand  Rehan: SAMSUNG -> VIVO\n")
            val text = out.readText()
            if (!text.contains("one event")) fail("the export lost the events", "")
            if (!text.contains("what was changed")) fail("the export lost the change log", "")
        } finally { db.close() }
    }
}
