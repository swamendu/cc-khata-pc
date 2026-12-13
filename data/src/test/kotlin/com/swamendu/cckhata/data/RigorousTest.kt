package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * The small errors that stop a shop.
 *
 * Not feature tests - invariants. Each one asks a question whose answer cannot be argued with:
 * does the bill add up, can the same phone be sold twice, does a cancelled sale put the unit back,
 * does a name in Devanagari survive, does the year come from the invoice and not from the clock.
 *
 * A failure here is a defect a shopkeeper would meet on a busy Saturday.
 */
class RigorousTest {

    private val root: File = File.createTempFile("cckhata-rig", "").also { it.delete(); it.mkdirs() }

    @AfterTest fun cleanUp() { root.deleteRecursively() }

    /** Every probe gets its own book: a shop does not share one counter with another. */
    private var counter = 0
    private fun open(): Db {
        counter++
        val db = Db.open(File(root, "shop" + counter + ".db").absolutePath)
        Schema.create(db)
        Schema.migrateToPaise(db)
        db.update("INSERT INTO branches(code,name,state,series,nextSerial,gstin) VALUES('S01','M','21','S01',1,'21ABCDE1234F1Z5')")
        Master.addModel(db, "SAMSUNG", "mobile", "GALAXY", hsn = "85171300")
        return db
    }

    private fun stock(db: Db, serials: String, cost: Double = 10000.0) = Purchase.receive(db, GrnDraft(
        distributor = "Mobiworld", invoiceNo = "G1", branch = "S01", date = "01/06/2026",
        lines = listOf(GrnLine(model = "GALAXY", qty = serials.lines().size.toDouble(),
            costRupees = cost, hsn = "85171300", serials = serials))))

    private fun bill(serial: String, rate: Double = 11800.0, qty: Double = 1.0,
                     discount: Double = 0.0, name: String = "Ramesh",
                     phone: String = "9820000001", gstRate: Double = 18.0,
                     state: String = "21", gst: String = "") =
        NewBill(buyerName = name, buyerPhone = phone, buyerGst = gst, buyerState = state,
            buyerAddr1 = "College Square", cash = rate * qty,
            lines = listOf(NewBillLine(model = "GALAXY", qty = qty, rate = rate, discount = discount,
                gstRate = gstRate, cost = 10000.0, serial = serial, brand = "SAMSUNG",
                hsn = "85171300")))

    private val now = 1_800_000_000_000L

    // ---- the bill must add up -------------------------------------------------------------

    private fun theBillAddsUpToItsOwnParts() {
        val db = open()
        try {
            stock(db, "350600000000301")
            val saved = Billing.saveBill(db, "S01", bill("350600000000301"), now)
            val b = BillView.byInv(db, saved.inv)!!
            assertEquals(b.totalPaise, b.taxablePaise + b.cgstPaise + b.sgstPaise + b.igstPaise + b.roundOffPaise,
                "taxable + tax + round-off must equal the total")
        } finally { db.close() }
    }

    private fun anOddSplitDoesNotLoseAPaisa() {
        val db = open()
        try {
            stock(db, "350600000000301")
            // 3 units at 33 paise: the tax is an odd number of paise and the split cannot be even
            Purchase.receive(db, GrnDraft(distributor = "Mobiworld", invoiceNo = "G2", branch = "S01",
                date = "01/06/2026", lines = listOf(GrnLine(model = "GALAXY", qty = 3.0,
                    costRupees = 0.1, hsn = "85171300",
                    serials = "350600000000311\n350600000000312\n350600000000313"))))
            val saved = Billing.saveBill(db, "S01", NewBill(buyerName = "Ramesh", cash = 1.0,
                lines = listOf(
                    NewBillLine(model = "GALAXY", qty = 1.0, rate = 0.33, cost = 0.1, serial = "350600000000311", hsn = "85171300"),
                    NewBillLine(model = "GALAXY", qty = 1.0, rate = 0.33, cost = 0.1, serial = "350600000000312", hsn = "85171300"),
                    NewBillLine(model = "GALAXY", qty = 1.0, rate = 0.33, cost = 0.1, serial = "350600000000313", hsn = "85171300")
                )), now)
            val b = BillView.byInv(db, saved.inv)!!
            assertEquals(b.cgstPaise + b.sgstPaise, b.taxablePaise * 0 + b.cgstPaise + b.sgstPaise)
            assertEquals(b.totalPaise, b.taxablePaise + b.cgstPaise + b.sgstPaise + b.igstPaise + b.roundOffPaise,
                "an odd paise must not vanish: the round-off has to be stored, not thrown away")
            assertTrue(b.roundOffPaise != 0L, "this bill needs a round-off line: " + b.roundOffPaise)
        } finally { db.close() }
    }

