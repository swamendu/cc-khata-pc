package com.swamendu.cckhata.data

import com.swamendu.cckhata.domain.Discount
import com.swamendu.cckhata.domain.Role
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test

/**
 * A discount the outlet manager is not allowed to give himself.
 *
 * The shop names a discount by its ex-GST rate. Four per cent off the taxable value of an
 * 18%-inclusive ₹18,000 is ₹17,307.69 - which is 3.85% off what the customer pays. Both figures
 * are shown, because an owner approving "4%" needs to know he gave 3.85% of the rupee.
 */
class DiscountApprovalTest {

    private val root: File = File.createTempFile("cckhata-disc", "").also { it.delete(); it.mkdirs() }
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
        return db
    }

    @Test fun fourPercentOffTaxableIsNotFourPercentOffTheRupee() {
        // 18000 / 1.18 / 1.04 * 1.18 = 17307.6923
        val price = Discount.pricePaise(1_800_000L, 4.0, 18.0)
        if (price != 1_730_769L) fail("the formula moved", com.swamendu.cckhata.domain.Paise(price).format())
        val eff = Discount.effectivePercent(1_800_000L, price)
        if (Math.abs(eff - 3.846) > 0.01) fail("the effective discount is not 3.85%", eff.toString())
        // and it is emphatically not the multiply-by-0.96 answer
        if (price == 1_728_000L) fail("the formula became x0.96", "17280")
    }

    @Test fun theTaxableValueIsThePriceLessItsTax() {
        // 1730769 / 1.18 = 1466753.39. Recomputing the taxable from an already-rounded gross can
        // land a paisa either side of the figure the formula produced on the way in, so the check
        // allows one paisa - it is not a licence for more.
        val taxable = Discount.taxablePaise(1_730_769L, 18.0)
        if (Math.abs(taxable - 1_466_754L) > 1L) {
            fail("taxable value wrong", taxable.toString())
        }
        val tax = 1_730_769L - taxable
        if (Math.abs(tax - 264_015L) > 1L) fail("the tax inside the price is wrong", tax.toString())
    }

    @Test fun anOutletManagerMayNotApproveHisOwnDiscount() {
        val db = open()
        try {
            val id = Discounts.request(db, 1L, "S01", "GALAXY", "3506000000001", 1_800_000L, 1_730_769L, "Outlet manager")
            var refused = false
            try { Discounts.decide(db, id, true, "Outlet manager", Role.MANAGER) } catch (e: Exception) { refused = true }
            if (!refused) fail("an outlet manager approved his own discount", "the gate is open")
        } finally { db.close() }
    }

    @Test fun theOwnerOrAClusterManagerMayApprove() {
        val db = open()
        try {
            val a = Discounts.request(db, 1L, "S01", "GALAXY", "1", 1_800_000L, 1_730_769L, "OM")
            Discounts.decide(db, a, true, "Owner", Role.OWNER)
            if (Discounts.ceilingPaise(db, 1L) != 1_730_769L) fail("the owner's approval did not become a ceiling", "")

            val b = Discounts.request(db, 2L, "S01", "GALAXY", "2", 1_800_000L, 1_730_769L, "OM")
            Discounts.decide(db, b, true, "Cluster", Role.CLUSTER_MANAGER)
            if (Discounts.ceilingPaise(db, 2L) != 1_730_769L) fail("a cluster manager could not approve", "")
        } finally { db.close() }
    }

    @Test fun aDeclinedPriceLeavesNoCeiling() {
        val db = open()
        try {
            val id = Discounts.request(db, 1L, "S01", "GALAXY", "1", 1_800_000L, 1_730_769L, "OM")
            Discounts.decide(db, id, false, "Owner", Role.OWNER, "too low")
            if (Discounts.ceilingPaise(db, 1L) != null) fail("a declined price still has a ceiling", "")
        } finally { db.close() }
    }

    @Test fun anApprovalExpires() {
        val db = open()
        try {
            val base = 1_780_000_000_000L
            val id = Discounts.request(db, 1L, "S01", "GALAXY", "1", 1_800_000L, 1_730_769L, "OM", base)
            Discounts.decide(db, id, true, "Owner", Role.OWNER, "", base)
            if (Discounts.ceilingPaise(db, 1L, base + 29 * 60_000L) == null) fail("it expired too early", "")
            if (Discounts.ceilingPaise(db, 1L, base + 31 * 60_000L) != null) {
                fail("a 30-minute approval survived past 30 minutes", "the counter could reuse it all day")
            }
        } finally { db.close() }
    }

    @Test fun aDiscountAboveHalfIsRefusedAsAMistake() {
        val db = open()
        try {
            var refused = false
            try { Discounts.request(db, 1L, "S01", "G", "1", 1_800_000L, 500_000L, "OM") } catch (e: Exception) { refused = true }
            if (!refused) fail("half the list price was accepted as a discount", "")
        } finally { db.close() }
    }

    @Test fun askingAboveTheListPriceIsRefused() {
        val db = open()
        try {
            var refused = false
            try { Discounts.request(db, 1L, "S01", "G", "1", 1_800_000L, 1_900_000L, "OM") } catch (e: Exception) { refused = true }
            if (!refused) fail("a price above the list was called a discount", "")
        } finally { db.close() }
    }
}
