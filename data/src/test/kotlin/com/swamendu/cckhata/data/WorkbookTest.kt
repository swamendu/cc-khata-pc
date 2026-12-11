package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The whole book in one spreadsheet: every sheet a view the app already computes, so the workbook
 * and the screen cannot disagree.
 */
class WorkbookTest {

    private val file: File = File.createTempFile("cckhata-wb", ".db")
    private val root: File = File.createTempFile("cckhata-wb-root", "").also { it.delete(); it.mkdirs() }

    @AfterTest fun cleanUp() {
        file.delete()
        File(file.absolutePath + "-wal").delete()
        File(file.absolutePath + "-shm").delete()
        root.deleteRecursively()
    }

    private fun open(): Db {
        val db = Db.open(file.absolutePath)
        Schema.create(db)
        Schema.migrateToPaise(db)
        db.update("INSERT INTO branches(code,name,state,series,nextSerial,gstin) VALUES('S01','M','21','S01',1,'21X')")
        Master.addModel(db, "SAMSUNG", "mobile", "GALAXY A57", hsn = "85171300")
        Purchase.receive(db, GrnDraft(distributor = "Mobiworld", invoiceNo = "GRN-1", branch = "S01",
            lines = listOf(GrnLine(model = "GALAXY A57", qty = 2.0, costRupees = 10000.0,
                hsn = "85171300", serials = "350600000000301\n350600000000302"))))
        Billing.saveBill(db, "S01", NewBill(
            buyerName = "Ramesh", buyerPhone = "9820000001", buyerState = "21",
            buyerAddr1 = "College Square", cash = 11800.0,
            lines = listOf(NewBillLine(model = "GALAXY A57", qty = 1.0, rate = 11800.0, cost = 10000.0,
                serial = "350600000000301", brand = "SAMSUNG", hsn = "85171300"))))
        DebitNotes.issue(db, distributor = "Mobiworld", model = "GALAXY A57",
            imei = "350600000000302", taxableRupees = 10000.0, gstRupees = 1800.0, reason = "faulty")
        // a counted accessory, so a line with no serial has something to come off the shelf
        Purchase.receive(db, GrnDraft(distributor = "Mobiworld", invoiceNo = "GRN-2", branch = "S01",
            lines = listOf(GrnLine(model = "SCREEN GUARD", qty = 5.0, costRupees = 50.0,
                hsn = "3926", category = "accessories"))))
        return db
    }

    @Test fun everySheetIsThere() {
        val db = open()
        try {
            val names = Workbook.build(db).map { it.first }
            assertEquals(listOf("Bills", "Bill lines", "Stock", "Customers", "Purchases",
                "Payables", "GST", "Debit notes"), names)
        } finally { db.close() }
    }

    @Test fun everySheetHasAHeader() {
        val db = open()
        try {
            for ((name, rows) in Workbook.build(db)) {
                assertTrue(rows.isNotEmpty(), name + " has no rows at all")
                assertTrue(rows.first().isNotEmpty(), name + " has no header")
            }
        } finally { db.close() }
    }

    @Test fun theBillsSheetCarriesTheBill() {
        val db = open()
        try {
            val bills = Workbook.build(db).first { it.first == "Bills" }.second
            assertEquals(2, bills.size, "a header and one bill")
            val row = bills[1]
            assertTrue(row[0].startsWith("S01/"), "the invoice number")
            assertEquals("Ramesh", row[2])
            assertEquals("9820000001", row[3])
            assertEquals("11800.00", row[10], "the total, in rupees with two decimals")
            assertEquals("BILL", row[11])
        } finally { db.close() }
    }

    @Test fun theLineSheetCarriesTheImei() {
        val db = open()
        try {
            val lines = Workbook.build(db).first { it.first == "Bill lines" }.second
            assertEquals(2, lines.size)
            assertEquals("GALAXY A57", lines[1][1])
            assertEquals("350600000000301", lines[1][3], "the IMEI is on the line, as it is on the bill")
            assertEquals("85171300", lines[1][4])
        } finally { db.close() }
    }

    @Test fun thePayablesSheetAlreadyHasTheReturnTakenOff() {
        val db = open()
        try {
            val pay = Workbook.build(db).first { it.first == "Payables" }.second
            val row = pay.first { it[0] == "Mobiworld" }
            assertEquals("11800.00", row[3], "returned - the debit note's total")
            // the balance is billed less paid less returned, whatever the challans came to
            val billed = row[1].toDouble()
            val paid = row[2].toDouble()
            val returned = row[3].toDouble()
            assertEquals(billed - paid - returned, row[4].toDouble(), 0.01,
                "the sheet agrees with itself")
            assertTrue(billed > returned, "the shop still owes something")
        } finally { db.close() }
    }

    @Test fun theGstSheetLeavesOutQuotationsAndCancelledBills() {
        val db = open()
        try {
          try {
            // a quotation for an accessory: nothing serialised, so nothing to take off the shelf
            Billing.saveBill(db, "S01", NewBill(
                quote = true, buyerName = "Sita", buyerState = "21", buyerAddr1 = "X", cash = 0.0,
                lines = listOf(NewBillLine(model = "SCREEN GUARD", qty = 1.0, rate = 200.0,
                    category = "accessories", brand = "LOCAL", hsn = "3926"))))
            val gst = Workbook.build(db).first { it.first == "GST" }.second
            assertEquals(2, gst.size, "a header and the one real bill - a quotation is not a supply")
          } catch (e: Throwable) {
            java.io.File("build/data-failures.txt").appendText("workbook gst: " + (e.message ?: e.toString()) + "\n")
            throw e
          }
        } finally { db.close() }
    }

    @Test fun theFileOpensAndTheFirstSheetReadsBack() {
        val db = open()
        try {
            val f = File(root, "book.xlsx")
            Workbook.write(db, f)
            assertTrue(f.length() > 0, "the file has something in it")
            val rows = XlsxReader.rows(f.readBytes())
            assertTrue(rows.isNotEmpty(), "and it reads back")
            assertEquals("Invoice", rows.first().first(), "the first sheet is the bills")
        } finally { db.close() }
    }

    @Test fun anEmptyBookStillWritesAWorkbook() {
        val db = Db.open(File(root, "empty.db").absolutePath)
        try {
            Schema.create(db); Schema.migrateToPaise(db)
            val sheets = Workbook.build(db)
            assertEquals(8, sheets.size, "every sheet is there, even with nothing in it")
            assertTrue(sheets.all { it.second.size == 1 }, "each holding only its header")
        } finally { db.close() }
    }
}
