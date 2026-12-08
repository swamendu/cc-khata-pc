package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MasterTest {

    private val file: File = File.createTempFile("cckhata-master", ".db")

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

    @Test fun aBrandIsStoredOnceAndUpperCase() {
        val db = open()
        try {
            Master.addBrand(db, "redmi")
            Master.addBrand(db, "REDMI")
            Master.addBrand(db, "Samsung")
            assertEquals(listOf("REDMI", "SAMSUNG"), Master.brands(db), "the same brand twice is one brand")
        } finally { db.close() }
    }

    @Test fun aCategoryIsLowerCased() {
        val db = open()
        try {
            Master.addCategory(db, "Mobile")
            Master.addCategory(db, "mobile")
            assertEquals(listOf("mobile"), Master.categories(db))
        } finally { db.close() }
    }

    @Test fun aModelCarriesItsHsnTaxAndWarranty() {
        val db = open()
        try {
            Master.addModel(db, "redmi", "mobile", "note 15", hsn = "8517", gstRate = 18.0, warrantyMonths = 12)
            val m = Master.model(db, "REDMI", "NOTE 15")
            assertEquals("REDMI", m?.brand)
            assertEquals("NOTE 15", m?.name)
            assertEquals("8517", m?.hsn)
            assertEquals(18.0, m?.gstRate)
            assertEquals(12, m?.warrantyMonths)
            assertTrue(m?.serialised == true)
            assertEquals("REDMI NOTE 15", m?.label)
        } finally { db.close() }
    }

    @Test fun theSameModelNameUnderTwoBrandsIsTwoModels() {
        val db = open()
        try {
            Master.addModel(db, "Samsung", "mobile", "A57")
            Master.addModel(db, "Vivo", "mobile", "A57")
            assertEquals(2, Master.models(db).size, "the key is brand plus name")
        } finally { db.close() }
    }

    @Test fun addingTheSameModelAgainUpdatesIt() {
        val db = open()
        try {
            Master.addModel(db, "REDMI", "mobile", "NOTE 15", gstRate = 18.0)
            Master.addModel(db, "REDMI", "mobile", "NOTE 15", gstRate = 28.0, warrantyMonths = 24)
            val m = Master.model(db, "REDMI", "NOTE 15")
            assertEquals(28.0, m?.gstRate)
            assertEquals(24, m?.warrantyMonths)
            assertEquals(1, Master.models(db).size)
        } finally { db.close() }
    }

    @Test fun aModelNeedsABrandAndAName() {
        val db = open()
        try {
            var threw = false
            try { Master.addModel(db, "", "mobile", "X") } catch (e: Exception) { threw = true }
            assertTrue(threw, "no brand, no model")

            threw = false
            try { Master.addModel(db, "REDMI", "mobile", "") } catch (e: Exception) { threw = true }
            assertTrue(threw, "no name, no model")
        } finally { db.close() }
    }

    @Test fun aSilentCatalogueStillGivesEighteenPercent() {
        val db = open()
        try {
            assertEquals(18.0, Master.gstFor(db, "UNKNOWN", "PHONE"),
                "an unlisted model must not produce a zero tax rate")
        } finally { db.close() }
    }

    @Test fun theTaxRateCannotLeaveZeroToHundred() {
        val db = open()
        try {
            Master.addModel(db, "REDMI", "mobile", "NOTE 15", gstRate = 250.0)
            assertEquals(100.0, Master.model(db, "REDMI", "NOTE 15")?.gstRate)
        } finally { db.close() }
    }
}
