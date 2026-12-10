package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BillGateSaveTest {

    private val file: File = File.createTempFile("cckhata-gates", ".db")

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
            lines = listOf(GrnLine(model = "GALAXY A57", qty = 3.0, costRupees = 100000.0,
                serials = "350600000000301\n350600000000302\n350600000000303"))))
        return db
    }

    private fun bigBill(db: Db, pan: String = "", form97: Boolean = false, name: String = "Ramesh",
                        addr: String = "College Square", state: String = "21") =
        Billing.saveBill(db, "S01", NewBill(
            buyerName = name, buyerAddr1 = addr, buyerState = state,
            buyerPan = pan, form97 = form97, cash = 236000.0,
            lines = listOf(NewBillLine(model = "GALAXY A57", qty = 2.0, rate = 118000.0, cost = 100000.0,
                serial = "350600000000301", brand = "SAMSUNG", hsn = "85171300"))))

    @Test fun aSaleOverTwoLakhWithoutAPanIsRefused() {
        val db = open()
        try {
            var threw = false
            try { bigBill(db) } catch (e: IllegalStateException) {
                threw = true
                assertTrue(e.message!!.contains("159"))
            }
            assertTrue(threw, "the invoice would be short of a particular the law requires")
            assertEquals(0, (db.query("SELECT COUNT(*) AS n FROM bills").firstOrNull()?.get("n") as? Number)?.toInt(),
                "and nothing is written")
        } finally { db.close() }
    }

    @Test fun aValidPanLetsTheBillThrough() {
        val db = open()
        try {
            val s = bigBill(db, pan = "ABCDE1234F")
            assertEquals("S01/2627/00001", s.inv)
            val row = db.query("SELECT bpan, form97 FROM bills").first()
            assertEquals("ABCDE1234F", row["bpan"], "the PAN is kept with the bill, not just checked")
        } finally { db.close() }
    }

    @Test fun aForm97LetsItThroughAndIsRecorded() {
        val db = open()
        try {
            bigBill(db, form97 = true)
            val row = db.query("SELECT form97 FROM bills").first()
            assertEquals(1, (row["form97"] as? Number)?.toInt())
        } finally { db.close() }
    }

    @Test fun anUnregisteredBuyerOverFiftyThousandMustBeNamed() {
        val db = open()
        try {
            var threw = false
            try {
                Billing.saveBill(db, "S01", NewBill(buyerName = "", cash = 70800.0,
                    lines = listOf(NewBillLine(model = "GALAXY A57", qty = 1.0, rate = 70800.0,
                        cost = 60000.0, serial = "350600000000302", brand = "SAMSUNG", hsn = "85171300"))))
            } catch (e: IllegalStateException) {
                threw = true
                assertTrue(e.message!!.contains("46(e)"))
            }
            assertTrue(threw)
        } finally { db.close() }
    }
}
