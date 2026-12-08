package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CrmDataTest {

    private val file: File = File.createTempFile("cckhata-crm", ".db")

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

    private fun bill(db: Db, phone: String, name: String, total: Double) {
        db.update("""INSERT INTO bills(ms, quote, inv, date, total, bphone, buyer, cancelled)
                     VALUES(?,0,?,?,?,?,?,0)""",
            System.nanoTime() % 1_000_000_000L, "X" + phone + total, "08/12/2026",
            Math.round(total * 100), phone, name)
    }

    @Test fun aCustomersSpendIsTheSumOfTheirBills() {
        val db = open()
        try {
            db.update("INSERT INTO customers(phone,name,lastMs,bills) VALUES('9820000001','Ramesh Das',?,2)",
                System.currentTimeMillis())
            bill(db, "9820000001", "Ramesh Das", 60000.0)
            bill(db, "9820000001", "Ramesh Das", 45000.0)
            val c = Crm.customers(db).first { it.phone == "9820000001" }
            assertEquals(10500000L, c.spendPaise, "1,05,000 in paise")
            assertEquals(2, c.bills)
            assertEquals(0, c.spendBand, "over a lakh is the top band")
        } finally { db.close() }
    }

    @Test fun aCancelledBillIsNotSpend() {
        val db = open()
        try {
            db.update("INSERT INTO customers(phone,name,lastMs,bills) VALUES('9820000002','Sunita',?,1)",
                System.currentTimeMillis())
            bill(db, "9820000002", "Sunita", 30000.0)
            db.update("UPDATE bills SET cancelled = 1 WHERE bphone = '9820000002'")
            val c = Crm.customers(db).first { it.phone == "9820000002" }
            assertEquals(0L, c.spendPaise, "a cancelled bill is not a purchase")
            assertEquals(4, c.spendBand)
        } finally { db.close() }
    }

    @Test fun theMatrixCountsEveryCustomerOnce() {
        val db = open()
        try {
            val now = System.currentTimeMillis()
            db.update("INSERT INTO customers(phone,name,lastMs,bills) VALUES('1','A',?,1)", now)
            db.update("INSERT INTO customers(phone,name,lastMs,bills) VALUES('2','B',?,1)", now - 100L * 86_400_000L)
            db.update("INSERT INTO customers(phone,name,lastMs,bills) VALUES('3','C',?,1)", now - 400L * 86_400_000L)
            val m = Crm.matrix(db, now)
            assertEquals(3, m.cells.sum(), "three customers, three cells counted")
            assertEquals(1, m.at(4, 0), "nothing spent, seen this month")
            assertEquals(1, m.at(4, 2), "nothing spent, 100 days ago sits in the 91-180 column")
            assertEquals(1, m.at(4, 4), "nothing spent, over a year")
        } finally { db.close() }
    }

    @Test fun searchFindsByNameOrPhone() {
        val db = open()
        try {
            db.update("INSERT INTO customers(phone,name,lastMs,bills) VALUES('9820000001','Ramesh Das',?,1)",
                System.currentTimeMillis())
            db.update("INSERT INTO customers(phone,name,lastMs,bills) VALUES('9820000002','Sunita Nayak',?,1)",
                System.currentTimeMillis())
            assertEquals(1, Crm.search(db, "ramesh").size)
            assertEquals(1, Crm.search(db, "0002").size)
            assertEquals(2, Crm.search(db, "").size)
        } finally { db.close() }
    }

    @Test fun aCustomerWithNoBillsIsStillACustomer() {
        val db = open()
        try {
            db.update("INSERT INTO customers(phone,name,lastMs,bills) VALUES('9820000009','New Person',?,0)",
                System.currentTimeMillis())
            val c = Crm.customers(db).first()
            assertEquals(0L, c.spendPaise)
            assertEquals(0, c.bills)
            assertTrue(c.letter == "N")
        } finally { db.close() }
    }
}
