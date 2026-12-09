package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ShopSettingsTest {

    private val file: File = File.createTempFile("cckhata-shop", ".db")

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
        return db
    }

    private val shop = Shop(
        code = "S01", name = "Mobile Mania", address = "College Square", address2 = "Station Road",
        landmark = "Near Bus Stand", pincode = "753003", phone = "9776172542", email = "shop@x.in",
        gstin = "21ATOHY8756F1Z5", state = "21", upi = "mobilemania@upi", bank = "SBI 12345",
        ifsc = "sbin0001234", jurisdiction = "Cuttack I", defaultTax = 18.0, invoicePrefix = "S01"
    )

    @Test fun theShopRoundTrips() {
        val db = open()
        try {
            ShopSettings.save(db, shop, who = "Ramesh")
            val s = ShopSettings.load(db)
            assertEquals("Mobile Mania", s?.name)
            assertEquals("Station Road", s?.address2)
            assertEquals("Near Bus Stand", s?.landmark)
            assertEquals("753003", s?.pincode)
            assertEquals("mobilemania@upi", s?.upi)
            assertEquals("SBIN0001234", s?.ifsc, "an IFSC is stored upper case")
            assertEquals("Cuttack I", s?.jurisdiction)
            assertEquals(18.0, s?.defaultTax)
        } finally { db.close() }
    }

    @Test fun savingTheShopIsRecorded() {
        val db = open()
        try {
            ShopSettings.save(db, shop, who = "Ramesh")
            val log = ShopSettings.changes(db)
            assertEquals(1, log.size)
            assertEquals("Ramesh", log.first().who)
            assertEquals("shop", log.first().action)
            assertEquals("Mobile Mania", log.first().detail)
        } finally { db.close() }
    }

    @Test fun savingTwiceWithNoChangeRecordsNothing() {
        val db = open()
        try {
            ShopSettings.save(db, shop, who = "Ramesh")
            val changed = ShopSettings.save(db, shop, who = "Ramesh")
            assertFalse(changed, "an unchanged save is not a change")
            assertEquals(1, ShopSettings.changes(db).size, "and must not pad the log")
        } finally { db.close() }
    }

    @Test fun aGstinFromAnotherStateIsRefused() {
        val db = open()
        try {
            var threw = false
            try { ShopSettings.save(db, shop.copy(state = "19")) } catch (e: Exception) { threw = true }
            assertTrue(threw, "a GSTIN registered in 21 cannot be saved as 19")
        } finally { db.close() }
    }

    @Test fun aShortGstinIsRefused() {
        val db = open()
        try {
            var threw = false
            try { ShopSettings.save(db, shop.copy(gstin = "21ABC")) } catch (e: Exception) { threw = true }
            assertTrue(threw)
        } finally { db.close() }
    }

    @Test fun anImpossibleTaxRateIsRefused() {
        val db = open()
        try {
            var threw = false
            try { ShopSettings.save(db, shop.copy(defaultTax = 150.0)) } catch (e: Exception) { threw = true }
            assertTrue(threw, "a default tax of 150% is not a tax")
        } finally { db.close() }
    }

    @Test fun aShopWithNoGstinStillSaves() {
        val db = open()
        try {
            ShopSettings.save(db, shop.copy(gstin = "", state = ""))
            assertEquals("", ShopSettings.load(db)?.gstin, "an unregistered shop is allowed")
        } finally { db.close() }
    }

    @Test fun theTableCountsTellYouWhatIsInTheDatabase() {
        val db = open()
        try {
            val counts = ShopSettings.tableCounts(db).toMap()
            assertEquals(0, counts["distributors"], "an empty table counts zero, not an error")
            assertTrue(counts.containsKey("bills"))
            assertTrue(counts.containsKey("units"))
            assertEquals(0, counts["bills"])
        } finally { db.close() }
    }
}
