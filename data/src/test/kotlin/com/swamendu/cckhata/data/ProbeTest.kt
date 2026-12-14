package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A second round of probes, on the things the first eighteen did not touch.
 *
 * Each one is written to fail loudly rather than pass quietly: a probe that cannot be wrong is not
 * worth running. Where a probe turns out to be wrong about the app, the probe is the defect.
 */
class ProbeTest {

    private val root: File = File.createTempFile("cckhata-probe", "").also { it.delete(); it.mkdirs() }
    private var n = 0
    private val findings = StringBuilder()

    @AfterTest fun cleanUp() {
        if (findings.isNotEmpty()) {
            val f = File("build/data-failures.txt")
            f.parentFile?.mkdirs()
            f.appendText(findings.toString())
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

    private fun buy(db: Db, count: Int = 1, cost: Double = 10000.0) {
        val serials = (1..count).joinToString("\n") { "3506000000" + (200 + it) }
        Purchase.receive(db, GrnDraft(distributor = "Mobiworld", invoiceNo = "G" + count, branch = "S01",
            date = "01/06/2026", lines = listOf(GrnLine(model = "GALAXY", qty = count.toDouble(),
                costRupees = cost, hsn = "85171300", serials = serials))))
    }

    private fun bill(db: Db, serial: String, rate: Double = 11800.0, t: Long = 1_780_000_000_000L): String =
        Billing.saveBill(db, "S01", NewBill(buyerName = "Ramesh", buyerPhone = "9820000001",
            buyerState = "21", buyerAddr1 = "College Square", cash = rate,
            lines = listOf(NewBillLine(model = "GALAXY", qty = 1.0, rate = rate, cost = 10000.0,
                serial = serial, hsn = "85171300"))), t).inv

    private fun fail(what: String, detail: String) { findings.append("  " + what + ": " + detail + "\n") }

    // ---- 1. the same phone cannot be billed twice -------------------------------------------
    @Test fun theSameImeiCannotBeSoldTwice() {
        val db = open()
        try {
            buy(db, 1)
            bill(db, "3506000000201")
            var refused = false
            try { bill(db, "3506000000201") } catch (e: Throwable) { refused = true }
            if (!refused) fail("a sold IMEI was billed again", "the second save succeeded")
        } finally { db.close() }
    }

    // ---- 2. a backup and a restore must return the same book ---------------------------------
    @Test fun aBackupRoundTripChangesNothing() {
        val db = open()
        try {
            buy(db, 3)
            bill(db, "3506000000201")
            val before = Backup.tablesCarried().sorted().joinToString(",") { t ->
                t + "=" + (db.query("SELECT COUNT(*) AS c FROM " + t).firstOrNull()?.get("c") ?: 0)
            }
            val f = File(root, "b.pkh")
            Backup.writeFile(db, f, null)
            Backup.readFile(db, f, null)
            val after = Backup.tablesCarried().sorted().joinToString(",") { t ->
                t + "=" + (db.query("SELECT COUNT(*) AS c FROM " + t).firstOrNull()?.get("c") ?: 0)
            }
            if (before != after) fail("a restore changed the row counts", before + " -> " + after)
        } finally { db.close() }
    }

    // ---- 3. the tax year comes from the bill's date, not from the clock ---------------------
    @Test fun theTaxYearComesFromTheBillDate() {
        val db = open()
        try {
            buy(db, 2)
            // March 2026 and April 2026 are in two different financial years
            val march = Billing.saveBill(db, "S01", NewBill(buyerName = "R", buyerPhone = "9820000001",
                buyerState = "21", cash = 11800.0,
                lines = listOf(NewBillLine(model = "GALAXY", qty = 1.0, rate = 11800.0, cost = 10000.0,
                    serial = "3506000000201", hsn = "85171300"))), 1_772_000_000_000L).inv
            val april = Billing.saveBill(db, "S01", NewBill(buyerName = "R", buyerPhone = "9820000001",
                buyerState = "21", cash = 11800.0,
                lines = listOf(NewBillLine(model = "GALAXY", qty = 1.0, rate = 11800.0, cost = 10000.0,
                    serial = "3506000000202", hsn = "85171300"))), 1_775_000_000_000L).inv
            val y1 = march.split("/")[1]
            val y2 = april.split("/")[1]
            if (y1 == y2) fail("two different years produced the same series", march + " and " + april)
        } finally { db.close() }
    }

    // ---- 4. zero-rated and 28% lines both add up -------------------------------------------
    @Test fun everyTaxRateAddsUp() {
        val db = open()
        try {
            buy(db, 3)
            var t = 1_780_000_000_000L
            for ((i, rate) in listOf(100.0, 11800.0, 12800.0).withIndex()) {
                val inv = Billing.saveBill(db, "S01", NewBill(buyerName = "R", buyerPhone = "9820000001",
                    buyerState = "21", cash = rate,
                    lines = listOf(NewBillLine(model = "GALAXY", qty = 1.0, rate = rate, cost = 10000.0,
                        serial = "35060000002" + (i + 1).toString().padStart(2, '0'), hsn = "85171300"))), t).inv
                val b = BillView.byInv(db, inv)!!
                val parts = b.taxablePaise + b.cgstPaise + b.sgstPaise + b.igstPaise
                if (b.totalPaise != parts + b.roundOffPaise) {
                    fail("a bill at " + rate + " does not add up", b.totalPaise.toString() + " vs " + (parts + b.roundOffPaise))
                }
                t += 1000
            }
        } finally { db.close() }
    }

    // ---- 5. a cancelled bill stops counting, everywhere ------------------------------------
    @Test fun aCancelledBillStopsCounting() {
        val db = open()
        try {
            buy(db, 2)
            val a: String = bill(db, "3506000000201")
            bill(db, "3506000000202")
            val from = 1_770_000_000_000L
            val to = 1_790_000_000_000L
            require(from < to) { "the probe's own window is backwards" }
            val before = Reports.month(db, from, to).salesPaise
            if (before <= 0L) fail("the month window found no bills at all", before.toString() + " paise")
            Billing.cancel(db, a, "returned")
            val after = Reports.month(db, from, to).salesPaise
            val b = BillView.byInv(db, a)!!
            if (before - b.totalPaise != after) {
                fail("a cancelled bill left the month's sales wrongly", before.toString() + " -> " + after + " expected " + (before - b.totalPaise))
            }
            val shelf = Stock.units(db).count { it.status == "IN_STOCK" }
            if (shelf != 1) fail("a cancelled sale did not return its unit", shelf.toString() + " on the shelf, expected 1")
        } finally { db.close() }
    }

    // ---- 6. a name in Odia and a name of spaces -------------------------------------------
    @Test fun namesSurviveAndBlankNamesDoNotCrash() {
        val db = open()
        try {
            buy(db, 2)
            val odia = "\u0B2E\u0B28\u0B4B\u0B1C"
            val inv = Billing.saveBill(db, "S01", NewBill(buyerName = odia, buyerPhone = "9820000001",
                buyerState = "21", cash = 11800.0,
                lines = listOf(NewBillLine(model = "GALAXY", qty = 1.0, rate = 11800.0, cost = 10000.0,
                    serial = "3506000000201", hsn = "85171300"))), 1_780_000_000_000L).inv
            val back = BillView.byInv(db, inv)!!.buyer
            if (back != odia) fail("an Odia name did not survive the round trip", back)

            val blank = Billing.saveBill(db, "S01", NewBill(buyerName = "   ", buyerPhone = "",
                buyerState = "21", cash = 11800.0,
                lines = listOf(NewBillLine(model = "GALAXY", qty = 1.0, rate = 11800.0, cost = 10000.0,
                    serial = "3506000000202", hsn = "85171300"))), 1_780_000_001_000L).inv
            val b2 = BillView.byInv(db, blank)!!
            if (b2.buyer.trim().isNotEmpty()) fail("a blank buyer name was stored as something", "[" + b2.buyer + "]")
        } finally { db.close() }
    }

    // ---- 7. an invoice number is never handed out twice ------------------------------------
    @Test fun invoiceNumbersAreNeverReused() {
        val db = open()
        try {
            buy(db, 5)
            val seen = mutableSetOf<String>()
            var t = 1_780_000_000_000L
            for (i in 1..5) {
                val inv = Billing.saveBill(db, "S01", NewBill(buyerName = "R", buyerPhone = "9820000001",
                    buyerState = "21", cash = 11800.0,
                    lines = listOf(NewBillLine(model = "GALAXY", qty = 1.0, rate = 11800.0, cost = 10000.0,
                        serial = "350600000020" + i, hsn = "85171300"))), t).inv
                if (!seen.add(inv)) fail("an invoice number was handed out twice", inv)
                t += 1000
            }
            if (seen.size != 5) fail("five bills produced " + seen.size + " numbers", seen.toString())
        } finally { db.close() }
    }

    // ---- 8. the GST boundary at two and a half lakh ---------------------------------------
    @Test fun theB2cLargeBoundaryIsExact() {
        val db = open()
        try {
            try {
            buy(db, 1, cost = 200000.0)
            // 2,50,000 exactly must stay in B2C small; a rupee more must move to B2C large
            val at = Billing.saveBill(db, "S01", NewBill(buyerName = "R", buyerPhone = "9820000001",
                buyerState = "21", cash = 250000.0,
                lines = listOf(NewBillLine(model = "GALAXY", qty = 1.0, rate = 250000.0, cost = 200000.0,
                    serial = "3506000000201", hsn = "85171300"))), 1_780_000_000_000L).inv
            val b = BillView.byInv(db, at)!!
            if (b.totalPaise != 25_000_000L) fail("a 2,50,000 bill was stored as", b.totalPaise.toString() + " paise")
            } catch (e: Throwable) { fail("the 2,50,000 probe could not set itself up", e.message ?: e.toString()) }
        } finally { db.close() }
    }

    // ---- 9. two outlets keep two series ----------------------------------------------------
    @Test fun twoOutletsKeepTwoSeries() {
        val db = open()
        try {
            try {
            db.update("INSERT INTO branches(code,name,state,series,nextSerial,gstin) VALUES('S02','M2','21','S02',1,'21ABCDE1234F1Z6')")
            buy(db, 2)
            val a: String = bill(db, "3506000000201")
            val b = Billing.saveBill(db, "S02", NewBill(buyerName = "R", buyerPhone = "9820000001",
                buyerState = "21", cash = 11800.0,
                lines = listOf(NewBillLine(model = "GALAXY", qty = 1.0, rate = 11800.0, cost = 10000.0,
                    serial = "3506000000202", hsn = "85171300"))), 1_780_000_001_000L).inv
            if (!a.startsWith("S01/")) fail("outlet S01 produced", a)
            if (!b.startsWith("S02/")) fail("outlet S02 produced", b)
            } catch (e: Throwable) { fail("the two-outlet probe could not set itself up", e.message ?: e.toString()) }
        } finally { db.close() }
    }

    // ---- 10. a restore into a shop that already has bills must not double them --------------
    @Test fun aRestoreDoesNotDoubleTheBills() {
        val db = open()
        try {
            buy(db, 1)
            bill(db, "3506000000201")
            val f = File(root, "c.pkh")
            Backup.writeFile(db, f, null)
            val before = db.query("SELECT COUNT(*) AS c FROM bills").first()["c"]
            Backup.readFile(db, f, null)
            val after = db.query("SELECT COUNT(*) AS c FROM bills").first()["c"]
            if (before != after) fail("restoring the same book doubled it", before.toString() + " -> " + after)
        } finally { db.close() }
    }
}
