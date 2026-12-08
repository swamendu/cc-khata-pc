package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PriceListTest {

    private val file: File = File.createTempFile("cckhata-price", ".db")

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

    @Test fun aPriceIsStoredInPaise() {
        val db = open()
        try {
            PriceList.upsert(db, "REDMI NOTE 15", brand = "redmi", variant = "8/256",
                dpRupees = 34134.0, mopRupees = 35499.0, cashRupees = 35499.0, cardRupees = 33499.0)
            val s = PriceList.byModel(db, "REDMI NOTE 15", "8/256")
            assertEquals(3413400L, s?.dpPaise, "DP is kept as printed")
            assertEquals(3549900L, s?.mopPaise)
            assertEquals("REDMI", s?.brand)
            assertEquals("REDMI NOTE 15 8/256", s?.label)
        } finally { db.close() }
    }

    @Test fun aMissingModePriceFallsBackToTheMop() {
        val db = open()
        try {
            PriceList.upsert(db, "VIVO Y28", mopRupees = 12000.0, cashRupees = 0.0, financeRupees = 0.0)
            assertEquals(1200000L, PriceList.sellingPrice(db, "VIVO Y28")?.value,
                "no cash price means the MOP is what the shop charges")
            assertEquals(1200000L, PriceList.sellingPrice(db, "VIVO Y28", "finance")?.value,
                "and the same for finance - never zero")
        } finally { db.close() }
    }

    @Test fun aCardLandingPriceOverridesTheMop() {
        val db = open()
        try {
            PriceList.upsert(db, "OPPO A5", mopRupees = 15000.0, cardRupees = 14250.0)
            assertEquals(1425000L, PriceList.sellingPrice(db, "OPPO A5", "card")?.value)
        } finally { db.close() }
    }

    @Test fun anUnpricedModelGivesNothing() {
        val db = open()
        try {
            assertNull(PriceList.byModel(db, "NOT PRICED"))
            assertNull(PriceList.sellingPrice(db, "NOT PRICED"))
            assertNull(PriceList.sellingPrice(db, ""))
        } finally { db.close() }
    }

    @Test fun savingTheSameModelTwiceReplacesIt() {
        val db = open()
        try {
            PriceList.upsert(db, "SAMSUNG A57", mopRupees = 30000.0)
            PriceList.upsert(db, "SAMSUNG A57", mopRupees = 31000.0)
            assertEquals(1, PriceList.list(db).size, "the sku is the key")
            assertEquals(3100000L, PriceList.byModel(db, "SAMSUNG A57")?.mopPaise)
        } finally { db.close() }
    }
}
