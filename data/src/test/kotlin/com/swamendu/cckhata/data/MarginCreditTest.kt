package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A credit note undoes part of a sale, so it has to reach the margin - otherwise a month that was
 * partly credited back reads as a better month than it was.
 */
class MarginCreditTest {

    private val file: File = File.createTempFile("cckhata-mc", ".db")

    @AfterTest fun cleanUp() {
        file.delete()
        File(file.absolutePath + "-wal").delete()
        File(file.absolutePath + "-shm").delete()
    }

    private fun open(): Db {
        val db = Db.open(file.absolutePath)
        Schema.create(db)
        Schema.migrateToPaise(db)
        db.update("INSERT INTO branches(code,name,state,series,nextSerial,gstin) VALUES('S01','M','21','S01',1,'21X')")
        Master.addModel(db, "SAMSUNG", "mobile", "GALAXY A57", hsn = "85171300")
        Purchase.receive(db, GrnDraft(distributor = "D", invoiceNo = "1", branch = "S01",
            lines = listOf(GrnLine(model = "GALAXY A57", qty = 2.0, costRupees = 10000.0,
                hsn = "85171300", serials = "350600000000301\n350600000000302"))))
        return db
    }

    private fun sell(db: Db, serial: String, now: Long) = Billing.saveBill(db, "S01", NewBill(
        buyerName = "Ramesh", buyerState = "21", buyerAddr1 = "College Square", cash = 11800.0,
        lines = listOf(NewBillLine(model = "GALAXY A57", qty = 1.0, rate = 11800.0, cost = 10000.0,
            serial = serial, brand = "SAMSUNG", hsn = "85171300"))), now)

    @Test fun aMonthWithNoCreditNotesSaysSo() {
        val db = open()
        try {
            val now = 1_800_000_000_000L
            sell(db, "350600000000301", now)
            val t = marginTotals(db, now - 86_400_000L, now + 86_400_000L)
            assertEquals(0, t.creditNotes)
            assertEquals(0.0, t.credited, 0.001)
            assertEquals(t.sales, t.salesAfterCredit, 0.001, "nothing was credited back")
            assertEquals(t.net, t.netAfterCredit, 0.001)
        } finally { db.close() }
    }

    @Test fun aCreditNoteComesOffTheSalesAndTheMargin() {
        val db = open()
        try { try {
            val now = 1_800_000_000_000L
            val b = sell(db, "350600000000301", now)
            CreditNotes.issue(db, b.inv, "price came down", who = "owner", now = now)
            val t = marginTotals(db, now - 86_400_000L, now + 86_400_000L)
            assertEquals(1, t.creditNotes)
            assertTrue(t.credited > 0, "the taxable value was credited back")
            assertEquals(t.sales - t.credited, t.salesAfterCredit, 0.001)
            // this phone was sold at no margin: 11,800 including GST is 10,000 of goods, and it
            // cost 10,000. Returning it brings the cost back, so the margin is unchanged - which is
            // exactly what Tally's rule says and what a plain "subtract the credit note" gets wrong.
            assertEquals(t.credited, t.returnedCost, 0.01, "the cost came back with the goods")
            assertEquals(t.net, t.netAfterCredit, 0.01,
                "a zero-margin sale returned leaves the margin where it was")
            assertTrue(t.netAfterCredit <= t.net, "the month is never better once it is credited")
        } catch (e: Throwable) {
            java.io.File("build/data-failures.txt").appendText("margin credit: " + (e.message ?: e.toString()) + "\n")
            throw e
        } } finally { db.close() }
    }

    @Test fun theTaxOnTheCreditIsCarriedToo() {
        val db = open()
        try {
            val now = 1_800_000_000_000L
            val b = sell(db, "350600000000301", now)
            CreditNotes.issue(db, b.inv, "price came down", who = "owner", now = now)
            val t = marginTotals(db, now - 86_400_000L, now + 86_400_000L)
            assertTrue(t.creditedTax > 0, "the GST came back with it")
        } finally { db.close() }
    }

