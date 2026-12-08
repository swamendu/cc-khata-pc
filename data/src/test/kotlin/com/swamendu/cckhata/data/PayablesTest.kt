package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PayablesTest {

    private val file: File = File.createTempFile("cckhata-payables", ".db")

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

    private fun receive(db: Db, distributor: String, invoice: String, model: String, serial: String, cost: Double) {
        Purchase.receive(db, GrnDraft(distributor = distributor, invoiceNo = invoice, branch = "S01",
            lines = listOf(GrnLine(model = model, qty = 1.0, costRupees = cost, serials = serial))))
    }

    @Test fun whatWasReceivedIsOwed() {
        val db = open()
        try {
            receive(db, "Sri Mobiles", "A1", "REDMI", "350600000000301", 12000.0)
            val o = Payables.outstanding(db).first()
            assertEquals("Sri Mobiles", o.distributor)
            assertEquals(1200000L, o.billedPaise)
            assertEquals(0L, o.paidPaise)
            assertEquals(1200000L, o.balancePaise)
        } finally { db.close() }
    }

    @Test fun aPaymentReducesWhatIsOwed() {
        val db = open()
        try {
            receive(db, "Sri Mobiles", "A1", "REDMI", "350600000000301", 12000.0)
            Payables.recordPayment(db, "Sri Mobiles", 5000.0, "NEFT", "UTR123")
            val o = Payables.outstanding(db).first()
            assertEquals(500000L, o.paidPaise)
            assertEquals(700000L, o.balancePaise, "12,000 owed less 5,000 paid")
        } finally { db.close() }
    }

    @Test fun anOverpaymentShowsAsACredit() {
        val db = open()
        try {
            receive(db, "Sri Mobiles", "A1", "REDMI", "350600000000301", 1000.0)
            Payables.recordPayment(db, "Sri Mobiles", 1500.0)
            val o = Payables.outstanding(db).first()
            assertEquals(-50000L, o.balancePaise, "paying too much is a credit, not a debt that vanishes")
        } finally { db.close() }
    }

    @Test fun twoDistributorsAreKeptApart() {
        val db = open()
        try {
            receive(db, "Sri Mobiles", "A1", "REDMI", "350600000000301", 12000.0)
            receive(db, "Om Traders", "B1", "VIVO", "350600000000302", 9000.0)
            Payables.recordPayment(db, "Om Traders", 9000.0)
            val list = Payables.outstanding(db)
            assertEquals(2, list.size)
            assertEquals(1200000L, list.first { it.distributor == "Sri Mobiles" }.balancePaise)
            assertEquals(0L, list.first { it.distributor == "Om Traders" }.balancePaise)
            assertEquals(1200000L, Payables.totalOwedPaise(db))
        } finally { db.close() }
    }

    @Test fun theRegisterListsWhatWasReceived() {
        val db = open()
        try {
            receive(db, "Sri Mobiles", "A1", "REDMI", "350600000000301", 12000.0)
            receive(db, "Om Traders", "B1", "VIVO", "350600000000302", 9000.0)
            val r = Payables.register(db)
            assertEquals(2, r.size)
            assertEquals("B1", r.first().no, "the newest receipt comes first")
        } finally { db.close() }
    }

    @Test fun aPaymentMustBePositive() {
        val db = open()
        try {
            var threw = false
            try { Payables.recordPayment(db, "Sri Mobiles", 0.0) } catch (e: Exception) { threw = true }
            assertTrue(threw, "a zero payment is not a payment")
        } finally { db.close() }
    }

    @Test fun anOldDebtFallsIntoAnAgeingBucket() {
        val db = open()
        try {
            receive(db, "Sri Mobiles", "A1", "REDMI", "350600000000301", 12000.0)
            val now = System.currentTimeMillis() + 45L * 86_400_000L
            val o = Payables.outstanding(db, now).first()
            assertTrue(o.days >= 45, "days counted from the receipt, got " + o.days)
            assertEquals("31-60", o.bucket)
        } finally { db.close() }
    }
}
