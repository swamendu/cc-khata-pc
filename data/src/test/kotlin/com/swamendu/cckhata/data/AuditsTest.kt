package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test

/**
 * A rep certifies his own brand's shelf and nothing else.
 *
 * The case that matters: a Samsung rep scanning a Vivo handset. He may quote it - quoting promises
 * nothing - but he has no standing to certify it is on the shelf, and an audit that accepted it
 * would be a false statement with his name under it.
 */
class AuditsTest {

    private val root: File = File.createTempFile("cckhata-audit", "").also { it.delete(); it.mkdirs() }
    private var n = 0
    private val findings = StringBuilder()

    @AfterTest fun cleanUp() {
        if (findings.isNotEmpty()) {
            File("build/data-failures.txt").apply { parentFile?.mkdirs() }.appendText(findings.toString())
        }
        root.deleteRecursively()
    }

    private fun fail(what: String, detail: String) { findings.append("  - " + what + ": " + detail + "\n") }

    private fun open(): Db {
        n++
        val db = Db.open(File(root, "shop$n.db").absolutePath)
        Schema.create(db); Schema.migrateToPaise(db)
        db.update("INSERT INTO branches(code,name,state,series,nextSerial,gstin) VALUES('S01','Mobile Mania','21','S01',1,'21ATOHY8756F1ZI')")
        db.update("INSERT INTO people(name, role, branch, phone, active, brand) VALUES('Rehan','Sales rep','S01','9000000001',1,'SAMSUNG')")
        db.update("INSERT INTO people(name, role, branch, phone, active, brand) VALUES('Ramesh','Manager','S01','9000000002',1,'')")
        db.update("INSERT INTO people(name, role, branch, phone, active, brand) VALUES('Sunita','Sales rep','S01','9000000003',1,'VIVO')")
        // a model belongs to a category, and the database enforces that
        Master.addCategory(db, "mobile")
        Master.addModel(db, "SAMSUNG", "mobile", "GALAXY A57", hsn = "85171300")
        Master.addModel(db, "VIVO", "mobile", "V27", hsn = "85171300")
        Purchase.receive(db, GrnDraft(distributor = "Mobiworld", invoiceNo = "G1", branch = "S01",
            date = "01/06/2026", lines = listOf(
                GrnLine(model = "GALAXY A57", qty = 1.0, costRupees = 18000.0, hsn = "85171300", serials = "111111111111111"),
                GrnLine(model = "V27", qty = 1.0, costRupees = 18000.0, hsn = "85171300", serials = "222222222222222")
            )))
        return db
    }

    @Test fun aRepWhoIsNotAssignedABrandCannotAudit() {
        val db = open()
        try {
            var refused = false
            try { BrandAudit.start(db, "S01", "Ramesh", 1_780_000_000_000L) } catch (e: Exception) { refused = true }
            if (!refused) fail("a manager with no brand started an audit", "")
        } finally { db.close() }
    }

    @Test fun theRepFindsHisOwnBrand() {
        val db = open()
        try {
            val id = BrandAudit.start(db, "S01", "Rehan", 1_780_000_000_000L)
            val r = BrandAudit.scan(db, id, "111111111111111", 1_780_000_000_001L)
            if (!r.ok) fail("a Samsung rep could not audit a Samsung handset", r.text)
            if (BrandAudit.summary(db, id) != (1 to 0)) fail("the count is wrong", BrandAudit.summary(db, id).toString())
        } finally { db.close() }
    }

    @Test fun aSamsungRepCannotCertifyAVivo() {
        val db = open()
        try {
            val id = BrandAudit.start(db, "S01", "Rehan", 1_780_000_000_000L)
            val r = BrandAudit.scan(db, id, "222222222222222", 1_780_000_000_001L)
            if (r.ok) fail("a Samsung rep certified a Vivo handset", r.text)
            if (!r.text.contains("VIVO")) fail("the refusal did not name the brand", r.text)
            if (!r.text.contains("SAMSUNG")) fail("the refusal did not say which brand he audits", r.text)
            val (found, refused) = BrandAudit.summary(db, id)
            if (found != 0) fail("a refused scan was counted as found", found.toString())
            if (refused != 1) fail("the refusal was not recorded", refused.toString())
        } finally { db.close() }
    }

    @Test fun theSameSerialTwiceIsRefused() {
        val db = open()
        try {
            val id = BrandAudit.start(db, "S01", "Rehan", 1_780_000_000_000L)
            BrandAudit.scan(db, id, "111111111111111", 1L)
            val again = BrandAudit.scan(db, id, "111111111111111", 2L)
            if (again.ok) fail("the same serial was counted twice", again.text)
        } finally { db.close() }
    }

    @Test fun aSerialThatIsNotOnTheShelfIsRefused() {
        val db = open()
        try {
            val id = BrandAudit.start(db, "S01", "Rehan", 1_780_000_000_000L)
            val r = BrandAudit.scan(db, id, "999999999999999", 1L)
            if (r.ok) fail("a serial that does not exist was accepted", r.text)
        } finally { db.close() }
    }

