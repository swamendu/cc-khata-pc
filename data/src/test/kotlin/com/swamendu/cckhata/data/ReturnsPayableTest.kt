package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A phone that went back to the distributor is money no longer owed. Without that, the shop pays
 * for stock it returned - which is what the PC was doing until this stage.
 */
class ReturnsPayableTest {

    private val file: File = File.createTempFile("cckhata-ret", ".db")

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
        Purchase.receive(db, GrnDraft(distributor = "Mobiworld", invoiceNo = "1", branch = "S01",
            lines = listOf(GrnLine(model = "GALAXY A57", qty = 2.0, costRupees = 10000.0,
                hsn = "85171300", serials = "350600000000301\n350600000000302"))))
        return db
    }

    private fun owed(db: Db) = Payables.outstanding(db).firstOrNull { it.distributor == "Mobiworld" }

    @Test fun theShopOwesWhatItReceived() {
        val db = open()
        try {
            val o = owed(db)!!
            assertEquals(2_000_000L, o.billedPaise, "two phones at ten thousand")
            assertEquals(2_000_000L, o.balancePaise)
            assertEquals(0L, o.returnedPaise)
        } finally { db.close() }
    }

    @Test fun aReturnComesOffWhatIsOwed() {
        val db = open()
        try {
            val no = DebitNotes.issue(db, distributor = "Mobiworld", model = "GALAXY A57",
                imei = "350600000000301", taxableRupees = 10000.0, gstRupees = 1800.0,
                reason = "faulty on arrival")
            assertTrue(no.startsWith("D01/"), no)
            val o = owed(db)!!
            assertTrue(o.returnedPaise > 0, "the return is recorded")
            assertEquals(o.billedPaise - o.returnedPaise, o.balancePaise,
                "and the balance is billed less what went back")
            assertTrue(o.balancePaise < o.billedPaise, "the shop owes less than it was billed")
        } finally { db.close() }
    }

    @Test fun theBilledAmountIsStillShown() {
        val db = open()
        try {
            DebitNotes.issue(db, distributor = "Mobiworld", model = "GALAXY A57",
                imei = "350600000000301", taxableRupees = 10000.0, gstRupees = 1800.0, reason = "faulty")
            val o = owed(db)!!
            assertEquals(2_000_000L, o.billedPaise, "what the challan said does not change")
        } finally { db.close() }
    }

    @Test fun aPaymentAndAReturnBothComeOff() {
        val db = open()
        try {
            DebitNotes.issue(db, distributor = "Mobiworld", model = "GALAXY A57",
                imei = "350600000000301", taxableRupees = 10000.0, gstRupees = 1800.0, reason = "faulty")
            Payables.recordPayment(db, "Mobiworld", 5000.0)
            val o = owed(db)!!
            assertEquals(500_000L, o.paidPaise)
            assertEquals(o.billedPaise - o.paidPaise - o.returnedPaise, o.balancePaise)
        } finally { db.close() }
    }

    @Test fun theReturnsAreListedWithTheirDocument() {
        val db = open()
        try {
            val no = DebitNotes.issue(db, distributor = "Mobiworld", model = "GALAXY A57",
                imei = "350600000000301", taxableRupees = 10000.0, gstRupees = 1800.0, reason = "faulty")
            assertTrue(no.startsWith("D01/"), no)
            val list = DebitNotes.list(db)
            assertEquals(1, list.size)
            assertTrue(list.first().no.startsWith("D01/"), "a debit note has its own series: " + list.first().no)
            assertEquals("Mobiworld", list.first().distributor)
            assertTrue(list.first().totalPaise > 0)
        } finally { db.close() }
    }

    @Test fun theUnitThatWentBackLeavesTheShelf() {
        val db = open()
        try {
            assertEquals(2, StockReport.summary(db).units)
            DebitNotes.issue(db, distributor = "Mobiworld", model = "GALAXY A57",
                imei = "350600000000301", taxableRupees = 10000.0, gstRupees = 1800.0, reason = "faulty")
            assertEquals(1, StockReport.summary(db).units, "the returned phone is not on the shelf")
        } finally { db.close() }
    }
}
