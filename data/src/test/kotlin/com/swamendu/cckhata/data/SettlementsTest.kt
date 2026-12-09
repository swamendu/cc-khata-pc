package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SettlementsTest {

    private val file: File = File.createTempFile("cckhata-settle", ".db")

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

    @Test fun moneyWithoutAReferenceIsRefused() {
        val db = open()
        try {
            Finance.record(db, "A", financedRupees = 10000.0)
            val ms = Finance.list(db).first().ms
            val err = Settlements.settle(db, listOf(ms), "  ", "SBI", "01/12/2026", 10000.0)
            assertTrue(err != null && err.contains("UTR"), "a UTR is needed to mark money as received")
            assertEquals("PENDING", Finance.list(db).first().status, "and nothing is settled")
        } finally { db.close() }
    }

    @Test fun aSingleLoanSettlesAgainstItsCredit() {
        val db = open()
        try {
            Finance.record(db, "A", financedRupees = 10000.0)
            val ms = Finance.list(db).first().ms
            assertNull(Settlements.settle(db, listOf(ms), "UTR123", "SBI", "01/12/2026", 9800.0))
            val f = Finance.list(db).first()
            assertEquals("SETTLED", f.status)
            assertEquals(980000L, f.receivedPaise)
            assertEquals("UTR123", Settlements.forLoan(db, ms))
            assertEquals(20000L, f.subsidyPaise, "the shortfall is still the shop's cost")
        } finally { db.close() }
    }

    @Test fun aBatchCreditMustMatchTheLoansItCovers() {
        val db = open()
        try {
            Finance.record(db, "A", financedRupees = 10000.0)
            Finance.record(db, "B", financedRupees = 20000.0)
            val ids = Finance.list(db).map { it.ms }
            val err = Settlements.settle(db, ids, "UTR9", "SBI", "01/12/2026", 25000.0)
            assertTrue(err != null && err.contains("does not match"), "30,000 of loans against 25,000 received")
            assertEquals(0, Settlements.list(db).size, "nothing is written when the credit does not add up")
        } finally { db.close() }
    }

    @Test fun aBatchThatAddsUpSettlesEveryLoan() {
        val db = open()
        try {
            Finance.record(db, "A", financedRupees = 10000.0)
            Finance.record(db, "B", financedRupees = 20000.0)
            val ids = Finance.list(db).map { it.ms }
            assertNull(Settlements.settle(db, ids, "UTR9", "SBI", "01/12/2026", 30000.0))
            assertTrue(Finance.list(db).all { it.status == "SETTLED" })
            val s = Settlements.list(db).first()
            assertEquals("TA", s.mode, "a batch credit is recorded as one transfer")
            assertEquals(3000000L, s.amountPaise)
        } finally { db.close() }
    }

    @Test fun theSettlementIsKeptOncePerReference() {
        val db = open()
        try {
            Finance.record(db, "A", financedRupees = 10000.0)
            val ms = Finance.list(db).first().ms
            Settlements.settle(db, listOf(ms), "UTR1", "SBI", "01/12/2026", 10000.0)
            Settlements.settle(db, listOf(ms), "UTR1", "HDFC", "02/12/2026", 10000.0)
            assertEquals(1, Settlements.list(db).size, "the UTR is the key")
            assertEquals("HDFC", Settlements.list(db).first().bank)
        } finally { db.close() }
    }

    @Test fun aSettlementNeedsALoanAndAnAmount() {
        val db = open()
        try {
            assertTrue(Settlements.settle(db, emptyList(), "U", "S", "d", 100.0) != null)
            Finance.record(db, "A", financedRupees = 100.0)
            val ms = Finance.list(db).first().ms
            assertTrue(Settlements.settle(db, listOf(ms), "U", "S", "d", 0.0) != null)
        } finally { db.close() }
    }
}
