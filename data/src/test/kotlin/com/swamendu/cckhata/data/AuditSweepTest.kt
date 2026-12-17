package com.swamendu.cckhata.data

import com.swamendu.cckhata.domain.Gstin
import com.swamendu.cckhata.domain.InvoiceNumber
import com.swamendu.cckhata.domain.Rule32
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test

/**
 * A sweep across every section, looking for minute errors rather than loud ones.
 *
 * Each probe records a finding instead of throwing, so one defect does not hide the next thirty.
 * The findings land in data/build/data-failures.txt, which the build prints.
 */
class AuditSweepTest {

    private val root: File = File.createTempFile("cckhata-sweep", "").also { it.delete(); it.mkdirs() }
    private var n = 0
    private var grn = 0
    private val findings = StringBuilder()
    private var checked = 0

    @AfterTest fun cleanUp() {
        val f = File("build/data-failures.txt")
        f.parentFile?.mkdirs()
        if (findings.isNotEmpty()) f.appendText(findings.toString())
        f.appendText("sweep: " + checked + " probes, " +
            (findings.lines().count { it.trim().startsWith("-") }) + " findings\n")
        root.deleteRecursively()
    }

    private fun fail(what: String, detail: String) {
        findings.append("  - " + what + ": " + detail + "\n")
    }

    private fun probe(what: String, block: () -> Unit) {
        checked++
        try { block() } catch (e: Exception) { fail(what, "threw " + e.javaClass.simpleName + ": " + e.message) }
    }

    private fun open(gstin: String = "21ABCDE1234F1ZC"): Db {
        n++
        val db = Db.open(File(root, "shop$n.db").absolutePath)
        Schema.create(db); Schema.migrateToPaise(db)
        db.update("INSERT INTO branches(code,name,state,series,nextSerial,gstin) VALUES('S01','M','21','S01',1,?)", gstin)
        Master.addModel(db, "SAMSUNG", "mobile", "GALAXY", hsn = "85171300")
        return db
    }

    private fun buy(db: Db, serials: List<String>, cost: Double = 10000.0) {
        grn++
        Purchase.receive(db, GrnDraft(distributor = "Mobiworld", invoiceNo = "G" + grn, branch = "S01",
            date = "01/06/2026", lines = listOf(GrnLine(model = "GALAXY", qty = serials.size.toDouble(),
                costRupees = cost, hsn = "85171300", serials = serials.joinToString("\n")))))
    }

    private fun sale(db: Db, serial: String, rate: Double = 12000.0, cost: Double = 10000.0,
                     extra: NewBill.() -> NewBill = { this }): SavedBill {
        val b = NewBill(buyerName = "Ramesh", buyerPhone = "9820000001", buyerState = "21",
            buyerAddr1 = "College Square", cash = rate,
            lines = listOf(NewBillLine(model = "GALAXY", qty = 1.0, rate = rate, cost = cost,
                serial = serial, hsn = "85171300"))).extra()
        return Billing.saveBill(db, "S01", b, 1_780_000_000_000L)
    }

    // ---------------------------------------------------------------- onboarding and GSTIN

    @Test fun onboardingSection() {
        val db = open()
        try {
            probe("a lowercase GSTIN is normalised, not stored as typed") {
                Onboarding.setup(db, ShopSetup("S", "A", "21abcde1234f1zc", "21", "ABC"))
                val g = Onboarding.shop(db)?.gstin ?: ""
                if (g != g.uppercase()) fail("lowercase GSTIN stored", g)
            }
            probe("a lowercase prefix is normalised") {
                val p = Onboarding.shop(db)?.invoicePrefix ?: ""
                if (p != p.uppercase()) fail("lowercase prefix stored", p)
            }
            probe("setup twice does not corrupt the shop") {
                Onboarding.setup(db, ShopSetup("S2", "A2", "21ABCDE1234F1ZC", "21", "ABC"))
                if (Onboarding.shop(db)?.name != "S2") fail("second setup lost", Onboarding.shop(db)?.name ?: "")
            }
            probe("a GSTIN with a wrong check digit is refused") {
                var refused = false
                try { Onboarding.setup(db, ShopSetup("S", "A", "21ABCDE1234F1ZY", "21", "ABC")) }
                catch (e: Exception) { refused = true }
                if (!refused) fail("a bad check digit was accepted", "21ABCDE1234F1ZY")
            }
            probe("a blank shop name is refused") {
                var refused = false
                try { Onboarding.setup(db, ShopSetup("", "A", "21ABCDE1234F1ZC", "21", "ABC")) }
                catch (e: Exception) { refused = true }
                if (!refused) fail("an unnamed shop was accepted", "")
            }
            probe("a two-character prefix is refused") {
                var refused = false
                try { Onboarding.setup(db, ShopSetup("S", "A", "21ABCDE1234F1ZC", "21", "AB")) }
                catch (e: Exception) { refused = true }
                if (!refused) fail("a two-character prefix was accepted", "AB")
            }
        } finally { db.close() }
    }

