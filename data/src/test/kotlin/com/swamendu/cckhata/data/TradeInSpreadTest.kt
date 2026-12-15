package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test

/**
 * The spread on a traded handset: the vendor's quote less what the customer was given.
 *
 * The shop sets the customer's price and the vendor's quote comes from the trade group, so the
 * spread is what the shop earns on the introduction - and it is the figure the margin tax is
 * computed on, not the vendor's full quote.
 */
class TradeInSpreadTest {

    private val root: File = File.createTempFile("cckhata-spread", "").also { it.delete(); it.mkdirs() }
    private var n = 0
    private val findings = StringBuilder()

    @AfterTest fun cleanUp() {
        if (findings.isNotEmpty()) {
            File("build/data-failures.txt").apply { parentFile?.mkdirs() }.appendText(findings.toString())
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

    @Test fun theSpreadIsTheVendorQuoteLessTheCustomerCredit() {
        val db = open()
        try {
            TradeIn.record(db, "GALAXY", "356789012345001", 7000.0, "Used", "Ramesh", "9820000001",
                "S01", 1_780_000_000_000L, vendor = "Mobiworld Traders", vendorRateRupees = 8000.0)
            val row = TradeIn.list(db).first()
            if (row.spreadPaise != 100_000L) {
                fail("the spread is not the difference", row.spreadPaise.toString() + " paise")
            }
            if (row.vendor != "Mobiworld Traders") fail("the vendor was not kept", row.vendor)
            if (row.vendorRatePaise != 800_000L) fail("the vendor quote was not kept", row.vendorRatePaise.toString())
        } finally { db.close() }
    }

    @Test fun theTaxFollowsTheSpreadNotTheQuote() {
        val db = open()
        try {
            TradeIn.record(db, "GALAXY", "356789012345002", 7000.0, "Used", "Ramesh", "9820000001",
                "S01", 1_780_000_000_000L, vendor = "V", vendorRateRupees = 8000.0)
            val row = TradeIn.list(db).first()
            // 1,000 margin inclusive of 18% is 847.46 taxable and 152.54 tax
            val taxable = com.swamendu.cckhata.domain.Rule32.taxablePaise(row.vendorRatePaise, row.buybackPaise)
            val tax = com.swamendu.cckhata.domain.Rule32.taxPaise(row.vendorRatePaise, row.buybackPaise)
            if (taxable != 100_000L) fail("the taxable margin is wrong", taxable.toString())
            if (tax != 15_254L) fail("the tax on the margin is wrong", tax.toString())
        } finally { db.close() }
    }

    @Test fun aTradeInWithNoVendorYetHasNoSpread() {
        val db = open()
        try {
            TradeIn.record(db, "GALAXY", "356789012345003", 7000.0, "Used", "Ramesh", "9820000001",
                "S01", 1_780_000_000_000L)
            val row = TradeIn.list(db).first()
            if (row.spreadPaise != -700_000L) {
                fail("an unpriced trade-in must not look profitable", row.spreadPaise.toString())
            }
        } finally { db.close() }
    }
}
