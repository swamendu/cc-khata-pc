package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test

/**
 * One handset, one line.
 *
 * Found by the PP-19.11 sweep: a bill listing the same IMEI on two lines saved without complaint,
 * because each line passed the stock check on its own. The shelf then lost one phone and the invoice
 * promised two.
 */
class DuplicateSerialTest {

    private val root: File = File.createTempFile("cckhata-dup", "").also { it.delete(); it.mkdirs() }
    private var n = 0
    private val findings = StringBuilder()

    @AfterTest fun cleanUp() {
        if (findings.isNotEmpty()) {
            File("build/data-failures.txt").apply { parentFile?.mkdirs() }.appendText(findings.toString())
        }
        root.deleteRecursively()
    }

    private fun fail(what: String, detail: String) { findings.append("  - " + what + ": " + detail + "\n") }

    private fun open(): Db {
        n++
        val db = Db.open(File(root, "shop$n.db").absolutePath)
        Schema.create(db); Schema.migrateToPaise(db)
        db.update("INSERT INTO branches(code,name,state,series,nextSerial,gstin) VALUES('S01','M','21','S01',1,'21ABCDE1234F1ZC')")
        Master.addModel(db, "SAMSUNG", "mobile", "GALAXY", hsn = "85171300")
        Purchase.receive(db, GrnDraft(distributor = "Mobiworld", invoiceNo = "G1", branch = "S01",
            date = "01/06/2026", lines = listOf(GrnLine(model = "GALAXY", qty = 2.0,
                costRupees = 10000.0, hsn = "85171300", serials = "3506000000101\n3506000000102"))))
        return db
    }

    @Test fun theSameHandsetTwiceOnOneBillIsRefused() {
        val db = open()
        try {
            var refused = false
            try {
                Billing.saveBill(db, "S01", NewBill(buyerName = "Ramesh", buyerPhone = "9820000001",
                    buyerState = "21", buyerAddr1 = "College Square", cash = 24000.0,
                    lines = listOf(
                        NewBillLine(model = "GALAXY", qty = 1.0, rate = 12000.0, serial = "3506000000101"),
                        NewBillLine(model = "GALAXY", qty = 1.0, rate = 12000.0, serial = "3506000000101"))),
                    1_780_000_000_000L)
            } catch (e: Exception) { refused = true }
            if (!refused) fail("the same IMEI was billed twice on one invoice", "3506000000101")
        } finally { db.close() }
    }

    @Test fun theSameHandsetTwiceWithDifferentCasingIsAlsoRefused() {
        val db = open()
        try {
            var refused = false
            try {
                Billing.saveBill(db, "S01", NewBill(buyerName = "Ramesh", buyerState = "21",
                    buyerAddr1 = "College Square", cash = 24000.0,
                    lines = listOf(
                        NewBillLine(model = "GALAXY", qty = 1.0, rate = 12000.0, serial = "abc123"),
                        NewBillLine(model = "GALAXY", qty = 1.0, rate = 12000.0, serial = "ABC123"))),
                    1_780_000_000_000L)
            } catch (e: Exception) { refused = true }
            if (!refused) fail("the same serial in two cases was billed twice", "abc123 / ABC123")
        } finally { db.close() }
    }

    @Test fun twoDifferentHandsetsOnOneBillStillSave() {
        val db = open()
        try {
            Billing.saveBill(db, "S01", NewBill(buyerName = "Ramesh", buyerPhone = "9820000001",
                buyerState = "21", buyerAddr1 = "College Square", cash = 24000.0,
                lines = listOf(
                    NewBillLine(model = "GALAXY", qty = 1.0, rate = 12000.0, serial = "3506000000101"),
                    NewBillLine(model = "GALAXY", qty = 1.0, rate = 12000.0, serial = "3506000000102"))),
                1_780_000_000_000L)
            val shelf = Stock.units(db).count { it.status == "IN_STOCK" }
            if (shelf != 0) fail("two phones sold, shelf should be empty", shelf.toString())
        } finally { db.close() }
    }
}
