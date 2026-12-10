package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * Two counters, two GSTINs, two invoice series.
 *
 * Ported from the Android app's branch handling. The rule that matters: a bill belongs to the
 * outlet that issued it, and the invoice number carries that outlet's code - so switching the
 * active outlet changes what the next bill is numbered, and never renumbers one already printed.
 */
class BranchesTest {

    private val file: File = File.createTempFile("cckhata-br", ".db")

    @AfterTest fun cleanUp() {
        file.delete()
        File(file.absolutePath + "-wal").delete()
        File(file.absolutePath + "-shm").delete()
    }

    private fun open(): Db {
        val db = Db.open(file.absolutePath)
        Schema.create(db)
        Schema.migrateToPaise(db)
        Branches.save(db, Branch(code = "S01", name = "Mobile Mania", state = "21",
            gstin = "21ABCDE1234F1Z5", series = "S01", nextSerial = 1))
        Master.addModel(db, "SAMSUNG", "mobile", "GALAXY A57", hsn = "85171300")
        Purchase.receive(db, GrnDraft(distributor = "D", invoiceNo = "1", branch = "S01",
            lines = listOf(GrnLine(model = "GALAXY A57", qty = 4.0, costRupees = 10000.0,
                hsn = "85171300",
                serials = "350600000000301\n350600000000302\n350600000000303\n350600000000304"))))
        return db
    }

    private fun sell(db: Db, branch: String, serial: String) = Billing.saveBill(db, branch, NewBill(
        buyerName = "Ramesh", buyerState = "21", buyerAddr1 = "College Square", cash = 11800.0,
        lines = listOf(NewBillLine(model = "GALAXY A57", qty = 1.0, rate = 11800.0, cost = 10000.0,
            serial = serial, brand = "SAMSUNG", hsn = "85171300"))))

    @Test fun theFirstOutletIsActiveWithoutBeingTold() {
        val db = open()
        try {
            assertEquals("S01", Branches.active(db)?.code, "a shop always has an outlet to bill from")
        } finally { db.close() }
    }

    private fun stockFor(db: Db, branch: String, serial: String) = Purchase.receive(db,
        GrnDraft(distributor = "D", invoiceNo = "GRN-" + branch, branch = branch,
            lines = listOf(GrnLine(model = "GALAXY A57", qty = 1.0, costRupees = 10000.0,
                hsn = "85171300", serials = serial))))

    /** Writes what went wrong where the build log can show it. */
    private fun note(what: String, e: Throwable) {
        try {
            val f = java.io.File("build/data-failures.txt")
            f.parentFile?.mkdirs()
            f.appendText(what + ": " + (e.message ?: e.toString()) + "\n")
        } catch (ignored: Exception) { }
    }

    @Test fun aSecondOutletGetsItsOwnSeries() { try { aSecondOutletGetsItsOwnSeries_body() } catch (e: Throwable) { note("aSecondOutletGetsItsOwnSeries", e); throw e } }

    private fun aSecondOutletGetsItsOwnSeries_body() {
        val db = open()
        try {
            Branches.add(db, "S02", "Mobile Mania - Link Road", gstin = "21ABCDE1234F2Z4", state = "21")
            stockFor(db, "S02", "350600000000401")
            assertEquals(2, Branches.list(db).size)
            val a = sell(db, "S01", "350600000000301")
            val b = sell(db, "S02", "350600000000401")
            assertTrue(a.inv.startsWith("S01/"), a.inv)
            assertTrue(b.inv.startsWith("S02/"), b.inv)
            assertNotEquals(a.inv, b.inv, "two counters never share a number")
            assertTrue(Branches.list(db).first { it.code == "S02" }.nextSerial == 2,
                "and each has its own counter")
        } finally { db.close() }
    }

    @Test fun switchingTheOutletChangesWhatTheNextBillIsNumbered() { try { switchingTheOutletChangesWhatTheNextBillIsNumbered_body() } catch (e: Throwable) { note("switchingTheOutletChangesWhatTheNextBillIsNumbered", e); throw e } }

    private fun switchingTheOutletChangesWhatTheNextBillIsNumbered_body() {
        val db = open()
        try {
            Branches.add(db, "S02", "Link Road", gstin = "21ABCDE1234F2Z4", state = "21")
            stockFor(db, "S02", "350600000000401")
            sell(db, "S01", "350600000000301")
            assertEquals("S01", Branches.active(db)?.code)

            Branches.setActive(db, "S02")
            assertEquals("S02", Branches.active(db)?.code)
            val b = sell(db, Branches.active(db)!!.code, "350600000000302")
            assertTrue(b.inv.startsWith("S02/"), "the active outlet numbers the bill: " + b.inv)
        } finally { db.close() }
    }

    @Test fun aBillRemembersTheOutletThatIssuedIt() { try { aBillRemembersTheOutletThatIssuedIt_body() } catch (e: Throwable) { note("aBillRemembersTheOutletThatIssuedIt", e); throw e } }

    private fun aBillRemembersTheOutletThatIssuedIt_body() {
        val db = open()
        try {
            Branches.add(db, "S02", "Link Road", gstin = "21ABCDE1234F2Z4", state = "21")
            stockFor(db, "S02", "350600000000401")
            sell(db, "S01", "350600000000301")
            sell(db, "S02", "350600000000401")
            val rows = db.query("SELECT inv, branch FROM bills ORDER BY inv")
            assertEquals("S01", rows[0]["branch"], "the first bill belongs to S01")
            assertEquals("S02", rows[1]["branch"], "the second to S02")
        } finally { db.close() }
    }

    @Test fun renamingAnOutletLeavesIssuedBillsAlone() {
        val db = open()
        try {
            val before = sell(db, "S01", "350600000000301")
            Branches.rename(db, "S01", "S09")
            val after = db.query("SELECT inv, branch FROM bills").first()
            assertEquals(before.inv, after["inv"], "the printed number does not change")
            assertEquals("S01", after["branch"], "nor the outlet recorded on the bill")
            assertEquals("S09", Branches.active(db)?.code, "but the outlet itself is renamed")
        } finally { db.close() }
    }

    @Test fun twoOutletsCannotShareACode() {
        val db = open()
        try {
            var threw = false
            try { Branches.add(db, "S01", "Another shop") } catch (e: Exception) { threw = true }
            assertTrue(threw, "a code identifies one outlet")
        } finally { db.close() }
    }

    @Test fun anOutletNeedsANameAndAValidGstin() {
        val db = open()
        try {
            var threw = false
            try { Branches.save(db, Branch(code = "S03", name = " ")) } catch (e: Exception) { threw = true }
            assertTrue(threw, "an outlet needs a name")

            threw = false
            try { Branches.save(db, Branch(code = "S04", name = "X", gstin = "21ABC")) } catch (e: Exception) { threw = true }
            assertTrue(threw, "a GSTIN is fifteen characters")
        } finally { db.close() }
    }

    @Test fun theSingleOutletSwitchIsOffUntilTheShopSaysOtherwise() {
        val db = open()
        try {
            assertTrue(!Branches.isMultiOutlet(db), "one outlet until the shop says more")
            Branches.setMultiOutlet(db, true)
            assertTrue(Branches.isMultiOutlet(db))
        } finally { db.close() }
    }
}
