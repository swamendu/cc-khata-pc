package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CustomerDetailTest {

    private val file: File = File.createTempFile("cckhata-cust", ".db")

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
        Purchase.receive(db, GrnDraft(distributor = "D", invoiceNo = "1", branch = "S01",
            lines = listOf(
                GrnLine(model = "NOTE 15", qty = 2.0, costRupees = 12000.0, serials = "350600000000301\n350600000000302"),
                GrnLine(model = "Y28", qty = 1.0, costRupees = 9000.0, serials = "350600000000303")
            )))
        return db
    }

    private fun sell(db: Db, serial: String, model: String, rate: Double, dayOffset: Long = 0L) {
        Billing.saveBill(db, "S01", NewBill(
            buyerName = "Sandhyarani", buyerPhone = "9776124931", cash = rate,
            lines = listOf(NewBillLine(model = model, qty = 1.0, rate = rate, cost = 10000.0,
                serial = serial, brand = "B"))
        ), System.currentTimeMillis() + dayOffset * 86_400_000L)
    }

    @Test fun aProfileAddsUpTheBills() {
        val db = open()
        try {
            sell(db, "350600000000301", "NOTE 15", 22000.0)
            sell(db, "350600000000303", "Y28", 13000.0)
            val p = CustomerDetailOf.of(db, "9776124931")
            assertEquals("Sandhyarani", p?.name)
            assertEquals(2, p?.billCount)
            assertEquals(3500000L, p?.totalPaise)
            assertEquals(1, p?.days, "both bills on the same day")
            assertEquals("2 bills over one day", p?.pattern)
        } finally { db.close() }
    }

    @Test fun theHistoryNamesTheModelsSold() {
        val db = open()
        try {
            sell(db, "350600000000301", "NOTE 15", 22000.0)
            val p = CustomerDetailOf.of(db, "9776124931")
            assertEquals(1, p?.history?.size)
            assertEquals("NOTE 15", p?.history?.first()?.models)
            assertTrue((p?.history?.first()?.inv ?: "").isNotBlank())
        } finally { db.close() }
    }

    @Test fun aCancelledBillStaysInTheHistoryButNotInTheTotal() {
        val db = open()
        try {
            sell(db, "350600000000301", "NOTE 15", 22000.0)
            val inv2 = Billing.saveBill(db, "S01", NewBill(
                buyerName = "Sandhyarani", buyerPhone = "9776124931", cash = 13000.0,
                lines = listOf(NewBillLine(model = "Y28", qty = 1.0, rate = 13000.0,
                    cost = 9000.0, serial = "350600000000303", brand = "B"))
            )).inv
            Billing.cancel(db, inv2, "changed mind")
            val p = CustomerDetailOf.of(db, "9776124931")
            assertEquals(1, p?.billCount, "the cancelled bill is not a purchase")
            assertEquals(2200000L, p?.totalPaise)
            assertEquals(2, p?.history?.size, "but it stays visible in the history")
        } finally { db.close() }
    }

    @Test fun aCustomerWithNoBillsIsNotFound() {
        val db = open()
        try {
            assertNull(CustomerDetailOf.of(db, "9000000000"))
            assertNull(CustomerDetailOf.of(db, "", ""))
        } finally { db.close() }
    }

    @Test fun thePhoneIsTheKeyNotTheName() {
        val db = open()
        try {
            sell(db, "350600000000301", "NOTE 15", 22000.0)
            // a different phone with the same name must not inherit the history
            assertNull(CustomerDetailOf.of(db, "9000000001", "Sandhyarani"))
        } finally { db.close() }
    }

    @Test fun thePatternCountsRealDays() {
        val db = open()
        try {
            sell(db, "350600000000301", "NOTE 15", 22000.0, dayOffset = 0)
            sell(db, "350600000000303", "Y28", 13000.0, dayOffset = 4)
            val p = CustomerDetailOf.of(db, "9776124931")
            assertEquals(5, p?.days, "first to last inclusive is five days")
            assertEquals("2 bills over 5 days", p?.pattern)
        } finally { db.close() }
    }
}
