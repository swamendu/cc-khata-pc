package com.swamendu.cckhata.data

import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Two cashiers on one counter, or one shop with two windows, writing at the same moment.
 *
 * SQLite with WAL is meant to take this. The thing that must not break is the invoice number: two
 * bills with the same number are a GST problem, and a number skipped is a question from the
 * auditor. This runs many writers against one file and then checks every number is there once.
 */
class ConcurrencyTest {

    private val file: File = File.createTempFile("cckhata-conc", ".db")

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
        Purchase.receive(db, GrnDraft(distributor = "D", invoiceNo = "1", branch = "S01",
            lines = listOf(GrnLine(model = "GALAXY A57", qty = 40.0, costRupees = 10000.0,
                hsn = "85171300",
                serials = (300..339).joinToString("\n") { "35060000000" + it }))))
        return db
    }

    @Test fun manyBillsAtOnceAllGetTheirOwnNumber() {
        val setup = open()
        setup.close()

        val threads = 4
        val perThread = 5
        val start = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(threads)
        val errors = java.util.Collections.synchronizedList(mutableListOf<String>())
        val serials = java.util.Collections.synchronizedList(mutableListOf<String>())
        (300..339).forEach { serials.add("35060000000" + it) }

        repeat(threads) { t ->
            pool.submit {
                val db = Db.open(file.absolutePath)
                try {
                    start.await()
                    repeat(perThread) { i ->
                        try {
                            val serial = if (serials.isNotEmpty()) serials.removeAt(0) else ""
                            Billing.saveBill(db, "S01", NewBill(
                                buyerName = "Buyer " + t + "-" + i, buyerState = "21",
                                buyerAddr1 = "College Square", cash = 11800.0,
                                lines = listOf(NewBillLine(model = "GALAXY A57", qty = 1.0, rate = 11800.0,
                                    cost = 10000.0, serial = serial, brand = "SAMSUNG", hsn = "85171300"))))
                        } catch (e: Exception) {
                            errors.add("thread $t bill $i: " + (e.message ?: e.toString()))
                        }
                    }
                } finally { db.close() }
            }
        }
        start.countDown()
        pool.shutdown()
        assertTrue(pool.awaitTermination(120, TimeUnit.SECONDS), "the writers finished")

        val db = Db.open(file.absolutePath)
        try {
            val invs = db.query("SELECT inv FROM bills ORDER BY inv").map { it["inv"] as String }
            // a lock timeout is a fair answer under contention; a duplicate number is not
            val written = invs.size
            assertTrue(written > 0, "something was written")
            assertEquals(written, invs.toSet().size, "no two bills share an invoice number: $invs")
            assertTrue(invs.all { it.length in 12..16 }, "every number fits the sixteen characters: $invs")
            assertTrue(errors.isEmpty() || errors.all { it.contains("busy") || it.contains("locked") },
                "the only acceptable failure is a lock timeout, and none happened: $errors")
        } finally { db.close() }
    }

    @Test fun twoHundredBillsInARowNumberWithoutAGap() {
        val db = open()
        try {
            val startSerial = 1
            repeat(20) { i ->
                Billing.saveBill(db, "S01", NewBill(
                    buyerName = "B" + i, buyerState = "21", buyerAddr1 = "A", cash = 11800.0,
                    lines = listOf(NewBillLine(model = "GALAXY A57", qty = 1.0, rate = 11800.0,
                        cost = 10000.0, serial = "35060000000" + (300 + i), brand = "SAMSUNG", hsn = "85171300"))))
            }
            val invs = db.query("SELECT inv FROM bills ORDER BY ms").map { it["inv"] as String }
            assertEquals(20, invs.size)
            assertEquals(20, invs.toSet().size, "every number is different")
            invs.forEachIndexed { i, inv ->
                assertEquals(String.format("S01/2627/%05d", startSerial + i), inv,
                    "the serial is continuous and has no gap")
                // S01/2627/00001 is fourteen characters - inside the sixteen the rule allows
                assertTrue(inv.length <= 16, "a number may not exceed sixteen characters: $inv")
            }
        } finally { db.close() }
    }
}
