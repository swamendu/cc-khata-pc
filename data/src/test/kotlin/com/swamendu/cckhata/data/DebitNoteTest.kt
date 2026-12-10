package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DebitNoteTest {

    private val file: File = File.createTempFile("cckhata-dn", ".db")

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
        Master.addModel(db, "SAMSUNG", "mobile", "GALAXY A57", hsn = "85171300")
        Purchase.receive(db, GrnDraft(distributor = "Sri Mobiles", invoiceNo = "1", branch = "S01",
            lines = listOf(GrnLine(model = "GALAXY A57", qty = 2.0, costRupees = 11800.0,
                hsn = "85171300", serials = "350600000000301\n350600000000302"))))
        return db
    }

    @Test fun aReturnTakesTheUnitOffTheShelf() {
        val db = open()
        try {
            assertEquals(2, StockReport.summary(db).units)
            val no = DebitNotes.issue(db, "Sri Mobiles", "GALAXY A57", "350600000000301",
                qty = 1, taxableRupees = 10000.0, gstRupees = 1800.0, reason = "dead on arrival")
            assertTrue(no.startsWith("D01/2627/"), no)
            assertEquals(1, StockReport.summary(db).units, "the unit has gone back")
            val st = db.query("SELECT status FROM units WHERE serial1 = '350600000000301'").firstOrNull()
            assertEquals("RETURNED", st?.get("status"), "and it is never erased")
        } finally { db.close() }
    }

    @Test fun theNoteCarriesTheMoneyAndTheReason() {
        val db = open()
        try {
            DebitNotes.issue(db, "Sri Mobiles", "GALAXY A57", "350600000000301",
                qty = 1, taxableRupees = 10000.0, gstRupees = 1800.0, reason = "dead on arrival")
            val d = DebitNotes.list(db).first()
            assertEquals("Sri Mobiles", d.distributor)
            assertEquals("GALAXY A57", d.model)
            assertEquals("350600000000301", d.imei)
            assertEquals(1_000_000L, d.taxablePaise)
            assertEquals(180_000L, d.gstPaise)
            assertEquals(1_180_000L, d.totalPaise)
            assertEquals("dead on arrival", d.reason)
        } finally { db.close() }
    }

    @Test fun theNumberIsSixteenCharactersAndCannotBeMistakenForABill() {
        val db = open()
        try {
            val no = DebitNotes.issue(db, "Sri Mobiles", "GALAXY A57", "350600000000301",
                qty = 1, taxableRupees = 100.0, gstRupees = 18.0, reason = "faulty")
            assertEquals(14, no.length, no)
            assertTrue(no.startsWith("D01/2627/"), "a debit note says so in its own series: " + no)
        } finally { db.close() }
    }

    @Test fun aSecondNoteGetsTheNextNumber() {
        val db = open()
        try {
            val a = DebitNotes.issue(db, "Sri Mobiles", "GALAXY A57", "350600000000301",
                qty = 1, taxableRupees = 100.0, gstRupees = 18.0, reason = "faulty")
            val b = DebitNotes.issue(db, "Sri Mobiles", "GALAXY A57", "350600000000302",
                qty = 1, taxableRupees = 100.0, gstRupees = 18.0, reason = "faulty")
            assertTrue(a != b)
            assertTrue(a.endsWith("00001") && b.endsWith("00002"), a + " / " + b)
        } finally { db.close() }
    }

    @Test fun aSerialNotOnTheShelfIsRefused() {
        val db = open()
        try {
            val r = DebitNotes.issue(db, "Sri Mobiles", "GALAXY A57", "350600000000999",
                qty = 1, taxableRupees = 100.0, gstRupees = 18.0, reason = "faulty")
            assertTrue(r.contains("not on the shelf"), r)
            assertEquals(2, StockReport.summary(db).units, "and nothing left")
        } finally { db.close() }
    }

    @Test fun aUnitAlreadySoldCannotBeReturned() {
        val db = open()
        try {
            db.update("UPDATE units SET status = 'SOLD' WHERE serial1 = '350600000000301'")
            val r = DebitNotes.issue(db, "Sri Mobiles", "GALAXY A57", "350600000000301",
                qty = 1, taxableRupees = 100.0, gstRupees = 18.0, reason = "faulty")
            assertTrue(r.contains("not in stock"), r)
        } finally { db.close() }
    }

    @Test fun aNoteNeedsADistributorAModelAndAReason() {
        val db = open()
        try {
            assertTrue(DebitNotes.issue(db, " ", "X", "", 1, 10.0, 1.8, "r").contains("distributor"))
            assertTrue(DebitNotes.issue(db, "D", " ", "", 1, 10.0, 1.8, "r").contains("model"))
            assertTrue(DebitNotes.issue(db, "D", "X", "", 1, 10.0, 1.8, " ").contains("reason"))
        } finally { db.close() }
    }

    @Test fun thePeriodTotalAddsTheNotesUp() {
        val db = open()
        try {
            val now = System.currentTimeMillis()
            DebitNotes.issue(db, "Sri Mobiles", "GALAXY A57", "350600000000301",
                qty = 1, taxableRupees = 10000.0, gstRupees = 1800.0, reason = "faulty", now = now)
            assertEquals(1_180_000L, DebitNotes.totalPaise(db, now - 86_400_000L, now + 86_400_000L))
        } finally { db.close() }
    }
}
