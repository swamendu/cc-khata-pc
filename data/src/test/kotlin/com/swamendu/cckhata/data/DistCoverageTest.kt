package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Which distributor supplies which brand.
 *
 * Two distributors may both carry Samsung - one the phones, one the appliances - which is why the
 * categories are part of the record and not a detail.
 */
class DistCoverageTest {

    private val file: File = File.createTempFile("cckhata-cov", ".db")

    @AfterTest fun cleanUp() {
        file.delete()
        File(file.absolutePath + "-wal").delete()
        File(file.absolutePath + "-shm").delete()
    }

    private fun open(): Db {
        val db = Db.open(file.absolutePath)
        Schema.create(db)
        Schema.migrateToPaise(db)
        db.update("INSERT INTO brands(name) VALUES('SAMSUNG'),('VIVO'),('OPPO')")
        return db
    }

    @Test fun aDistributorCoversABrand() {
        val db = open()
        try {
            DistBrands.set(db, "Mobiworld", "SAMSUNG", "mobile")
            assertEquals(listOf("SAMSUNG" to "mobile"), DistBrands.brandsOf(db, "Mobiworld"))
            assertEquals(listOf("mobile"), DistBrands.categoriesOf(db, "Mobiworld", "SAMSUNG"))
        } finally { db.close() }
    }

    @Test fun twoDistributorsCanCarryTheSameBrandInDifferentCategories() {
        val db = open()
        try {
            DistBrands.set(db, "Mobiworld", "SAMSUNG", "mobile")
            DistBrands.set(db, "Homeline", "SAMSUNG", "appliance,tv")
            assertEquals(listOf("mobile"), DistBrands.categoriesOf(db, "Mobiworld", "SAMSUNG"))
            assertEquals(listOf("appliance", "tv"), DistBrands.categoriesOf(db, "Homeline", "SAMSUNG"))
            assertEquals(2, DistBrands.distributorsFor(db, "SAMSUNG").size, "both supply the brand")
        } finally { db.close() }
    }

    @Test fun settingTheSameBrandAgainReplacesItRatherThanDuplicating() {
        val db = open()
        try {
            DistBrands.set(db, "Mobiworld", "SAMSUNG", "mobile")
            DistBrands.set(db, "Mobiworld", "SAMSUNG", "mobile,tablet")
            assertEquals(1, DistBrands.brandsOf(db, "Mobiworld").size, "one line per brand")
            assertEquals(listOf("mobile", "tablet"), DistBrands.categoriesOf(db, "Mobiworld", "SAMSUNG"))
        } finally { db.close() }
    }

    @Test fun aBrandCanBeTakenAway() {
        val db = open()
        try {
            DistBrands.set(db, "Mobiworld", "SAMSUNG", "mobile")
            DistBrands.remove(db, "Mobiworld", "SAMSUNG")
            assertTrue(DistBrands.brandsOf(db, "Mobiworld").isEmpty())
        } finally { db.close() }
    }

    @Test fun theBrandNameIsStoredInCapitalsWhateverWasTyped() {
        val db = open()
        try {
            DistBrands.set(db, "Mobiworld", " vivo ", "mobile")
            assertEquals("VIVO", DistBrands.brandsOf(db, "Mobiworld").first().first)
        } finally { db.close() }
    }

    @Test fun aDistributorWithNoBrandAndABrandWithNoDistributorAreBothVisible() {
        val db = open()
        try {
            DistBrands.set(db, "Mobiworld", "SAMSUNG", "mobile")
            assertEquals(listOf("OPPO", "VIVO"), DistBrands.uncovered(db),
                "the brands nobody supplies are the ones that cannot be received")
            DistBrands.set(db, "Mobiworld", "VIVO", "mobile")
            assertEquals(listOf("OPPO"), DistBrands.uncovered(db))
        } finally { db.close() }
    }

    @Test fun anEmptyDistributorOrBrandIsRefused() {
        val db = open()
        try {
            var threw = false
            try { DistBrands.set(db, "", "SAMSUNG") } catch (e: Exception) { threw = true }
            assertTrue(threw, "say which distributor")
            threw = false
            try { DistBrands.set(db, "Mobiworld", "  ") } catch (e: Exception) { threw = true }
            assertTrue(threw, "say which brand")
        } finally { db.close() }
    }

    @Test fun theWholeCoverageCanBeListed() {
        val db = open()
        try {
            DistBrands.set(db, "Mobiworld", "SAMSUNG", "mobile")
            DistBrands.set(db, "Homeline", "SAMSUNG", "appliance")
            DistBrands.set(db, "Mobiworld", "VIVO", "mobile")
            val all = DistBrands.all(db)
            assertEquals(3, all.size)
            assertEquals("Homeline", all.first().first, "grouped by distributor, then brand")
            assertEquals(listOf("Homeline", "Mobiworld"), DistBrands.distributors(db))
        } finally { db.close() }
    }
}