    @Test fun aCreditNoteOutsideThePeriodIsNotCounted() {
        val db = open()
        try {
            val now = 1_800_000_000_000L
            val b = sell(db, "350600000000301", now)
            CreditNotes.issue(db, b.inv, "price came down", who = "owner", now = now)
            val later = now + 60L * 24 * 3600 * 1000
            val t = marginTotals(db, later - 86_400_000L, later + 86_400_000L)
            assertEquals(0, t.creditNotes, "it was issued in another period")
        } finally { db.close() }
    }

    @Test fun aDiscountMovesNoGoodsSoTheWholeValueComesOffTheMargin() {
        val db = open()
        try {
            val now = 1_800_000_000_000L
            val b = sell(db, "350600000000301", now)
            CreditNotes.issue(db, b.inv, "post-sale discount", who = "owner", now = now, nature = "DISCOUNT")
            val t = marginTotals(db, now - 86_400_000L, now + 86_400_000L)
            assertEquals(0.0, t.returnedCost, 0.001, "nothing came back")
            assertEquals(t.net - t.credited, t.netAfterCredit, 0.01, "the cost stays spent")
        } finally { db.close() }
    }

    @Test fun aReturnAndADiscountOfTheSameValueAreNotTheSame() {
        val db = open()
        try {
            val now = 1_800_000_000_000L
            val b1 = sell(db, "350600000000301", now)
            CreditNotes.issue(db, b1.inv, "returned", who = "owner", now = now, nature = "RETURN")
            val withReturn = marginTotals(db, now - 86_400_000L, now + 86_400_000L)

            db.update("DELETE FROM credit_notes")
            CreditNotes.issue(db, b1.inv, "discount", who = "owner", now = now, nature = "DISCOUNT")
            val withDiscount = marginTotals(db, now - 86_400_000L, now + 86_400_000L)

            assertEquals(withReturn.credited, withDiscount.credited, 0.01, "the same value was credited")
            assertTrue(withReturn.netAfterCredit > withDiscount.netAfterCredit,
                "a return costs the shop less than a discount of the same size, because the goods came back")
        } finally { db.close() }
    }

    @Test fun aNatureThatIsNotOneOfTheFourIsRefused() {
        val db = open()
        try {
            val now = 1_800_000_000_000L
            val b = sell(db, "350600000000301", now)
            var threw = false
            try { CreditNotes.issue(db, b.inv, "x", who = "owner", now = now, nature = "REFUND") }
            catch (e: Exception) { threw = true }
            assertTrue(threw, "the four natures are the only natures")
        } finally { db.close() }
    }

    @Test fun aReturnedPhoneGoesBackOnTheShelf() {
        val db = open()
        try {
            val now = 1_800_000_000_000L
            val b = sell(db, "350600000000301", now)
            assertEquals(1, StockReport.summary(db).units, "one left after the sale")
            CreditNotes.issue(db, b.inv, "customer changed their mind", who = "owner", now = now,
                nature = "RETURN")
            assertEquals(2, StockReport.summary(db).units,
                "the phone is sellable again - the Android app never did this")
        } finally { db.close() }
    }

    @Test fun aDiscountLeavesTheGoodsWhereTheyAre() {
        val db = open()
        try {
            val now = 1_800_000_000_000L
            val b = sell(db, "350600000000301", now)
            CreditNotes.issue(db, b.inv, "post-sale discount", who = "owner", now = now,
                nature = "DISCOUNT")
            assertEquals(1, StockReport.summary(db).units,
                "nothing came back, so nothing goes on the shelf")
        } finally { db.close() }
    }

    @Test fun theCreditedFiguresMatchTheNotes() {
        val db = open()
        try {
            val now = 1_800_000_000_000L
            val b = sell(db, "350600000000301", now)
            CreditNotes.issue(db, b.inv, "price came down", who = "owner", now = now)
            val (n, taxable, tax) = creditedIn(db, now - 86_400_000L, now + 86_400_000L)
            assertEquals(1, n)
            assertTrue(taxable > 0 && tax > 0)
            val note = CreditNotes.list(db, now - 86_400_000L, now + 86_400_000L).first()
            assertEquals(note.taxablePaise, taxable)
            assertEquals(note.taxPaise, tax)
        } finally { db.close() }
    }
}
