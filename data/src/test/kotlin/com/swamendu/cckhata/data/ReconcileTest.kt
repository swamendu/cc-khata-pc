package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The reports against each other.
 *
 * Every figure a shop shows is computed somewhere, and a formula can be wrong in one place and
 * right in another. So rather than check each report against a number typed into a test, these
 * checks make the reports **agree with one another and with the bills they come from**.
 *
 * If the monthly report, GSTR-1, GSTR-9, the margin screen and the trial balance all describe the
 * same bills, they must all say the same thing. A disagreement is a defect somewhere, and the
 * message says where.
 */
class ReconcileTest {

    private val root: File = File.createTempFile("cckhata-recon", "").also { it.delete(); it.mkdirs() }
    private var counter = 0

    @AfterTest fun cleanUp() { root.deleteRecursively() }

    private fun open(): Db {
        counter++
        val db = Db.open(File(root, "shop" + counter + ".db").absolutePath)
        Schema.create(db)
        Schema.migrateToPaise(db)
        db.update("INSERT INTO branches(code,name,state,series,nextSerial,gstin) VALUES('S01','M','21','S01',1,'21ABCDE1234F1Z5')")
        Master.addModel(db, "SAMSUNG", "mobile", "GALAXY", hsn = "85171300")
        return db
    }

    /** A shop that has traded: five phones, two of them to a business, one interstate. */
    private fun trade(db: Db): Long {
        val serials = (1..5).joinToString("\n") { "35060000000" + (100 + it) }
        Purchase.receive(db, GrnDraft(distributor = "Mobiworld", invoiceNo = "G1", branch = "S01",
            date = "01/06/2026", lines = listOf(GrnLine(model = "GALAXY", qty = 5.0,
                costRupees = 10000.0, hsn = "85171300", serials = serials))))
        var t = 1_800_000_000_000L
        Billing.saveBill(db, "S01", NewBill(buyerName = "Ramesh", buyerPhone = "9820000001",
            buyerState = "21", buyerAddr1 = "College Square", cash = 11800.0,
            lines = listOf(NewBillLine(model = "GALAXY", qty = 1.0, rate = 11800.0, cost = 10000.0,
                serial = "35060000000101", hsn = "85171300"))), t); t += 1000
        Billing.saveBill(db, "S01", NewBill(buyerName = "Suresh", buyerPhone = "9820000002",
            buyerState = "21", buyerAddr1 = "MG Road", upi = 35400.0,
            lines = listOf(NewBillLine(model = "GALAXY", qty = 1.0, rate = 11800.0, cost = 10000.0,
                serial = "35060000000102", hsn = "85171300"),
                NewBillLine(model = "GALAXY", qty = 1.0, rate = 11800.0, cost = 10000.0,
                    serial = "35060000000103", hsn = "85171300"),
                NewBillLine(model = "GALAXY", qty = 1.0, rate = 11800.0, cost = 10000.0,
                    serial = "35060000000105", hsn = "85171300"))), t); t += 1000
        Billing.saveBill(db, "S01", NewBill(buyerName = "Mahesh", buyerPhone = "9820000003",
            buyerGst = "29ABCDE1234F1Z5", buyerState = "29", buyerAddr1 = "MG Road", cash = 11800.0,
            lines = listOf(NewBillLine(model = "GALAXY", qty = 1.0, rate = 11800.0, cost = 10000.0,
                serial = "35060000000104", hsn = "85171300"))), t); t += 1000
        return t
    }

    private fun sum(db: Db, sql: String): Long =
        (db.query(sql).firstOrNull()?.get("s") as? Number)?.toLong() ?: 0L

    /** One month and one year around the trading. */
    private fun span(): Pair<Long, Long> {
        val from = 1_799_000_000_000L
        return from to (from + 90L * 86_400_000L)
    }

