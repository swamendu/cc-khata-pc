package com.swamendu.cckhata.data

import com.swamendu.cckhata.domain.Role
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test

/**
 * The floor prepares, the counter decides.
 *
 * A staff member or a brand's sales rep builds a quote on a phone; the manager at the counter opens
 * it, may change the price even over a discount the rep already gave, and only then does it become
 * an invoice. A quote never takes an invoice number, so the GST series is never at risk.
 */
class QuoteFlowTest {

    private val root: File = File.createTempFile("cckhata-quote", "").also { it.delete(); it.mkdirs() }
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
        db.update("INSERT INTO branches(code,name,state,series,nextSerial,gstin) VALUES('S01','M','21','S01',1,'21ABCDE1234F1ZC')")
        db.update("INSERT INTO branches(code,name,state,series,nextSerial,gstin) VALUES('S12','M12','21','S12',1,'21ABCDE1234F1ZC')")
        return db
    }

    private fun aQuote(db: Db, outlet: String = "S01", rupees: Double = 18000.0): Long =
        Quotes.create(db, outlet, "21ABCDE1234F1ZC", "Rehan (rep)", "Ramesh", "9820000001", rupees)

    @Test fun theLifeOfAQuote() {
        val db = open()
        try {
            val id = aQuote(db)
            val draft = Quotes.list(db, "S01").first { it.id == id }
            if (draft.state != Quotes.State.DRAFT) fail("a new quote is not a draft", draft.state.name)
            if (!draft.ref.startsWith("Q")) fail("a quote has no reference", draft.ref)

            Quotes.push(db, id, "Rehan (rep)", "S01")
            if (Quotes.atCounter(db, "S01").none { it.id == id }) fail("it did not reach the counter", "")

            Quotes.setPrice(db, id, 19500.0, "Manager", Role.MANAGER, "S01")
            val repriced = Quotes.list(db, "S01").first { it.id == id }
            if (repriced.finalRupees != 19500.0) fail("the manager's price was not kept", repriced.finalRupees.toString())
            if (repriced.quotedRupees != 18000.0) fail("the rep's original was overwritten", repriced.quotedRupees.toString())

            Quotes.invoice(db, id, "S01/2627/00001", "Manager", "S01")
            val done = Quotes.list(db, "S01").first { it.id == id }
            if (done.state != Quotes.State.INVOICED) fail("it did not become an invoice", done.state.name)
            if (done.inv != "S01/2627/00001") fail("the bill it became was not recorded", done.inv)
        } finally { db.close() }
    }

    @Test fun aCashierMayNotChangeAPrice() {
        val db = open()
        try {
            val id = aQuote(db)
            Quotes.push(db, id, "rep", "S01")
            var refused = false
            try { Quotes.setPrice(db, id, 15000.0, "Cashier", Role.CASHIER, "S01") } catch (e: Exception) { refused = true }
            if (!refused) fail("a cashier changed a price", "the role gate is open")
        } finally { db.close() }
    }

    @Test fun oneOutletCannotTouchAnotherOutletsQuote() {
        val db = open()
        try {
            val id = aQuote(db, outlet = "S12")
            var refused = false
            try { Quotes.push(db, id, "rep at S01", "S01") } catch (e: Exception) { refused = true }
            if (!refused) fail("outlet S01 pushed outlet S12's quote", "the outlet rule is open")
            var refusedInvoice = false
            try { Quotes.invoice(db, id, "S01/2627/00001", "Manager", "S01") } catch (e: Exception) { refusedInvoice = true }
            if (!refusedInvoice) fail("outlet S01 invoiced outlet S12's quote", "the outlet rule is open")
        } finally { db.close() }
    }

    @Test fun aDraftCannotBeInvoicedWithoutReachingTheCounter() {
        val db = open()
        try {
            val id = aQuote(db)
            var refused = false
            try { Quotes.invoice(db, id, "S01/2627/00001", "Manager", "S01") } catch (e: Exception) { refused = true }
            if (!refused) fail("a draft was invoiced straight from the floor", "the counter step was skipped")
        } finally { db.close() }
    }

    @Test fun aParkedQuoteIsNotDeletedAndCanStillBeInvoiced() {
        val db = open()
        try {
            val id = aQuote(db)
            Quotes.push(db, id, "rep", "S01")
            Quotes.park(db, id, "Manager", "customer went to think", "S01")
            val parked = Quotes.list(db, "S01").first { it.id == id }
            if (parked.state != Quotes.State.PARKED) fail("the quote was not parked", parked.state.name)
            Quotes.invoice(db, id, "S01/2627/00002", "Manager", "S01")
            val done = Quotes.list(db, "S01").first { it.id == id }
            if (done.state != Quotes.State.INVOICED) fail("a parked quote could not be invoiced when he came back", done.state.name)
        } finally { db.close() }
    }

    @Test fun anExpiredQuoteCannotBeInvoiced() {
        val db = open()
        try {
            val id = aQuote(db)
            Quotes.push(db, id, "rep", "S01")
            Quotes.expire(db, id, "system", "S01")
            var refused = false
            try { Quotes.invoice(db, id, "S01/2627/00003", "Manager", "S01") } catch (e: Exception) { refused = true }
            if (!refused) fail("an expired quote was invoiced", "the handset may already be sold")
        } finally { db.close() }
    }

    @Test fun theHistoryKeepsBothPrices() {
        val db = open()
        try {
            val id = aQuote(db, rupees = 18000.0)
            Quotes.push(db, id, "rep", "S01")
            Quotes.setPrice(db, id, 19500.0, "Manager", Role.MANAGER, "S01")
            val log = Quotes.history(db, id)
            if (log.none { it.contains("18000") && it.contains("19500") }) {
                fail("the price change is not in the history", log.joinToString(" | ").take(200))
            }
        } finally { db.close() }
    }

    @Test fun aManagerMayCancelAnyQuoteAtHisOutlet() {
        val db = open()
        try {
            val id = aQuote(db)
            Quotes.push(db, id, "rep", "S01")
            Quotes.cancel(db, id, "Manager", Role.MANAGER, "customer bought elsewhere", "S01")
            val q = Quotes.list(db, "S01").first { it.id == id }
            if (q.state != Quotes.State.CANCELLED) fail("the manager could not cancel", q.state.name)
            if (Quotes.list(db, "S01").none { it.id == id }) fail("the cancelled quote was deleted", "it must stay")
        } finally { db.close() }
    }

    @Test fun aPersonOnTheFloorMayCancelOnlyHisOwnQuote() {
        val db = open()
        try {
            val mine = aQuote(db)
            Quotes.cancel(db, mine, "Rehan (rep)", Role.CASHIER, "customer walked", "S01")
            val q = Quotes.list(db, "S01").first { it.id == mine }
            if (q.state != Quotes.State.CANCELLED) fail("a rep could not cancel his own quote", q.state.name)

            val someoneElses = Quotes.create(db, "S01", "21ABCDE1234F1ZC", "Other rep", "Sita", "9820000002", 9000.0)
            var refused = false
            try { Quotes.cancel(db, someoneElses, "Rehan (rep)", Role.CASHIER, "not mine", "S01") } catch (e: Exception) { refused = true }
            if (!refused) fail("a rep cancelled another person's quote", "the ownership gate is open")
        } finally { db.close() }
    }

    @Test fun aCancellationNeedsAReason() {
        val db = open()
        try {
            val id = aQuote(db)
            var refused = false
            try { Quotes.cancel(db, id, "Manager", Role.MANAGER, "  ", "S01") } catch (e: Exception) { refused = true }
            if (!refused) fail("a quote was cancelled with no reason", "why was this cancelled?")
        } finally { db.close() }
    }

    @Test fun aCancelledQuoteCannotBeInvoiced() {
        val db = open()
        try {
            val id = aQuote(db)
            Quotes.push(db, id, "rep", "S01")
            Quotes.cancel(db, id, "Manager", Role.MANAGER, "dead", "S01")
            var refused = false
            try { Quotes.invoice(db, id, "S01/2627/00009", "Manager", "S01") } catch (e: Exception) { refused = true }
            if (!refused) fail("a cancelled quote was invoiced", "it must not become a bill")
        } finally { db.close() }
    }

    @Test fun anInvoicedQuoteCannotBeCancelled() {
        val db = open()
        try {
            val id = aQuote(db)
            Quotes.push(db, id, "rep", "S01")
            Quotes.invoice(db, id, "S01/2627/00010", "Manager", "S01")
            var refused = false
            try { Quotes.cancel(db, id, "Manager", Role.MANAGER, "too late", "S01") } catch (e: Exception) { refused = true }
            if (!refused) fail("an invoiced quote was cancelled", "credit the bill instead")
        } finally { db.close() }
    }

    @Test fun oneOutletCannotCancelAnotherOutletsQuote() {
        val db = open()
        try {
            val id = aQuote(db, outlet = "S12")
            var refused = false
            try { Quotes.cancel(db, id, "Manager", Role.MANAGER, "wrong outlet", "S01") } catch (e: Exception) { refused = true }
            if (!refused) fail("outlet S01 cancelled outlet S12's quote", "the outlet rule is open")
        } finally { db.close() }
    }

    @Test fun aQuoteBecomesARealBillWithTheManagersPrice() {
        val db = open()
        try {
            Purchase.receive(db, GrnDraft(distributor = "Mobiworld", invoiceNo = "Q1", branch = "S01",
                date = "01/06/2026", lines = listOf(GrnLine(model = "GALAXY", qty = 1.0,
                    costRupees = 10000.0, hsn = "85171300", serials = "3506000000201"))))
            Master.addModel(db, "SAMSUNG", "mobile", "GALAXY", hsn = "85171300")
            val id = Quotes.create(db, "S01", "21ABCDE1234F1ZC", "Rehan (rep)", "Ramesh", "9820000001",
                18000.0, 1_780_000_000_000L,
                lines = listOf(NewBillLine(model = "GALAXY", qty = 1.0, rate = 18000.0,
                    cost = 10000.0, serial = "3506000000201", hsn = "85171300")))
            Quotes.push(db, id, "Rehan (rep)", "S01")
            Quotes.setPrice(db, id, 19500.0, "Manager", Role.MANAGER, "S01")
            val inv = Quotes.toBill(db, id, "Manager", "S01", 1_780_000_000_000L)

            if (!inv.contains("/")) fail("no invoice number came back", inv)
            val q = Quotes.list(db, "S01").first { it.id == id }
            if (q.state != Quotes.State.INVOICED) fail("the quote did not become an invoice", q.state.name)
            if (q.inv != inv) fail("the quote does not remember the bill it became", q.inv)

            val bill = BillView.byInv(db, inv) ?: error("the bill was not written: " + inv)
            val grand = bill.totalPaise / 100.0
            if (Math.abs(grand - 19500.0) > 1.0) {
                fail("the customer was not charged the manager's price", grand.toString() + " instead of 19500")
            }
            val shelf = db.query("SELECT COUNT(*) AS n FROM units WHERE status='IN_STOCK'").firstOrNull()
                ?.get("n") as? Number
            if ((shelf?.toInt() ?: 0) != 0) fail("the handset did not leave the shelf", shelf.toString())
        } finally { db.close() }
    }

    @Test fun aQuoteWithNoItemsCannotBecomeABill() {
        val db = open()
        try {
            val id = aQuote(db)
            Quotes.push(db, id, "rep", "S01")
            var refused = false
            try { Quotes.toBill(db, id, "Manager", "S01") } catch (e: Exception) { refused = true }
            if (!refused) fail("an empty quote was billed", "a bill with nothing on it")
        } finally { db.close() }
    }

    @Test fun aParkedQuoteLetsGoOfItsHandsetAfterTheHold() {
        val db = open()
        try {
            val day = 86_400_000L
            val base = 1_780_000_000_000L
            val id = Quotes.create(db, "S01", "21ABCDE1234F1ZC", "rep", "Ramesh", "9820000001", 18000.0, base)
            Quotes.push(db, id, "rep", "S01")
            Quotes.park(db, id, "Manager", "thinking", "S01", base)

            // one hour inside a 48-hour hold: still waiting
            val early = Quotes.expireDue(db, base + 47 * 3_600_000L, 48)
            if (early.isNotEmpty()) fail("a quote expired inside its hold", early.joinToString(","))
            if (Quotes.list(db, "S01").first { it.id == id }.state != Quotes.State.PARKED) {
                fail("the quote left PARKED too soon", "")
            }

            // one hour past it: released
            val late = Quotes.expireDue(db, base + 49 * 3_600_000L, 48)
            if (late.isEmpty()) fail("a quote held past the limit did not expire", "the handset stays blocked")
            if (Quotes.list(db, "S01").first { it.id == id }.state != Quotes.State.EXPIRED) {
                fail("the quote did not reach EXPIRED", "")
            }
            if (day > 0L && Quotes.list(db, "S01").none { it.id == id }) fail("the expired quote was deleted", "")
        } finally { db.close() }
    }

    @Test fun theShopSetsItsOwnHold() {
        val db = open()
        try {
            if (Quotes.Hold.hours(db) != 48) fail("the default hold is not 48 hours", Quotes.Hold.hours(db).toString())
            Quotes.Hold.setHours(db, 24)
            if (Quotes.Hold.hours(db) != 24) fail("the shop could not change its hold", Quotes.Hold.hours(db).toString())
            var refused = false
            try { Quotes.Hold.setHours(db, 0) } catch (e: Exception) { refused = true }
            if (!refused) fail("a zero-hour hold was accepted", "it would expire every quote at once")
        } finally { db.close() }
    }

    @Test fun anInvoicedQuoteIsNeverExpired() {
        val db = open()
        try {
            val id = aQuote(db)
            Quotes.push(db, id, "rep", "S01")
            Quotes.invoice(db, id, "S01/2627/00020", "Manager", "S01")
            val far = 1_780_000_000_000L + 400L * 86_400_000L
            Quotes.expireDue(db, far, 1)
            if (Quotes.list(db, "S01").first { it.id == id }.state != Quotes.State.INVOICED) {
                fail("an invoiced quote was expired", "the bill would vanish from the counter")
            }
        } finally { db.close() }
    }
}
