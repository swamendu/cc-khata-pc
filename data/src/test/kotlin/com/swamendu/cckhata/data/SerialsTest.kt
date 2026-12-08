package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SerialsTest {

    private val file: File = File.createTempFile("cckhata-serials", ".db")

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
        Master.addModel(db, "REDMI", "mobile", "NOTE 15", hsn = "8517", gstRate = 18.0, warrantyMonths = 12)
        return db
    }

    private fun receive(db: Db, serial: String) {
        Purchase.receive(db, GrnDraft(distributor = "Sri Mobiles", invoiceNo = "A" + serial, branch = "S01",
            lines = listOf(GrnLine(model = "NOTE 15", qty = 1.0, costRupees = 12000.0, serials = serial))))
    }

    @Test fun aUnitInStockHasNoBuyer() {
        val db = open()
        try {
            receive(db, "350600000000301")
            val h = Serials.find(db, "350600000000301")
            assertEquals("NOTE 15", h?.model)
            assertEquals("IN_STOCK", h?.status)
            assertEquals("", h?.inv, "nothing sold, no invoice")
            assertEquals("", h?.buyer)
        } finally { db.close() }
    }

    @Test fun aSoldUnitNamesItsBillAndBuyer() {
        val db = open()
        try {
            receive(db, "350600000000301")
            val saved = Billing.saveBill(db, "S01", NewBill(
                buyerName = "Sunita", buyerPhone = "9820000002", cash = 15999.0,
                lines = listOf(NewBillLine(model = "NOTE 15", qty = 1.0, rate = 15999.0,
                    cost = 12000.0, serial = "350600000000301", brand = "REDMI"))
            ))
            val h = Serials.find(db, "350600000000301")
            assertEquals("SOLD", h?.status)
            assertEquals(saved.inv, h?.inv, "the bill the handset left on")
            assertEquals("Sunita", h?.buyer)
            assertEquals("9820000002", h?.phone)
            assertTrue((h?.billDate ?: "").isNotBlank())
        } finally { db.close() }
    }

    @Test fun anUnknownSerialIsNothing() {
        val db = open()
        try {
            assertNull(Serials.find(db, "000000000000000"))
            assertNull(Serials.find(db, ""))
        } finally { db.close() }
    }

    @Test fun aPartialNumberStillFindsIt() {
        val db = open()
        try {
            receive(db, "350600000000301")
            val hits = Serials.findLoose(db, "000301")
            assertEquals(1, hits.size, "the last digits are enough")
            assertEquals("350600000000301", hits.first().serial)
        } finally { db.close() }
    }

    @Test fun threeDigitsIsTooShortToGuess() {
        val db = open()
        try {
            receive(db, "350600000000301")
            assertTrue(Serials.findLoose(db, "301").isEmpty(),
                "three digits would match half the shop")
        } finally { db.close() }
    }

    @Test fun theWarrantyCountsFromTheDayItWasSold() {
        val db = open()
        try {
            receive(db, "350600000000301")
            Billing.saveBill(db, "S01", NewBill(cash = 15999.0,
                lines = listOf(NewBillLine(model = "NOTE 15", qty = 1.0, rate = 15999.0,
                    cost = 12000.0, serial = "350600000000301", brand = "REDMI"))))
            val h = Serials.find(db, "350600000000301")!!
            val ends = Serials.warrantyEndsOn(db, h)
            assertTrue(ends != null, "a sold handset with a 12-month warranty has an end date")
            val expected = java.util.Calendar.getInstance().apply {
                timeInMillis = h.billMs; add(java.util.Calendar.MONTH, 12)
            }
            assertEquals(java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale.ENGLISH).format(expected.time), ends)
        } finally { db.close() }
    }

    @Test fun anUnsoldUnitHasNoWarrantyRunning() {
        val db = open()
        try {
            receive(db, "350600000000301")
            val h = Serials.find(db, "350600000000301")!!
            assertNull(Serials.warrantyEndsOn(db, h), "warranty starts when it is sold")
        } finally { db.close() }
    }
}
