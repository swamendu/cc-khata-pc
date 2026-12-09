package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HsnRatesTest {

    private val file: File = File.createTempFile("cckhata-hsn", ".db")

    @AfterTest fun cleanUp() {
        file.delete()
        File(file.absolutePath + "-wal").delete()
        File(file.absolutePath + "-shm").delete()
    }

    private fun open(): Db {
        val db = Db.open(file.absolutePath)
        Schema.create(db)
        Schema.migrateToPaise(db)
        return db
    }

    private val oct = 1_760_000_000_000L
    private val dec = oct + 60L * 86_400_000L

    @Test fun aCodeWithNoRateOnRecordSaysSo() {
        val db = open()
        try {
            assertNull(HsnRates.rateOn(db, "85171300"),
                "null is the honest answer - 18 here would be a guess, not a rate")
            assertEquals(18.0, HsnRates.rateOr(db, "85171300"), "the caller may still fall back")
        } finally { db.close() }
    }

    @Test fun aRateIsInForceFromItsDate() {
        val db = open()
        try {
            HsnRates.setRate(db, "85171300", 18.0, oct)
            assertEquals(18.0, HsnRates.rateOn(db, "85171300", oct))
            assertNull(HsnRates.rateOn(db, "85171300", oct - 1), "nothing was in force before it")
        } finally { db.close() }
    }

    @Test fun aRateChangeClosesTheOldOneAndKeepsIt() {
        val db = open()
        try {
            HsnRates.setRate(db, "85171300", 18.0, oct)
            HsnRates.setRate(db, "85171300", 28.0, dec)
            assertEquals(28.0, HsnRates.rateOn(db, "85171300", dec), "the new rate now")
            assertEquals(18.0, HsnRates.rateOn(db, "85171300", dec - 1), "and yesterday keeps yesterday's rate")
            val h = HsnRates.history(db, "85171300")
            assertEquals(2, h.size)
            assertEquals(dec - 1, h.last().validTo)
            assertEquals(1, h.count { it.open }, "only one rate is ever in force")
        } finally { db.close() }
    }

    @Test fun settingTheSameRateTwiceForADateDoesNotOpenTwoRows() {
        val db = open()
        try {
            HsnRates.setRate(db, "85171300", 18.0, dec)
            HsnRates.setRate(db, "85171300", 18.0, dec)
            assertEquals(1, HsnRates.history(db, "85171300").count { it.open })
        } finally { db.close() }
    }

    @Test fun anImpossibleRateIsRefused() {
        val db = open()
        try {
            var threw = false
            try { HsnRates.setRate(db, "85171300", 250.0) } catch (e: Exception) { threw = true }
            assertTrue(threw, "a GST rate is between 0 and 100")

            threw = false
            try { HsnRates.setRate(db, "  ", 18.0) } catch (e: Exception) { threw = true }
            assertTrue(threw, "a rate needs a code")
        } finally { db.close() }
    }

    @Test fun theScreenCanListCodesBilledWithoutARate() {
        val db = open()
        try {
            db.update("INSERT INTO branches(code,name,state,series,nextSerial,gstin) VALUES('S01','M','21','S01',1,'21X')")
            Master.addModel(db, "SAMSUNG", "mobile", "GALAXY A57", hsn = "85171300")
            Purchase.receive(db, GrnDraft(distributor = "D", invoiceNo = "1", branch = "S01",
                lines = listOf(GrnLine(model = "GALAXY A57", qty = 1.0, costRupees = 10000.0,
                    hsn = "85171300", serials = "350600000000301"))))
            Billing.saveBill(db, "S01", NewBill(cash = 11800.0, lines = listOf(
                NewBillLine(model = "GALAXY A57", qty = 1.0, rate = 11800.0, cost = 10000.0,
                    serial = "350600000000301", brand = "SAMSUNG", hsn = "85171300", gstRate = 18.0))))

            val now = System.currentTimeMillis()
            assertEquals(listOf("85171300"), HsnRates.unratedCodes(db, 0L, now + 86_400_000L),
                "billed, but no rate on record")

            HsnRates.setRate(db, "85171300", 18.0, 0L)
            assertTrue(HsnRates.unratedCodes(db, 0L, now + 86_400_000L).isEmpty(),
                "once a rate is on record the code is no longer a warning")
        } finally { db.close() }
    }

    @Test fun theCurrentListShowsWhatIsInForce() {
        val db = open()
        try {
            HsnRates.setRate(db, "85171300", 18.0)
            HsnRates.setRate(db, "39269099", 18.0)
            assertEquals(listOf("39269099", "85171300"), HsnRates.current(db).map { it.hsn }.sorted())
        } finally { db.close() }
    }
}
