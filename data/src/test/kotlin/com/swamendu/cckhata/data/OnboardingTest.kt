package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OnboardingTest {

    private val file: File = File.createTempFile("cckhata-onboard", ".db")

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

    private val good = ShopSetup(
        name = "Mobile Mania", address = "Main Road, Cuttack", gstin = "21ABCDE1234F1Z5",
        state = "21", invoicePrefix = "S01", phone = "9876543210"
    )

    @Test fun aShopIsNotSetUpUntilItSaysSo() {
        val db = open()
        try {
            assertFalse(Onboarding.isSetUp(db))
            Onboarding.setup(db, good)
            assertTrue(Onboarding.isSetUp(db))
            assertEquals("Mobile Mania", Onboarding.shop(db)?.name)
            assertEquals("21", Onboarding.shop(db)?.state, "the State comes from the GSTIN")
        } finally { db.close() }
    }

    @Test fun aGstinFromAnotherStateIsRefused() {
        val db = open()
        try {
            var threw = false
            try { Onboarding.setup(db, good.copy(state = "19")) } catch (e: Exception) { threw = true }
            assertTrue(threw, "a GSTIN registered in 21 cannot be filed in 19")
        } finally { db.close() }
    }

    @Test fun aShortGstinIsRefused() {
        val db = open()
        try {
            var threw = false
            try { Onboarding.setup(db, good.copy(gstin = "21ABCDE")) } catch (e: Exception) { threw = true }
            assertTrue(threw, "a GSTIN is 15 characters")
        } finally { db.close() }
    }

    @Test fun theInvoicePrefixIsThreeCharacters() {
        val db = open()
        try {
            var threw = false
            try { Onboarding.setup(db, good.copy(invoicePrefix = "MOBILE")) } catch (e: Exception) { threw = true }
            assertTrue(threw, "the prefix has to fit the 16-character invoice number")
        } finally { db.close() }
    }
}
