package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PartiesTest {

    private val file: File = File.createTempFile("cckhata-parties", ".db")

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

    @Test fun aDistributorIsStoredWithItsCredit() {
        val db = open()
        try {
            Parties.addDistributor(db, "Sri Mobiles", gstin = "21abcde1234f1z5", phone = "9876543210",
                creditLimitRupees = 200000.0, creditDays = 21, brands = "Samsung, Vivo")
            val d = Parties.distributors(db).first()
            assertEquals("Sri Mobiles", d.name)
            assertEquals("21ABCDE1234F1Z5", d.gstin, "a GSTIN is stored upper case")
            assertEquals(20000000L, d.creditLimitPaise, "credit limit in paise")
            assertEquals(21, d.creditDays)
            assertTrue(d.active)
        } finally { db.close() }
    }

    @Test fun theSameDistributorTwiceUpdatesIt() {
        val db = open()
        try {
            Parties.addDistributor(db, "Sri Mobiles", creditDays = 21)
            Parties.addDistributor(db, "Sri Mobiles", creditDays = 30, phone = "9000000000")
            val all = Parties.distributors(db)
            assertEquals(1, all.size, "the name is the key")
            assertEquals(30, all.first().creditDays)
            assertEquals("9000000000", all.first().phone)
        } finally { db.close() }
    }

    @Test fun aNewDistributorInheritsTheUsualCreditDays() {
        val db = open()
        try {
            Parties.addDistributor(db, "A", creditDays = 21)
            Parties.addDistributor(db, "B", creditDays = 21)
            Parties.addDistributor(db, "C", creditDays = 30)
            assertEquals(21, Parties.usualCreditDays(db), "the shop's usual term, not a silent 30")
        } finally { db.close() }
    }

    @Test fun withNoHistoryThereIsNoUsualTerm() {
        val db = open()
        try {
            assertEquals(0, Parties.usualCreditDays(db), "no history means zero, not an invented 30")
        } finally { db.close() }
    }

    @Test fun aDistributorNeedsAName() {
        val db = open()
        try {
            var threw = false
            try { Parties.addDistributor(db, "  ") } catch (e: Exception) { threw = true }
            assertTrue(threw)
        } finally { db.close() }
    }

    @Test fun aVendorIsSeparateFromADistributor() {
        val db = open()
        try {
            Parties.addVendor(db, "Ramesh Trade-ins", phone = "9000000001", note = "takes old phones")
            Parties.addDistributor(db, "Sri Mobiles")
            assertEquals(1, Parties.vendors(db).size)
            assertEquals(1, Parties.distributors(db).size, "a vendor does not become a distributor")
            assertEquals("takes old phones", Parties.vendors(db).first().note)
        } finally { db.close() }
    }

    @Test fun theMatrixCountsModelsPerBrandAndCategory() {
        val db = open()
        try {
            Master.addModel(db, "SAMSUNG", "mobile", "A57")
            Master.addModel(db, "SAMSUNG", "mobile", "A36")
            Master.addModel(db, "BOAT", "accessories", "SCREEN GUARD")
            val m = Parties.matrix(db).toMap()
            assertEquals(2, m["SAMSUNG"]?.get("mobile"), "two Samsung phones")
            assertEquals(1, m["BOAT"]?.get("accessories"))
        } finally { db.close() }
    }

    @Test fun anEmptyCatalogueHasAnEmptyMatrix() {
        val db = open()
        try {
            assertTrue(Parties.matrix(db).isEmpty())
        } finally { db.close() }
    }
}
