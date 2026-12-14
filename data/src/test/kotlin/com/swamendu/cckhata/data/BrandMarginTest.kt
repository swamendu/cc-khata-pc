package com.swamendu.cckhata.data

import java.io.File
import kotlin.math.abs
import kotlin.test.AfterTest
import kotlin.test.Test

/**
 * The by-brand rows must add up to the company total.
 *
 * This is the invariant the audit found broken: Samsung was 100% of sales, so its net margin had to
 * equal the company's True Margin, and it did not - it was short by exactly the interest subsidy,
 * counted in paise where the row is in rupees. A brand table that does not add up to the total above
 * it teaches a shopkeeper to distrust every figure on the screen.
 */
class BrandMarginTest {

    private val root: File = File.createTempFile("cckhata-brand", "").also { it.delete(); it.mkdirs() }
    private var n = 0
    private val findings = StringBuilder()

    @AfterTest fun cleanUp() {
        if (findings.isNotEmpty()) {
            File("build/data-failures.txt").apply { parentFile?.mkdirs() }
                .appendText(findings.toString())
        }
        root.deleteRecursively()
    }

    private fun open(): Db {
        n++
        val db = Db.open(File(root, "shop$n.db").absolutePath)
        Schema.create(db); Schema.migrateToPaise(db)
        db.update("INSERT INTO branches(code,name,state,series,nextSerial,gstin) VALUES('S01','M','21','S01',1,'21ABCDE1234F1Z5')")
        Master.addModel(db, "SAMSUNG", "mobile", "GALAXY", hsn = "85171300")
        return db
    }

    private fun fail(what: String, detail: String) { findings.append("  " + what + ": " + detail + "\n") }

    /** A shop that has sold one phone, with a ₹500 subsidy and a scheme that nets to zero. */
    private fun trade(db: Db, subsidyRupees: Double, schemeRupees: Double, dealerRupees: Double): Long {
        Purchase.receive(db, GrnDraft(distributor = "Mobiworld", invoiceNo = "G1", branch = "S01",
            date = "01/06/2026", lines = listOf(GrnLine(model = "GALAXY", qty = 1.0,
                costRupees = 90085.0, hsn = "85171300", serials = "3506000000301"))))
        val t = 1_780_000_000_000L
        Billing.saveBill(db, "S01", NewBill(buyerName = "Ramesh", buyerPhone = "9820000001",
            buyerState = "21", buyerAddr1 = "College Square", cash = 102116.0,
            lines = listOf(NewBillLine(model = "GALAXY", qty = 1.0, rate = 102116.0, cost = 90085.0,
                serial = "3506000000301", hsn = "85171300"))), t)

        if (schemeRupees > 0.0 || dealerRupees > 0.0) {
            db.update("INSERT INTO schemes(name,brand,dealerShare,amount) VALUES('S','SAMSUNG',?,?)",
                Math.round(dealerRupees * 100), Math.round(schemeRupees * 100))
            val sid = (db.query("SELECT id FROM schemes LIMIT 1").first()["id"] as Number).toLong()
            db.update("INSERT INTO scheme_claims(schemeId,billMs,amount,qty) VALUES(?,?,?,1)",
                sid, t, Math.round(schemeRupees * 100))
        }
        if (subsidyRupees > 0.0) {
            db.update("INSERT INTO finance(ms,financed,receivedAmt,status) VALUES(?,?,?,'SETTLED')",
                t, Math.round((90085.0 + subsidyRupees) * 100), Math.round(90085.0 * 100))
        }
        return t
    }

    private fun check(db: Db, from: Long, to: Long, label: String) {
        val m = marginTotals(db, from, to)
        val brands = brandMargins(db, from, to)
        val brandNet = brands.sumOf { it.net }
        val companyNet = m.net
        if (abs(brandNet - companyNet) > 0.02) {
            fail("the brands do not add up to the company total ($label)",
                "brands " + Math.round(brandNet * 100) / 100.0 + " against company " +
                    Math.round(companyNet * 100) / 100.0)
        }
        if (brands.sumOf { it.sales } - m.sales > 0.02) {
            fail("brand sales exceed company sales ($label)", brands.sumOf { it.sales }.toString() + " vs " + m.sales)
        }
    }

    @Test fun theBrandsAddUpToTheCompanyTotal() {
        val db = open()
        try {
            val t = trade(db, subsidyRupees = 500.0, schemeRupees = 2800.0, dealerRupees = 2800.0)
            check(db, t - 1000, t + 1000, "one brand, subsidy 500, scheme nets zero")
        } finally { db.close() }
    }

    @Test fun aSchemeThatDoesNotCancelStillAddsUp() {
        val db = open()
        try {
            // scheme 2,800 and dealer share 0: these two used to cancel, hiding the same unit error
            val t = trade(db, subsidyRupees = 500.0, schemeRupees = 2800.0, dealerRupees = 0.0)
            check(db, t - 1000, t + 1000, "scheme 2,800 against dealer share 0")
        } finally { db.close() }
    }

    @Test fun theSamsungCaseFromTheAudit() {
        val db = open()
        try {
            // the audit's own figures: sales 1,02,116, cost 90,085, subsidy 500, scheme 2,800 each way
            val t = trade(db, subsidyRupees = 500.0, schemeRupees = 2800.0, dealerRupees = 2800.0)
            val m = marginTotals(db, t - 1000, t + 1000)
            val expected = 102116.0 - 90085.0 + 2800.0 - 2800.0 - 500.0
            if (abs(m.net - expected) > 1.0) {
                fail("the company true margin is not the audit's figure", m.net.toString() + " vs " + expected)
            }
            val samsung = brandMargins(db, t - 1000, t + 1000).firstOrNull { it.brand == "SAMSUNG" }
            if (samsung == null) fail("the brand row is missing", "no SAMSUNG row")
            else if (samsung.net < 0) {
                fail("a profitable brand still reads as a loss", "net " + Math.round(samsung.net * 100) / 100.0)
            }
        } finally { db.close() }
    }
}
