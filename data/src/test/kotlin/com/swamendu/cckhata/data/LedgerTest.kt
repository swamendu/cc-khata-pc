package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LedgerTest {

    private val file: File = File.createTempFile("cckhata-ledger", ".db")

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

    @Test fun anEntryIsStoredInPaise() {
        val db = open()
        try {
            Ledger.add(db, "Sandhyarani Samal", 85000.0, debit = false, note = "paid by UPI")
            val e = Ledger.entries(db).first()
            assertEquals("Sandhyarani Samal", e.party)
            assertEquals(8500000L, e.amtPaise)
            assertEquals(false, e.debit)
        } finally { db.close() }
    }

    @Test fun whatThePartyOwesIsDebitLessCredit() {
        val db = open()
        try {
            Ledger.add(db, "Ramesh", 10000.0, debit = true)
            Ledger.add(db, "Ramesh", 4000.0, debit = false)
            val a = Ledger.accounts(db).first { it.party == "Ramesh" }
            assertEquals(0L, a.billsPaise)
            assertEquals(600000L, a.khataPaise, "10,000 owed less 4,000 paid")
            assertEquals(600000L, a.netPaise)
        } finally { db.close() }
    }

    @Test fun aPartyTheShopOwesShowsNegative() {
        val db = open()
        try {
            Ledger.add(db, "Sandhyarani", 85000.0, debit = false)
            val a = Ledger.accounts(db).first()
            assertEquals(-8500000L, a.netPaise, "the shop owes her, and the figure says so")
            assertEquals(-8500000L, Ledger.totalReceivablePaise(db))
        } finally { db.close() }
    }

    @Test fun anUnpaidBillFeedsTheSameAccount() {
        val db = open()
        try {
            db.update("INSERT INTO branches(code,name,state,series,nextSerial,gstin) VALUES('S01','M','21','S01',1,'21X')")
            Purchase.receive(db, GrnDraft(distributor = "D", invoiceNo = "1", branch = "S01",
                lines = listOf(GrnLine(model = "PHONE", qty = 1.0, costRupees = 10000.0, serials = "350600000000301"))))
            Billing.saveBill(db, "S01", NewBill(
                buyerName = "Ramesh", cash = 5000.0,
                lines = listOf(NewBillLine(model = "PHONE", qty = 1.0, rate = 11800.0,
                    cost = 10000.0, serial = "350600000000301", brand = "B"))
            ))
            val a = Ledger.accounts(db).first { it.party == "Ramesh" }
            assertEquals(680000L, a.billsPaise, "11,800 billed less 5,000 paid")
            assertEquals(680000L, a.netPaise)
        } finally { db.close() }
    }

    @Test fun aFullyPaidBillIsNotADebt() {
        val db = open()
        try {
            db.update("INSERT INTO branches(code,name,state,series,nextSerial,gstin) VALUES('S01','M','21','S01',1,'21X')")
            Purchase.receive(db, GrnDraft(distributor = "D", invoiceNo = "1", branch = "S01",
                lines = listOf(GrnLine(model = "PHONE", qty = 1.0, costRupees = 10000.0, serials = "350600000000301"))))
            Billing.saveBill(db, "S01", NewBill(
                buyerName = "Ramesh", cash = 11800.0,
                lines = listOf(NewBillLine(model = "PHONE", qty = 1.0, rate = 11800.0,
                    cost = 10000.0, serial = "350600000000301", brand = "B"))
            ))
            assertTrue(Ledger.accounts(db).none { it.party == "Ramesh" }, "paid in full is not a debtor")
            assertEquals(0L, Ledger.totalReceivablePaise(db))
        } finally { db.close() }
    }

    @Test fun aCancelledBillIsNotOwed() {
        val db = open()
        try {
            db.update("INSERT INTO bills(ms, quote, inv, date, buyer, total, paid, cancelled) VALUES(1,0,'X','08/12/2026','Ramesh',1180000,0,1)")
            assertEquals(0L, Ledger.totalReceivablePaise(db), "a cancelled bill never happened")
        } finally { db.close() }
    }

    @Test fun anEntryCanBeDeleted() {
        val db = open()
        try {
            val id = Ledger.add(db, "Ramesh", 100.0, debit = true)
            Ledger.remove(db, id)
            assertTrue(Ledger.entries(db).isEmpty())
        } finally { db.close() }
    }

    @Test fun anEntryNeedsAPartyAndAnAmount() {
        val db = open()
        try {
            var threw = false
            try { Ledger.add(db, "", 100.0, true) } catch (e: Exception) { threw = true }
            assertTrue(threw, "no party, no entry")

            threw = false
            try { Ledger.add(db, "Ramesh", 0.0, true) } catch (e: Exception) { threw = true }
            assertTrue(threw, "a zero entry is not an entry")
        } finally { db.close() }
    }
}
