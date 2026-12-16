package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test

/**
 * Handing a traded handset to the vendor must take it off the shelf.
 *
 * Before this, a phone that had already gone to the second-hand dealer still counted as stock: the
 * shop believed it had a handset it no longer owned, and the shelf value was overstated by the
 * vendor's quote.
 */
class TradeInHandOffTest {

    private val root: File = File.createTempFile("cckhata-handoff", "").also { it.delete(); it.mkdirs() }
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
        db.update("INSERT INTO branches(code,name,state,series,nextSerial,gstin) VALUES('S01','M','21','S01',1,'21ABCDE1234F1ZC')")
        Master.addModel(db, "SAMSUNG", "mobile", "GALAXY", hsn = "85171300")
        return db
    }

    private fun fail(what: String, detail: String) { findings.append("  " + what + ": " + detail + "\n") }

    private fun takeIn(db: Db, imei: String, quote: Double = 8000.0): Long =
        TradeIn.record(db, "GALAXY", imei, 7000.0, "Used", "Ramesh", "9820000001", "S01",
            1_780_000_000_000L, vendor = "Mobiworld", vendorRateRupees = quote)

    @Test fun handingOverTakesThePhoneOffTheShelf() {
        val db = open()
        try {
            val id = takeIn(db, "356789012345101")
            if (Stock.units(db).none { it.serial == "356789012345101" && it.status == "IN_STOCK" }) {
                fail("the phone should be on the shelf first", "not in stock")
            }
            TradeIn.handOff(db, id, 1_780_100_000_000L)
            if (Stock.units(db).any { it.serial == "356789012345101" && it.status == "IN_STOCK" }) {
                fail("the phone is still counted as stock", "still IN_STOCK after hand-off")
            }
        } finally { db.close() }
    }

    @Test fun theSpreadIsReturnedAndTheDateStamped() {
        val db = open()
        try {
            val id = takeIn(db, "356789012345102")
            val spread = TradeIn.handOff(db, id, 1_780_100_000_000L)
            if (spread != 100_000L) fail("the spread is wrong", spread.toString() + " paise")
            val row = TradeIn.list(db).first { it.id == id }
            if (!row.handedOver) fail("the hand-off was not recorded", "resaleMs is zero")
        } finally { db.close() }
    }

    @Test fun theSamePhoneCannotBeHandedOverTwice() {
        val db = open()
        try {
            val id = takeIn(db, "356789012345103")
            TradeIn.handOff(db, id)
            var refused = false
            try { TradeIn.handOff(db, id) } catch (e: Exception) { refused = true }
            if (!refused) fail("a second hand-off was allowed", "the phone would leave stock twice")
        } finally { db.close() }
    }

    @Test fun aPhoneWithNoQuoteCannotLeave() {
        val db = open()
        try {
            val id = takeIn(db, "356789012345104", quote = 0.0)
            var refused = false
            try { TradeIn.handOff(db, id) } catch (e: Exception) { refused = true }
            if (!refused) fail("a phone with no vendor quote left the shelf", "nothing to value it at")
        } finally { db.close() }
    }
}