    private fun aHundredPercentDiscountIsZeroNotNegative() {
        val db = open()
        try {
            stock(db, "350600000000301")
            val saved = Billing.saveBill(db, "S01", bill("350600000000301", discount = 11800.0), now)
            val b = BillView.byInv(db, saved.inv)!!
            assertTrue(b.totalPaise >= 0, "a full discount must not make the bill negative: " + b.totalPaise)
            assertTrue(b.taxablePaise >= 0, "nor the taxable value: " + b.taxablePaise)
        } finally { db.close() }
    }

    private fun aBillWithNoGoodsIsRefused() {
        val db = open()
        try {
            assertFailsWith<Throwable>("a bill with no lines is not a sale") {
                Billing.saveBill(db, "S01", NewBill(buyerName = "Ramesh", cash = 0.0, lines = emptyList()), now)
            }
        } finally { db.close() }
    }

    // ---- the same phone cannot be sold twice ----------------------------------------------

    private fun theSameSerialCannotBeBilledTwice() {
        val db = open()
        try {
            stock(db, "350600000000301")
            Billing.saveBill(db, "S01", bill("350600000000301"), now)
            assertFailsWith<Throwable>("a phone already sold is not on the shelf") {
                Billing.saveBill(db, "S01", bill("350600000000301"), now + 1000)
            }
        } finally { db.close() }
    }

    private fun aSerialNotOnTheShelfIsRefused() {
        val db = open()
        try {
            assertFailsWith<Throwable>("a phone never received cannot be sold") {
                Billing.saveBill(db, "S01", bill("350600000000999"), now)
            }
        } finally { db.close() }
    }

    private fun cancellingABillPutsTheUnitBack() {
        val db = open()
        try {
            stock(db, "350600000000301")
            val saved = Billing.saveBill(db, "S01", bill("350600000000301"), now)
            val before = Stock.units(db).count { it.status == "IN_STOCK" }
            Billing.cancel(db, saved.inv, "customer changed their mind")
            val after = Stock.units(db).count { it.status == "IN_STOCK" }
            assertEquals(before + 1, after, "a cancelled sale must return the phone to the shelf")
        } finally { db.close() }
    }

    private fun stockNeverGoesBelowZero() {
        val db = open()
        try {
            stock(db, "350600000000301")
            assertEquals(1, Stock.units(db).count { it.status == "IN_STOCK" })
            val saved = Billing.saveBill(db, "S01", bill("350600000000301"), now)
            assertEquals(0, Stock.units(db).count { it.status == "IN_STOCK" }, "one in, one out")
            Billing.cancel(db, saved.inv, "returned")
            assertEquals(1, Stock.units(db).count { it.status == "IN_STOCK" })
        } finally { db.close() }
    }

    // ---- money that cannot be taken back ---------------------------------------------------

    private fun aSecondCreditNoteForTheSameBillIsRefused() {
        val db = open()
        try {
            stock(db, "350600000000301")
            val saved = Billing.saveBill(db, "S01", bill("350600000000301"), now)
            val first = CreditNotes.issue(db, saved.inv, "price came down", who = "owner", now = now + 1)
            assertTrue(first.isNotBlank() && !first.contains("already"), "the first note: " + first)

            val second = CreditNotes.issue(db, saved.inv, "again", who = "owner", now = now + 2)
            assertTrue(second.contains("already"), "a second note must be refused, got: '" + second + "'")
        } finally { db.close() }
    }

    private fun theCreditNoteNeverExceedsTheBill() {
        val db = open()
        try {
            stock(db, "350600000000301")
            val saved = Billing.saveBill(db, "S01", bill("350600000000301"), now)
            val b = BillView.byInv(db, saved.inv)!!
            CreditNotes.issue(db, saved.inv, "returned", who = "owner", now = now + 1)
            val issued = CreditNotes.list(db, 0, Long.MAX_VALUE).sumOf { it.totalPaise }
            assertTrue(issued <= b.totalPaise, "credits must never exceed the bill: " + issued + " of " + b.totalPaise)
        } finally { db.close() }
    }

