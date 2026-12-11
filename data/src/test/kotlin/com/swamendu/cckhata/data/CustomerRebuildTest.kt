package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Rebuilding the customer list from the bills.
 *
 * The old version asked the database three questions per customer, each a walk over every bill -
 * six and a half minutes for four thousand customers at five lakh bills. This one is a single pass.
 *
 * What must not change: the shopkeeper's own entries. An address typed by hand is not derived from
 * any bill and must survive the rebuild.
 */
class CustomerRebuildTest {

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
        return db
    }

    private fun bill(db: Db, ms: Long, phone: String, name: String, total: Long, gst: String = "") {
        db.update(
            """INSERT INTO bills(ms, quote, inv, date, buyer, bphone, bstate, baddr1, taxable, cgst,
               sgst, igst, tax, total, paid, balance, cash, upi, card, lines, cancelled, branch, bgst)
               VALUES(?,0,?,'01/01/2026',?,?,'21','College Square',?,0,0,0,0,?,?,0,?,0,0,'[]',0,'S01',?)""",
            ms, "S01/2627/" + String.format(java.util.Locale.ENGLISH, "%05d", (ms % 99999) + 1), name, phone, total, total, total, total, gst
        )
    }

    @Test fun itBuildsOneRowPerPhone() {
        val db = open()
        try {
            bill(db, 1000L, "9820000001", "Ramesh", 11800)
            bill(db, 2000L, "9820000001", "Ramesh", 23600)
            bill(db, 3000L, "9820000002", "Suresh", 5900)
            Repair.customers(db)

            val rows = db.query("SELECT phone, name, bills, firstMs, lastMs FROM customers ORDER BY phone")
            assertEquals(2, rows.size)
            assertEquals("9820000001", rows[0]["phone"])
            assertEquals(2, (rows[0]["bills"] as Number).toInt())
            assertEquals(1000L, (rows[0]["firstMs"] as Number).toLong())
            assertEquals(2000L, (rows[0]["lastMs"] as Number).toLong())
        } finally { db.close() }
    }

    @Test fun theFirstnameGivenSticks() {
        val db = open()
        try {
            bill(db, 1000L, "9820000001", "Ramesh Kumar", 11800)
            bill(db, 2000L, "9820000001", "Ramesh K", 23600)
            Repair.customers(db)
            val name = db.query("SELECT name FROM customers WHERE phone = '9820000001'").first()["name"]
            assertEquals("Ramesh Kumar", name, "the shop has always kept the first name it was given")
        } finally { db.close() }
    }

    @Test fun aBlankLaterNameDoesNotEraseTheRealOne() {
        val db = open()
        try {
            bill(db, 1000L, "9820000001", "", 11800)
            bill(db, 2000L, "9820000001", "Ramesh Kumar", 23600)
            Repair.customers(db)
            val name = db.query("SELECT name FROM customers WHERE phone = '9820000001'").first()["name"]
            assertEquals("Ramesh Kumar", name, "a nameless first bill must not leave the customer blank")
        } finally { db.close() }
    }

    @Test fun aHandTypedAddressSurvives() {
        val db = open()
        try {
            bill(db, 1000L, "9820000001", "Ramesh", 11800)
            db.update("""INSERT INTO customers(phone, name, addr1, pin, gst, state, firstMs, lastMs, bills)
                         VALUES('9820000001','Ramesh','12 MG Road','700001','19AAACR1234F1Z5','21',1,1,1)""")
            bill(db, 2000L, "9820000001", "Ramesh", 23600)
            Repair.customers(db)

            val row = db.query("SELECT addr1, pin, gst FROM customers WHERE phone = '9820000001'").first()
            assertEquals("12 MG Road", row["addr1"], "the address the shopkeeper typed is not the bills'")
            assertEquals("700001", row["pin"])
            assertEquals("19AAACR1234F1Z5", row["gst"], "nor the GSTIN they entered by hand")
        } finally { db.close() }
    }

    @Test fun aCustomerWhoseBillsAreGoneKeepsTheirRow() {
        val db = open()
        try {
            bill(db, 1000L, "9820000001", "Ramesh", 11800)
            Repair.customers(db)
            db.update("DELETE FROM bills")
            Repair.customers(db)

            val row = db.query("SELECT phone, bills FROM customers WHERE phone = '9820000001'")
            assertEquals(1, row.size, "the customer row is the shopkeeper's, not the bills'")
            assertEquals(0, (row.first()["bills"] as Number).toInt(), "only the counters are cleared")
        } finally { db.close() }
    }

    @Test fun aWalkInWithNoPhoneIsNotACustomer() {
        val db = open()
        try {
            bill(db, 1000L, "", "Walk-in", 500)
            bill(db, 2000L, "123", "Too short", 500)
            Repair.customers(db)
            assertEquals(0, (db.query("SELECT COUNT(*) AS n FROM customers").first()["n"] as Number).toInt())
        } finally { db.close() }
    }

    @Test fun aPhoneWithStraySpacesIsOneCustomer() {
        val db = open()
        try {
            bill(db, 1000L, " 9820000001 ", "Ramesh", 11800)
            bill(db, 2000L, "9820000001", "Ramesh", 23600)
            Repair.customers(db)
            val rows = db.query("SELECT phone, bills FROM customers")
            assertEquals(1, rows.size, "one phone, however it was typed")
            assertEquals(2, (rows.first()["bills"] as Number).toInt())
        } finally { db.close() }
    }

    @Test fun itStaysQuickOnALargeBook() {
        val db = open()
        try {
            // 20,000 bills across 300 customers - enough to expose a per-customer scan, and
            // inserted through one reused statement so the fixture itself is not the slow part
            val ps = db.conn.prepareStatement(
                """INSERT INTO bills(ms, quote, inv, date, buyer, bphone, bstate, baddr1, taxable,
                   cgst, sgst, igst, tax, total, paid, balance, cash, upi, card, lines, cancelled, branch)
                   VALUES(?,0,?,'01/01/2026',?,?,'21','College Square',?,0,0,0,0,?,?,0,?,0,0,'[]',0,'S01')"""
            )
            db.conn.autoCommit = false
            try {
                for (i in 0 until 20_000) {
                    val ms = 1_000_000L + i * 1000L
                    ps.setLong(1, ms)
                    ps.setString(2, String.format(java.util.Locale.ENGLISH, "S01/2627/%05d", i + 1))
                    ps.setString(3, "Customer " + (i % 300))
                    ps.setString(4, "98200" + (10000 + (i % 300)))
                    ps.setLong(5, 11800_00L)
                    ps.setLong(6, 11800_00L)
                    ps.setLong(7, 11800_00L)
                    ps.addBatch()
                    if (i % 5000 == 4999) ps.executeBatch()
                }
                ps.executeBatch()
                db.conn.commit()
            } finally {
                ps.close()
                db.conn.autoCommit = true
            }
            val t0 = System.nanoTime()
            Repair.customers(db)
            val ms1 = (System.nanoTime() - t0) / 1_000_000
            assertEquals(300, (db.query("SELECT COUNT(*) AS n FROM customers").first()["n"] as Number).toInt())
            if (ms1 >= 5000) java.io.File("build/data-failures.txt").appendText(
                "customer rebuild on 60k bills: " + ms1 + " ms, rows=" +
                (db.query("SELECT COUNT(*) AS n FROM customers").first()["n"]) + "\n")
            assertTrue(ms1 < 5000, "a single pass should take seconds, not minutes - took " + ms1 + " ms")
        } finally { db.close() }
    }
}