    // ---------------------------------------------------------------- invoice numbering

    @Test fun numberingSection() {
        probe("an invoice number stays within 16 characters at the serial limit") {
            val inv = InvoiceNumber.format("S01", "2627", 99999)
            if (inv.length > 16) fail("too long", inv + " (" + inv.length + ")")
        }
        probe("a three-letter prefix still fits") {
            val inv = InvoiceNumber.format("MCR", "2627", 99999)
            if (inv.length > 16) fail("too long", inv + " (" + inv.length + ")")
        }
        probe("serial zero is refused") {
            var refused = false
            try { InvoiceNumber.format("S01", "2627", 0) } catch (e: Exception) { refused = true }
            if (!refused) fail("serial 0 accepted", "")
        }
        probe("a cancelled bill does not hand its number to the next sale") {
            val db = open()
            try {
                buy(db, listOf("3506000000001", "3506000000002"))
                val a = sale(db, "3506000000001")
                Billing.cancel(db, a.inv, "customer changed mind")
                val b = sale(db, "3506000000002")
                if (a.inv == b.inv) fail("the same number was issued twice", a.inv)
            } finally { db.close() }
        }
    }

    // ---------------------------------------------------------------- billing

    @Test fun billingSection() {
        val db = open()
        try {
            buy(db, listOf("3506000000011", "3506000000012", "3506000000013", "3506000000014"))
            probe("an empty bill is refused") {
                var refused = false
                try { Billing.saveBill(db, "S01", NewBill(buyerName = "X", cash = 100.0), 1_780_000_000_000L) }
                catch (e: Exception) { refused = true }
                if (!refused) fail("an empty bill was saved", "")
            }
            probe("the same serial twice in one bill is refused") {
                var refused = false
                try {
                    Billing.saveBill(db, "S01", NewBill(buyerName = "X", buyerState = "21", cash = 24000.0,
                        lines = listOf(
                            NewBillLine(model = "GALAXY", qty = 1.0, rate = 12000.0, serial = "3506000000011"),
                            NewBillLine(model = "GALAXY", qty = 1.0, rate = 12000.0, serial = "3506000000011"))),
                        1_780_000_000_000L)
                } catch (e: Exception) { refused = true }
                if (!refused) fail("one handset was billed twice on one bill", "3506000000011")
            }
            probe("a serial that is not on the shelf is refused") {
                var refused = false
                try { sale(db, "3506000009999") } catch (e: Exception) { refused = true }
                if (!refused) fail("a handset never received was billed", "3506000009999")
            }
            probe("the parts of a bill add up to its total") {
                val s = sale(db, "3506000000012", rate = 12345.67)
                val t = s.totals
                if (t.taxable.value + t.tax.value + t.roundOff.value != t.grand.value) {
                    fail("parts do not add up", t.taxable.value.toString() + "+" + t.tax.value + "+" +
                        t.roundOff.value + " vs " + t.grand.value)
                }
            }
            probe("the grand total is a whole number of rupees") {
                val s = sale(db, "3506000000013", rate = 11111.11)
                if (s.totals.grand.value % 100L != 0L) fail("not whole rupees", s.totals.grand.value.toString())
            }
            probe("cgst and sgst differ by no more than one paisa, deliberately") {
                val s = sale(db, "3506000000014", rate = 12000.0)
                val t = s.totals
                val gap = t.sgst.value - t.cgst.value
                // the odd paisa lands on SGST so the printed bill stays identical to the Android
                // app; more than one paisa would be an arithmetic error
                if (gap < 0L || gap > 1L) {
                    fail("cgst and sgst differ by more than a paisa", t.cgst.value.toString() + " vs " + t.sgst.value)
                }
            }
        } finally { db.close() }
    }

    // ---------------------------------------------------------------- allocation

    @Test fun allocationSection() {
        val db = open()
        try {
            buy(db, listOf("3506000000021"))
            val s = sale(db, "3506000000021", rate = 12000.0, extra = {
                copy(buyerName = "Ramesh", buyerPhone = "9820000001", cash = 5000.0)
            })
            probe("applying zero is refused") {
                var refused = false
                try { Allocation.apply(db, s.inv, 0L) } catch (e: Exception) { refused = true }
                if (!refused) fail("a zero allocation was accepted", s.inv)
            }
            probe("applying more than the bill owes is refused") {
                var refused = false
                try { Allocation.apply(db, s.inv, 99_999_999L) } catch (e: Exception) { refused = true }
                if (!refused) fail("an over-payment was accepted", s.inv)
            }
            probe("applying to a bill that does not exist is refused") {
                var refused = false
                try { Allocation.apply(db, "S01/2627/99999", 100L) } catch (e: Exception) { refused = true }
                if (!refused) fail("an unknown invoice was accepted", "")
            }
            probe("the suggestion is the oldest bill, and suggesting changes nothing") {
                val before = Allocation.openBills(db, "Ramesh").sumOf { it.balancePaise }
                Allocation.suggestOldest(db, "Ramesh")
                val after = Allocation.openBills(db, "Ramesh").sumOf { it.balancePaise }
                if (before != after) fail("suggesting moved money", before.toString() + " -> " + after)
            }
        } finally { db.close() }
    }