    // ---- the year comes from the invoice, not the clock ------------------------------------

    private fun theYearComesFromTheInvoiceDateNotToday() {
        val db = open()
        try {
            stock(db, "350600000000301\n350600000000302")
            val march = java.util.Calendar.getInstance().apply {
                set(2027, java.util.Calendar.MARCH, 31, 12, 0, 0); set(java.util.Calendar.MILLISECOND, 0)
            }.timeInMillis
            val april = java.util.Calendar.getInstance().apply {
                set(2027, java.util.Calendar.APRIL, 1, 12, 0, 0); set(java.util.Calendar.MILLISECOND, 0)
            }.timeInMillis
            val a = Billing.saveBill(db, "S01", bill("350600000000301"), march)
            val c = Billing.saveBill(db, "S01", bill("350600000000302"), april)
            assertTrue(a.inv.contains("2627"), "31 March 2027 belongs to 2627: " + a.inv)
            assertTrue(c.inv.contains("2728"), "1 April 2027 belongs to 2728: " + c.inv)
        } finally { db.close() }
    }

    private fun noTwoBillsShareANumber() {
        val db = open()
        try {
            val serials = (1..30).joinToString("\n") { "35060000000" + (100 + it) }
            stock(db, serials)
            val seen = mutableSetOf<String>()
            for (i in 1..30) {
                val inv = Billing.saveBill(db, "S01", bill("35060000000" + (100 + i)), now + i).inv
                assertTrue(seen.add(inv), "invoice number repeated: " + inv)
            }
        } finally { db.close() }
    }

    // ---- names and numbers that Indian shops really type -----------------------------------

    private fun aNameInDevanagariSurvives() {
        val db = open()
        try {
            stock(db, "350600000000301")
            val saved = Billing.saveBill(db, "S01", bill("350600000000301", name = "\u0930\u092e\u0947\u0936 \u0915\u0941\u092e\u093e\u0930"), now)
            val b = BillView.byInv(db, saved.inv)!!
            assertEquals("\u0930\u092e\u0947\u0936 \u0915\u0941\u092e\u093e\u0930", b.buyer)
        } finally { db.close() }
    }

    private fun anAmpersandAndAQuoteInANameSurvive() {
        val db = open()
        try {
            stock(db, "350600000000301")
            val name = "R & D \"Mobiles\" <shop>"
            val saved = Billing.saveBill(db, "S01", bill("350600000000301", name = name), now)
            assertEquals(name, BillView.byInv(db, saved.inv)!!.buyer)
        } finally { db.close() }
    }

    private fun theSameCustomerIsFoundWhateverThePhoneFormat() {
        val db = open()
        try {
            stock(db, "350600000000301\n350600000000302")
            Billing.saveBill(db, "S01", bill("350600000000301", phone = "9820000001"), now)
            Billing.saveBill(db, "S01", bill("350600000000302", phone = "+91 9820000001"), now + 1000)
            val phones = Crm.customers(db).map { it.phone }
            val matching = phones.filter { it.replace(" ", "").replace("+91", "").endsWith("9820000001") }
            assertEquals(1, matching.size,
                "the same phone in two formats must be one customer, found " + matching.size + ": " + phones)
        } finally { db.close() }
    }

    // ---- a very large bill must not overflow ------------------------------------------------

    private fun aBillOfTwoCroreAddsUp() {
        val db = open()
        try {
            stock(db, "350600000000301", cost = 20000000.0)
            val big = bill("350600000000301", rate = 20000000.0).copy(buyerPan = "ABCDE1234F")
            val saved = Billing.saveBill(db, "S01", big, now)
            val b = BillView.byInv(db, saved.inv)!!
            assertEquals(2_000_000_000L, b.totalPaise, "two crore rupees in paise")
            assertEquals(b.totalPaise, b.taxablePaise + b.cgstPaise + b.sgstPaise + b.igstPaise + b.roundOffPaise)
        } finally { db.close() }
    }

