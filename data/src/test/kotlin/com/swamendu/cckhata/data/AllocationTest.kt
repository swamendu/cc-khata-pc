package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test

/**
 * Money settles the bill it is applied to, and the shop can prove which one.
 *
 * Sections 59 to 61 of the Indian Contract Act put the customer's choice first and the shop's
 * second; oldest-first is only the fallback. So the app suggests, the operator confirms, and every
 * application is logged.
 */
class AllocationTest {

    private val root: File = File.createTempFile("cckhata-alloc", "").also { it.delete(); it.mkdirs() }
    private var n = 0
    private val findings = StringBuilder()

    @AfterTest fun cleanUp() {
        if (findings.isNotEmpty()) {
            File("build/data-failures.txt").apply { parentFile?.mkdirs() }.appendText(findings.toString())
        }
        root.deleteRecursively()
    }

    private fun fail(what: String, detail: String) { findings.append("  " + what + ": " + detail + "\n") }

    private fun open(): Db {
        n++
        val db = Db.open(File(root, "shop$n.db").absolutePath)
        Schema.create(db); Schema.migrateToPaise(db)
        db.update("INSERT INTO branches(code,name,state,series,nextSerial,gstin) VALUES('S01','M','21','S01',1,'21ABCDE1234F1Z5')")
        return db
    }

    /** A bill for a named buyer, dated, with nothing paid. */
    private fun bill(db: Db, inv: String, buyer: String, rupees: Long, ms: Long) {
        db.update(
            """INSERT INTO bills(ms, quote, inv, date, payMode, buyer, bphone, total, taxable, tax,
               paid, balance, branch, series, lines, cancelled)
               VALUES(?,0,?,'01/06/2026','Cash',?,'9820000001',?,?,0,0,?, 'S01','S01','[]',0)""",
            ms, inv, buyer, rupees * 100, rupees * 100, rupees * 100
        )
    }

    @Test fun theOldestBillIsSuggestedButNotApplied() {
        val db = open()
        try {
            bill(db, "S01/2627/00101", "Ramesh", 5_000, 1_780_000_000_000L)
            bill(db, "S01/2627/00102", "Ramesh", 8_000, 1_780_500_000_000L)
            val suggestion = Allocation.suggestOldest(db, "Ramesh")
            if (suggestion?.inv != "S01/2627/00101") fail("the oldest was not suggested", suggestion?.inv ?: "none")
            // nothing changed just by asking
            val still = Allocation.openBills(db, "Ramesh").first()
            if (still.balancePaise != 500_000L) fail("asking applied the money", still.balancePaise.toString())
        } finally { db.close() }
    }

    @Test fun applyingToANamedBillLeavesTheOthersAlone() {
        val db = open()
        try {
            bill(db, "S01/2627/00111", "Ramesh", 5_000, 1_780_000_000_000L)
            bill(db, "S01/2627/00112", "Ramesh", 8_000, 1_780_500_000_000L)
            Allocation.apply(db, "S01/2627/00112", 300_000L, "swamendu", "he said it was for this one")
            val open = Allocation.openBills(db, "Ramesh").associateBy { it.inv }
            if (open["S01/2627/00112"]?.balancePaise != 500_000L) {
                fail("the named bill did not come down", open["S01/2627/00112"]?.balancePaise.toString())
            }
            if (open["S01/2627/00111"]?.balancePaise != 500_000L) {
                fail("another bill changed", open["S01/2627/00111"]?.balancePaise.toString())
            }
        } finally { db.close() }
    }

    @Test fun moreThanTheBillOwesIsRefused() {
        val db = open()
        try {
            bill(db, "S01/2627/00121", "Ramesh", 5_000, 1_780_000_000_000L)
            var refused = false
            try { Allocation.apply(db, "S01/2627/00121", 600_000L) } catch (e: Exception) { refused = true }
            if (!refused) fail("an over-payment was accepted", "the excess should be an advance, not a bill credit")
        } finally { db.close() }
    }

    @Test fun everyApplicationIsWrittenDown() {
        val db = open()
        try {
            bill(db, "S01/2627/00131", "Ramesh", 5_000, 1_780_000_000_000L)
            Allocation.apply(db, "S01/2627/00131", 100_000L, "swamendu", "first instalment")
            Allocation.apply(db, "S01/2627/00131", 100_000L, "swamendu", "second instalment")
            val log = Allocation.events(db, "S01/2627/00131")
            if (log.size != 2) fail("the log does not show both", log.size.toString() + " entries")
            if (log.none { it.contains("first instalment") }) fail("the reason was not kept", log.toString())
        } finally { db.close() }
    }
}