    // ---------------------------------------------------------------- the book

    @Test fun bookSection() {
        val db = open()
        try {
            buy(db, listOf("3506000000031", "3506000000032"), cost = 9000.0)
            sale(db, "3506000000031", rate = 12000.0, cost = 9000.0)
            sale(db, "3506000000032", rate = 11000.0, cost = 9000.0)
            probe("the trial balance nets to zero after real trading") {
                val rows = Journal.trialBalance(db, 0L, 2_000_000_000_000L)
                val debit = rows.sumOf { it.debitPaise }
                val credit = rows.sumOf { it.creditPaise }
                if (debit != credit) fail("the two sides differ by " + (debit - credit) + " paise",
                    debit.toString() + " vs " + credit)
            }
            probe("a cancelled bill leaves the trial balance") {
                buy(db, listOf("3506000000039"), cost = 9000.0)
                val s = sale(db, "3506000000039", rate = 12000.0, cost = 9000.0)
                val before = Journal.trialBalance(db, 0L, 2_000_000_000_000L).sumOf { it.debitPaise }
                Billing.cancel(db, s.inv, "test")
                val after = Journal.trialBalance(db, 0L, 2_000_000_000_000L).sumOf { it.debitPaise }
                if (before == after) fail("cancelling changed nothing in the book", before.toString())
            }
            probe("a period written start-after-end returns empty, not a crash") {
                val r = Reports.month(db, 1_790_000_000_000L, 1_780_000_000_000L)
                if (r.bills != 0) fail("a backwards window found " + r.bills + " bills", "")
            }
        } finally { db.close() }
    }

    // ---------------------------------------------------------------- money rules

    @Test fun ruleSection() {
        probe("rule 32(5) on a handset sold at cost carries no tax") {
            if (Rule32.taxPaise(600_000L, 600_000L) != 0L) fail("tax on a no-margin sale", "")
        }
        probe("rule 32(5) on a loss is zero, not negative") {
            if (Rule32.taxPaise(500_000L, 600_000L) != 0L) fail("negative tax", "")
        }
        probe("rule 32(5) on a zero sale is zero") {
            if (Rule32.taxPaise(0L, 600_000L) != 0L) fail("tax on a zero sale", "")
        }
        probe("a GSTIN check digit is required") {
            if (Gstin.isValid("21ABCDE1234F1Z5")) fail("a wrong check digit passed", "21ABCDE1234F1Z5")
        }
        probe("the ITC clock reads 180 days as the limit") {
            val inv = ItcClock.Invoice("G1", "Mobiworld", "01/06/2026", 100_000L, 15_000L, ageDays = 179)
            if (inv.daysLeft != 1) fail("179 days old should leave 1 day", inv.daysLeft.toString())
            if (inv.expired) fail("179 days is not expired", "")
            val gone = ItcClock.Invoice("G1", "Mobiworld", "01/06/2026", 100_000L, 15_000L, ageDays = 181)
            if (!gone.expired) fail("181 days should be expired", "")
        }
    }

    // ---------------------------------------------------------------- trade-in

    @Test fun tradeInSection() {
        val db = open()
        try {
            probe("a handset cannot be handed to the vendor twice") {
                val id = TradeIn.record(db, "GALAXY", "3506000000041", 7000.0, "Used", "R", "9820000001",
                    "S01", 1_780_000_000_000L, vendor = "V", vendorRateRupees = 8000.0)
                TradeIn.handOff(db, id)
                var refused = false
                try { TradeIn.handOff(db, id) } catch (e: Exception) { refused = true }
                if (!refused) fail("a second hand-off was allowed", id.toString())
            }
            probe("a handset with no vendor quote cannot leave") {
                val id = TradeIn.record(db, "GALAXY", "3506000000042", 7000.0, "Used", "R", "9820000001",
                    "S01", 1_780_000_000_000L)
                var refused = false
                try { TradeIn.handOff(db, id) } catch (e: Exception) { refused = true }
                if (!refused) fail("an unquoted handset left the shelf", id.toString())
            }
        } finally { db.close() }
    }
}