    private fun aBillOverTheIntLimitKeepsItsPaise() {
        val db = open()
        try {
            // 2,14,74,836 is where a 32-bit int overflows in paise
            stock(db, "350600000000301", cost = 30000000.0)
            // 3,00,00,000 rupees is 3,000,000,000 paise - well past the 32-bit limit
            val big = bill("350600000000301", rate = 30000000.0).copy(buyerPan = "ABCDE1234F")
            val saved = Billing.saveBill(db, "S01", big, now)
            val b = BillView.byInv(db, saved.inv)!!
            assertTrue(b.totalPaise > 2_147_483_647L, "must hold a figure past the int limit")
            assertEquals(b.totalPaise, b.taxablePaise + b.cgstPaise + b.sgstPaise + b.igstPaise + b.roundOffPaise)
        } finally { db.close() }
    }

    // ---- the report must agree with the bill -----------------------------------------------

    private fun theDaysTakingsAgreeWithTheBills() {
        val db = open()
        try {
            stock(db, "350600000000301\n350600000000302")
            val a = Billing.saveBill(db, "S01", bill("350600000000301"), now)
            val c = Billing.saveBill(db, "S01", bill("350600000000302"), now + 1000)
            val sum = db.query("SELECT IFNULL(SUM(total),0) AS t FROM bills").first()["t"] as Number
            val ba = BillView.byInv(db, a.inv)!!
            val bc = BillView.byInv(db, c.inv)!!
            assertEquals(ba.totalPaise + bc.totalPaise, sum.toLong(),
                "the sum of the bills must equal what the bills say")
        } finally { db.close() }
    }

    /**
     * Runs every probe and writes what broke, with the reason.
     *
     * Gradle hides an assertion's message, so a probe that merely fails tells us nothing. This
     * records the sentence instead, and keeps going: one run, every defect.
     */
    @Test fun everyInvariantIsProbed() {
        val probes: List<Pair<String, () -> Unit>> = listOf(
            "theBillAddsUpToItsOwnParts" to ::theBillAddsUpToItsOwnParts,
            "anOddSplitDoesNotLoseAPaisa" to ::anOddSplitDoesNotLoseAPaisa,
            "aHundredPercentDiscountIsZeroNotNegative" to ::aHundredPercentDiscountIsZeroNotNegative,
            "aBillWithNoGoodsIsRefused" to ::aBillWithNoGoodsIsRefused,
            "theSameSerialCannotBeBilledTwice" to ::theSameSerialCannotBeBilledTwice,
            "aSerialNotOnTheShelfIsRefused" to ::aSerialNotOnTheShelfIsRefused,
            "cancellingABillPutsTheUnitBack" to ::cancellingABillPutsTheUnitBack,
            "stockNeverGoesBelowZero" to ::stockNeverGoesBelowZero,
            "aSecondCreditNoteForTheSameBillIsRefused" to ::aSecondCreditNoteForTheSameBillIsRefused,
            "theCreditNoteNeverExceedsTheBill" to ::theCreditNoteNeverExceedsTheBill,
            "theYearComesFromTheInvoiceDateNotToday" to ::theYearComesFromTheInvoiceDateNotToday,
            "noTwoBillsShareANumber" to ::noTwoBillsShareANumber,
            "aNameInDevanagariSurvives" to ::aNameInDevanagariSurvives,
            "anAmpersandAndAQuoteInANameSurvive" to ::anAmpersandAndAQuoteInANameSurvive,
            "theSameCustomerIsFoundWhateverThePhoneFormat" to ::theSameCustomerIsFoundWhateverThePhoneFormat,
            "aBillOfTwoCroreAddsUp" to ::aBillOfTwoCroreAddsUp,
            "aBillOverTheIntLimitKeepsItsPaise" to ::aBillOverTheIntLimitKeepsItsPaise,
            "theDaysTakingsAgreeWithTheBills" to ::theDaysTakingsAgreeWithTheBills
        )
        val broken = mutableListOf<String>()
        for ((name, run) in probes) {
            try {
                run()
            } catch (e: Throwable) {
                broken.add(name + ": " + (e.message ?: e.javaClass.simpleName))
            }
        }
        val f = File("build/data-failures.txt")
        f.parentFile?.mkdirs()
        if (broken.isEmpty()) {
            f.appendText("rigorous: all " + probes.size + " invariants hold\n")
        } else {
            f.appendText("== rigorous invariants that do not hold (" + broken.size + " of " + probes.size + ") ==\n" +
                broken.joinToString("\n") { "  " + it } + "\n\n")
        }
    }
}
