package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Reading the bill register a page at a time.
 *
 * `LIMIT 50 OFFSET 450000` makes SQLite walk and throw away 450,000 rows on every click. A shop
 * that has been trading for years scrolls deep, so the cost must not grow with the page number.
 */
class BillPageTest {

    private val file: File = File.createTempFile("cckhata-page", ".db")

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

    private fun fill(db: Db, n: Int) {
        val ps = db.conn.prepareStatement(
            """INSERT INTO bills(ms, quote, inv, date, buyer, bphone, bstate, baddr1, taxable, cgst,
               sgst, igst, tax, total, paid, balance, cash, upi, card, lines, cancelled, branch)
               VALUES(?,0,?,'01/01/2026','Ramesh','9820000001','21','College Street',?,0,0,0,0,?,?,0,?,0,0,'[]',0,'S01')"""
        )
        db.conn.autoCommit = false
        try {
            for (i in 0 until n) {
                ps.setLong(1, 1_000_000L + i)
                ps.setString(2, String.format(java.util.Locale.ENGLISH, "S01/2627/%05d", i + 1))
                ps.setLong(3, 11800_00L)
                ps.setLong(4, 11800_00L)
                ps.setLong(5, 11800_00L)
                ps.setLong(6, 11800_00L)
                ps.addBatch()
                if (i % 5000 == 4999) ps.executeBatch()
            }
            ps.executeBatch()
            db.conn.commit()
        } finally {
            ps.close()
            db.conn.autoCommit = true
        }
    }

    @Test fun theFirstPageIsTheNewestBills() {
        val db = open()
        try {
            fill(db, 120)
            val page = BillPage.page(db)
            assertEquals(50, page.size)
            assertEquals(1_000_119L, page.first().ms, "newest first")
            assertEquals(1_000_070L, page.last().ms)
        } finally { db.close() }
    }

    @Test fun everyBillIsSeenExactlyOnceWhenPagingThrough() {
        val db = open()
        try {
            fill(db, 1200)
            val seen = mutableListOf<Long>()
            var before = Long.MAX_VALUE
            while (true) {
                val page = BillPage.page(db, before)
                if (page.isEmpty()) break
                seen.addAll(page.map { it.ms })
                before = page.last().ms
            }
            assertEquals(1200, seen.size, "every bill, once")
            assertEquals(seen.size, seen.toSet().size, "and none twice")
            assertEquals(seen.sortedDescending(), seen, "in order")
        } finally { db.close() }
    }

    @Test fun aDeepPageCostsNoMoreThanTheFirst() {
        val db = open()
        try {
            fill(db, 20_000)

            var before = Long.MAX_VALUE
            var t0 = System.nanoTime()
            BillPage.page(db, before)
            val first = (System.nanoTime() - t0) / 1_000_000

            // walk to a deep page the way the screen would
            repeat(300) {
                val page = BillPage.page(db, before)
                if (page.isNotEmpty()) before = page.last().ms
            }
            t0 = System.nanoTime()
            val deep = BillPage.page(db, before)
            val deepMs = (System.nanoTime() - t0) / 1_000_000

            assertTrue(deep.isNotEmpty(), "a page that deep still has bills")
            assertTrue(deepMs < 200, "a deep page took " + deepMs + " ms; the first took " + first + " ms")
        } finally { db.close() }
    }

    @Test fun theCountIsAvailableForTheScreen() {
        val db = open()
        try {
            fill(db, 77)
            assertEquals(77, BillPage.total(db))
        } finally { db.close() }
    }

    @Test fun theQuickCheckPassesOnAHealthyBook() {
        val db = open()
        try {
            fill(db, 100)
            assertEquals("ok", db.quickCheck().lowercase())
        } finally { db.close() }
    }
}