    @Test fun aRepCannotVerifyHisOwnAudit() {
        val db = open()
        try {
            val id = BrandAudit.start(db, "S01", "Rehan", 1_780_000_000_000L)
            val why = BrandAudit.verify(db, id, "Rehan", true, "ok", 2L)
            if (why == null) fail("a rep verified his own audit", "")
        } finally { db.close() }
    }

    @Test fun aManagerVerifiesAndTheAuditCloses() {
        val db = open()
        try {
            val id = BrandAudit.start(db, "S01", "Rehan", 1_780_000_000_000L)
            BrandAudit.scan(db, id, "111111111111111", 1L)
            val why = BrandAudit.verify(db, id, "Ramesh", true, "counted", 2L)
            if (why != null) fail("a manager could not verify", why)
            if (BrandAudit.stateOf(db, id) != BrandAudit.VERIFIED) fail("the audit did not close", BrandAudit.stateOf(db, id) ?: "?")
            val after = BrandAudit.scan(db, id, "111111111111111", 3L)
            if (after.ok) fail("a closed audit still accepted a scan", after.text)
        } finally { db.close() }
    }

    @Test fun aNonManagerCannotVerify() {
        val db = open()
        try {
            val id = BrandAudit.start(db, "S01", "Rehan", 1_780_000_000_000L)
            val why = BrandAudit.verify(db, id, "Sunita", true, "ok", 2L)
            if (why == null) fail("another rep verified an audit", "")
        } finally { db.close() }
    }

    @Test fun theShelfCountIsPerBrand() {
        val db = open()
        try {
            val samsung = BrandAudit.expected(db, "S01", "SAMSUNG")
            val vivo = BrandAudit.expected(db, "S01", "VIVO")
            if (samsung != 1) fail("the Samsung shelf count is wrong", samsung.toString())
            if (vivo != 1) fail("the Vivo shelf count is wrong", vivo.toString())
        } finally { db.close() }
    }

    @Test fun anAbandonedAuditIsClosedWithAReason() {
        val db = open()
        try {
            val id = BrandAudit.start(db, "S01", "Rehan", 1_780_000_000_000L)
            val why = BrandAudit.close(db, id, "Ramesh", "rep went home at 8", 2L)
            if (why != null) fail("a manager could not close an audit", why)
            if (BrandAudit.stateOf(db, id) != BrandAudit.ABANDONED) {
                fail("the audit was not marked abandoned", BrandAudit.stateOf(db, id))
            }
            val after = BrandAudit.scan(db, id, "111111111111111", 3L)
            if (after.ok) fail("a closed audit still accepted a scan", after.text)
        } finally { db.close() }
    }

    @Test fun closingNeedsAReason() {
        val db = open()
        try {
            val id = BrandAudit.start(db, "S01", "Rehan", 1_780_000_000_000L)
            val why = BrandAudit.close(db, id, "Ramesh", "   ", 2L)
            if (why == null) fail("an audit was closed with no reason", "")
        } finally { db.close() }
    }

    @Test fun aRepCannotCloseHisOwnAudit() {
        val db = open()
        try {
            val id = BrandAudit.start(db, "S01", "Rehan", 1_780_000_000_000L)
            val why = BrandAudit.close(db, id, "Rehan", "nothing here", 2L)
            if (why == null) fail("a rep closed his own audit", "")
        } finally { db.close() }
    }

    @Test fun theVarianceCountsWhatIsMissing() {
        val db = open()
        try {
            val id = BrandAudit.start(db, "S01", "Rehan", 1_780_000_000_000L)
            BrandAudit.scan(db, id, "111111111111111", 1L)
            val v = BrandAudit.variance(db, id)
            // one Samsung handset on the shelf, one found, nothing missing
            if (v.expected != 1) fail("the shelf count is wrong", v.expected.toString())
            if (v.found != 1) fail("the found count is wrong", v.found.toString())
            if (v.missing != 0) fail("a complete count shows a gap", v.missing.toString())
        } finally { db.close() }
    }

    @Test fun theFiguresAreWrittenOntoTheAuditWhenItCloses() {
        val db = open()
        try {
            val id = BrandAudit.start(db, "S01", "Rehan", 1_780_000_000_000L)
            BrandAudit.verify(db, id, "Ramesh", true, "counted", 2L)
            val note = db.query("SELECT IFNULL(note,'') AS n FROM audits WHERE id = ?", id)
                .firstOrNull()?.get("n") as? String ?: ""
            // the shelf changes tomorrow; the figures at signing must not
            if (!note.contains("shelf 1")) fail("the figures were not written onto the audit", note)
            if (!note.contains("found 0")) fail("the found count was not written", note)
        } finally { db.close() }
    }
}