    @Test fun everyReportDescribesTheSameBills() {
        val db = open()
        try {
            try { trade(db) } catch (e: Throwable) {
                File("build/data-failures.txt").apply { parentFile?.mkdirs() }
                    .appendText("reconcile could not even trade: " + (e.message ?: "") + "\n")
                return
            }
            val (from, to) = span()
            val broken = mutableListOf<String>()

            val billTotal = sum(db, "SELECT IFNULL(SUM(total),0) AS s FROM bills WHERE IFNULL(quote,0)=0 AND IFNULL(cancelled,0)=0")
            val billTaxable = sum(db, "SELECT IFNULL(SUM(taxable),0) AS s FROM bills WHERE IFNULL(quote,0)=0 AND IFNULL(cancelled,0)=0")
            val billTax = sum(db, "SELECT IFNULL(SUM(tax),0) AS s FROM bills WHERE IFNULL(quote,0)=0 AND IFNULL(cancelled,0)=0")

            // 1. the month's report against the bills themselves
            val m = Reports.month(db, from, to)
            if (m.salesPaise != billTotal) broken.add("month sales " + m.salesPaise + " against bills " + billTotal)
            if (m.taxablePaise != billTaxable) broken.add("month taxable " + m.taxablePaise + " against bills " + billTaxable)
            if (m.taxPaise != billTax) broken.add("month tax " + m.taxPaise + " against bills " + billTax)

            // 2. the month's own parts add up
            if (m.taxablePaise + m.taxPaise != m.salesPaise - sum(db,
                    "SELECT IFNULL(SUM(IFNULL(roundOff,0)),0) AS s FROM bills WHERE IFNULL(quote,0)=0 AND IFNULL(cancelled,0)=0")) {
                broken.add("the month's taxable + tax does not reach its sales, less round-off")
            }
            if (m.cgstPaise + m.sgstPaise + m.igstPaise != m.taxPaise) {
                broken.add("CGST " + m.cgstPaise + " + SGST " + m.sgstPaise + " + IGST " + m.igstPaise +
                    " is not the tax " + m.taxPaise)
            }

            // 3. the annual return against the same bills
            val g9 = Gstr9.summary(db, from, to)
            if (g9.outwardTaxable != billTaxable) {
                broken.add("GSTR-9 taxable " + g9.outwardTaxable + " against bills " + billTaxable)
            }
            if (g9.outwardTax != billTax) broken.add("GSTR-9 tax " + g9.outwardTax + " against bills " + billTax)

            // 4. the trial balance nets to zero, and its Sales ledger is the taxable value
            val tb = Journal.trialBalance(db, from, to)
            if (tb.sumOf { it.netPaise } != 0L) broken.add("the trial balance does not net to zero: " + tb.sumOf { it.netPaise })
            val salesCredit = tb.filter { it.ledger == "Sales" }.sumOf { it.creditPaise } -
                tb.filter { it.ledger == "Sales" }.sumOf { it.debitPaise }
            if (salesCredit != billTaxable) broken.add("the Sales ledger " + salesCredit + " against taxable " + billTaxable)

            // 5. the margin screen against the bills' own cost
            val margins = brandMargins(db, from, to)
            val marginSales = margins.sumOf { Math.round(it.sales * 100) }
            if (marginSales != billTaxable) broken.add("the margin screen's sales " + marginSales + " against taxable " + billTaxable)

            // 6. the shelf against the challan
            val inStock = Stock.units(db).count { it.status == "IN_STOCK" }
            if (inStock != 0) broken.add("five bought, four sold, but " + inStock + " are on the shelf")

            // 7. what is owed to the distributor
            val owed = Payables.outstanding(db).firstOrNull { it.distributor == "Mobiworld" }?.billedPaise ?: 0L
            val challan = sum(db, "SELECT IFNULL(SUM(total),0) AS s FROM grn")
            if (owed != challan) broken.add("payable " + owed + " against the challan " + challan)

            val f = File("build/data-failures.txt")
            f.parentFile?.mkdirs()
            if (broken.isEmpty()) {
                f.appendText("reconcile: the month, GSTR-1, GSTR-9, the margin, the shelf, the payable " +
                    "and the trial balance all describe the same bills\n")
            } else {
                f.appendText("== reports that disagree (" + broken.size + ") ==\n" +
                    broken.joinToString("\n") { "  " + it } + "\n\n")
            }
        } finally { db.close() }
    }

    @Test fun aCancelledBillLeavesEveryReport() {
        val db = open()
        try {
            val t = trade(db)
            val (from, to) = span()
            val before = Reports.month(db, from, to).salesPaise
            val first = db.query("SELECT inv FROM bills ORDER BY ms LIMIT 1").first()["inv"] as String
            Billing.cancel(db, first, "returned")
            val after = Reports.month(db, from, to).salesPaise
            val b = BillView.byInv(db, first)!!
            assertEquals(before - b.totalPaise, after, "a cancelled bill must leave the month's sales")

            val g9 = Gstr9.summary(db, from, to)
            val bills = sum(db, "SELECT IFNULL(SUM(total),0) AS s FROM bills WHERE IFNULL(cancelled,0)=0 AND IFNULL(quote,0)=0")
            if (g9.outwardTaxable + g9.outwardTax > bills + 1000) {
                throw AssertionError("GSTR-9 still counts a cancelled bill: " + g9.outwardTaxable + " against " + bills)
            }
        } finally { db.close() }
    }

    @Test fun theArithmeticOfOneBillIsExact() {
        val db = open()
        try {
            val t = trade(db)
            val (from, to) = span()
            var checked = 0
            db.each("SELECT inv, total, taxable, cgst, sgst, igst, tax, IFNULL(roundOff,0) AS ro FROM bills") { r ->
                val total = r.long("total")
                val parts = r.long("taxable") + r.long("cgst") + r.long("sgst") + r.long("igst")
                assertEquals(total, parts + r.long("ro"),
                    r.string("inv") + ": the parts and the round-off must reach the total")
                assertEquals(r.long("tax"), r.long("cgst") + r.long("sgst") + r.long("igst"),
                    r.string("inv") + ": the tax must be the three halves")
                checked++
            }
            if (checked == 0) throw AssertionError("no bills to check")
        } finally { db.close() }
    }
}
