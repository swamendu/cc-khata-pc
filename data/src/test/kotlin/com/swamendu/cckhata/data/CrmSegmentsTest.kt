package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CrmSegmentsTest {

    private val file: File = File.createTempFile("cckhata-seg", ".db")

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

    @Test fun theFinancialYearStartsInApril() {
        fun at(y: Int, m: Int, d: Int): Long {
            val c = java.util.Calendar.getInstance()
            c.clear(); c.set(y, m - 1, d, 12, 0, 0)
            return c.timeInMillis
        }
        val may = fyStartMs(at(2026, 5, 10))
        assertEquals(2026, java.util.Calendar.getInstance().apply { timeInMillis = may }.get(java.util.Calendar.YEAR))
        assertEquals(3, java.util.Calendar.getInstance().apply { timeInMillis = may }.get(java.util.Calendar.MONTH),
            "April is month index 3")
        // January 2027 is still FY 2026-27
        val jan = fyStartMs(at(2027, 1, 5))
        assertEquals(2026, java.util.Calendar.getInstance().apply { timeInMillis = jan }.get(java.util.Calendar.YEAR))
    }

    @Test fun aCustomerWhoBoughtThisYearIsInTheMatrix() {
        val db = open()
        try {
            val now = System.currentTimeMillis()
            db.update("INSERT INTO customers(phone,name,lastMs) VALUES('9000000001','Ramesh',?)", now)
            db.update("""INSERT INTO bills(ms, quote, inv, date, buyer, bphone, total, taxable, cgst, sgst, igst, tax,
                paid, balance, cancelled) VALUES(?,0,'B1','01/12/2026','Ramesh','9000000001',1500000,1271186,114407,114407,0,228814,
                1500000,0,0)""", now)
            val m = CrmSegments.matrix(db, now)
            assertEquals(1, m.sum(), "the customer is counted once")
            assertEquals(1, m[3 * 5 + 0], "Rs 15,000 this year, seen today: the 10-25k row, the 30-day column")
        } finally { db.close() }
    }

    @Test fun theMoneyGridAddsUpTheSpendNotThePeople() {
        val db = open()
        try {
            val now = System.currentTimeMillis()
            db.update("INSERT INTO customers(phone,name,lastMs) VALUES('9000000001','Ramesh',?)", now)
            db.update("INSERT INTO customers(phone,name,lastMs) VALUES('9000000002','Sita',?)", now)
            // ms is the primary key, so two bills cannot share a millisecond
            listOf("9000000001", "9000000002").forEachIndexed { i, p ->
                db.update("""INSERT INTO bills(ms, quote, inv, date, buyer, bphone, total, taxable, cgst, sgst, igst, tax,
                    paid, balance, cancelled) VALUES(?,0,?,'01/12/2026','X',?,100000,84746,7627,7627,0,15254,100000,0,0)""",
                    now + i, "B-" + p, p)
            }
            val counts = CrmSegments.matrix(db, now)
            val money = CrmSegments.matrixMoney(db, now)
            assertEquals(2, counts.sum(), "two people")
            assertEquals(200000L, money.sum(), "and two thousand rupees between them")
        } finally { db.close() }
    }

    @Test fun everySegmentIsListedWithItsCount() {
        val db = open()
        try {
            val now = System.currentTimeMillis()
            db.update("INSERT INTO customers(phone,name,lastMs) VALUES('9000000001','Ramesh',?)", now)
            db.update("""INSERT INTO bills(ms, quote, inv, date, buyer, bphone, total, taxable, cgst, sgst, igst, tax,
                paid, balance, cancelled) VALUES(?,0,'B1','01/12/2026','Ramesh','9000000001',100000,84746,7627,7627,0,15254,
                50000,50000,0)""", now)
            val segs = CrmSegments.segments(db, now)
            assertEquals(listOf("due", "top", "repeat", "new", "dormant", "lost", "finance", "gst", "all"),
                segs.map { it.key }, "the nine segments, in the Android app's order")
            assertEquals(1, segs.first { it.key == "due" }.count, "a bill with a balance is due")
            assertEquals(1, segs.first { it.key == "all" }.count)
        } finally { db.close() }
    }

    @Test fun aCellCanNameThePeopleInIt() {
        val db = open()
        try {
            val now = System.currentTimeMillis()
            db.update("INSERT INTO customers(phone,name,lastMs) VALUES('9000000001','Ramesh',?)", now)
            val people = CrmSegments.inCell(db, band = 4, rec = 0, now = now)
            assertEquals(1, people.size)
            assertEquals("Ramesh", people.first().name)
            assertEquals("9000000001", people.first().phone)
        } finally { db.close() }
    }

    @Test fun aCancelledBillIsNotACustomersSpend() {
        val db = open()
        try {
            val now = System.currentTimeMillis()
            db.update("INSERT INTO customers(phone,name,lastMs) VALUES('9000000001','Ramesh',?)", now)
            db.update("""INSERT INTO bills(ms, quote, inv, date, buyer, bphone, total, taxable, cgst, sgst, igst, tax,
                paid, balance, cancelled) VALUES(?,0,'B1','01/12/2026','Ramesh','9000000001',100000,84746,7627,7627,0,15254,
                100000,0,1)""", now)
            assertEquals(0L, CrmSegments.matrixMoney(db, now).sum(), "a cancelled bill is not spend")
        } finally { db.close() }
    }
}
