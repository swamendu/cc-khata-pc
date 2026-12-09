package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PriceHistoryTest {

    private val file: File = File.createTempFile("cckhata-pricehist", ".db")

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

    private val oct = 1_760_000_000_000L      // a moment in the past
    private val dec = oct + 60L * 86_400_000L

    @Test fun aPriceIsInForceFromTheDayItStarts() {
        val db = open()
        try {
            PriceHistory.record(db, "NOTE 15", mopRupees = 16999.0, effectiveMs = oct)
            val p = PriceHistory.priceOn(db, "NOTE 15", oct)
            assertEquals(1699900L, p?.mopPaise)
            assertNull(PriceHistory.priceOn(db, "NOTE 15", oct - 1), "nothing was in force before it")
        } finally { db.close() }
    }

    @Test fun aNewPriceClosesTheOldOneAndKeepsIt() {
        val db = open()
        try {
            PriceHistory.record(db, "NOTE 15", mopRupees = 16999.0, effectiveMs = oct)
            PriceHistory.record(db, "NOTE 15", mopRupees = 15999.0, effectiveMs = dec)

            assertEquals(1599900L, PriceHistory.priceOn(db, "NOTE 15", dec)?.mopPaise, "the new price now")
            assertEquals(1699900L, PriceHistory.priceOn(db, "NOTE 15", dec - 1)?.mopPaise,
                "and yesterday still answers with yesterday's price")

            val h = PriceHistory.history(db, "NOTE 15")
            assertEquals(2, h.size, "nothing is overwritten")
            assertTrue(h.first().open, "the newest period is still open")
            assertEquals(dec - 1, h.last().validTo, "the old period closes the day before")
        } finally { db.close() }
    }

    @Test fun onlyOnePeriodIsEverOpen() {
        val db = open()
        try {
            PriceHistory.record(db, "NOTE 15", mopRupees = 16999.0, effectiveMs = oct)
            PriceHistory.record(db, "NOTE 15", mopRupees = 16500.0, effectiveMs = oct + 1000)
            PriceHistory.record(db, "NOTE 15", mopRupees = 15999.0, effectiveMs = dec)
            val open = PriceHistory.history(db, "NOTE 15").count { it.open }
            assertEquals(1, open, "a sku can only have one price in force")
        } finally { db.close() }
    }

    @Test fun anUnpricedSkuHasNoHistoryAndNoPrice() {
        val db = open()
        try {
            assertNull(PriceHistory.priceOn(db, "NOT PRICED"))
            assertTrue(PriceHistory.history(db, "NOT PRICED").isEmpty())
        } finally { db.close() }
    }

    @Test fun savingAPriceOnThePriceListDatesIt() {
        val db = open()
        try {
            PriceList.upsert(db, "VIVO Y28", mopRupees = 12499.0)
            val h = PriceHistory.history(db, "VIVO Y28")
            assertEquals(1, h.size, "the price list writes a dated period, not just a row")
            assertEquals(1249900L, h.first().mopPaise)
            assertEquals("manual", h.first().source)
        } finally { db.close() }
    }

    @Test fun aSkuIsRequired() {
        val db = open()
        try {
            var threw = false
            try { PriceHistory.record(db, "  ", mopRupees = 100.0) } catch (e: Exception) { threw = true }
            assertTrue(threw)
        } finally { db.close() }
    }
}
