package com.swamendu.cckhata.data

import java.io.File
import java.util.zip.ZipFile
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The workbook, written as it is read.
 *
 * At five lakh bills the old writer ran out of memory before writing a byte. This checks the new
 * one produces a file a spreadsheet will actually open - and one that keeps an IMEI as an IMEI.
 */
class XlsxStreamTest {

    private val root: File = File.createTempFile("cckhata-xlsx", "").also { it.delete(); it.mkdirs() }

    @AfterTest fun cleanUp() { root.deleteRecursively() }

    private fun open(): Db {
        val db = Db.open(File(root, "shop.db").absolutePath)
        Schema.create(db)
        Schema.migrateToPaise(db)
        db.update("INSERT INTO branches(code,name,state,series,nextSerial,gstin) VALUES('S01','M','21','S01',1,'21X')")
        Master.addModel(db, "SAMSUNG", "mobile", "GALAXY", hsn = "85171300")
        return db
    }

    private fun sell(db: Db, serial: String, now: Long) =
        Billing.saveBill(db, "S01", NewBill(
            buyerName = "Ramesh", buyerPhone = "9820000001", buyerState = "21",
            buyerAddr1 = "College Square", cash = 11800.0,
            lines = listOf(NewBillLine(model = "GALAXY", qty = 1.0, rate = 11800.0, cost = 10000.0,
                serial = serial, brand = "SAMSUNG", hsn = "85171300"))), now)

    private fun stock(db: Db, serials: String) = Purchase.receive(db, GrnDraft(
        distributor = "D", invoiceNo = "1", branch = "S01",
        lines = listOf(GrnLine(model = "GALAXY", qty = serifCount(serials),
            costRupees = 10000.0, hsn = "85171300", serials = serials))))

    private fun serifCount(s: String): Double = s.lines().size.toDouble()

    private fun read(zip: ZipFile, name: String): String =
        zip.getInputStream(zip.getEntry(name)).use { it.readBytes().toString(Charsets.UTF_8) }

    @Test fun itWritesAWorkbookWithEveryPartASpreadsheetNeeds() {
        val db = open()
        try {
            stock(db, "350600000000301")
            sell(db, "350600000000301", 1_800_000_000_000L)
            val f = File(root, "book.xlsx")
            Workbook.write(db, f)

            ZipFile(f).use { zip ->
                for (part in listOf("[Content_Types].xml", "_rels/.rels", "xl/workbook.xml",
                    "xl/_rels/workbook.xml.rels", "xl/styles.xml", "xl/worksheets/sheet1.xml")) {
                    assertTrue(zip.getEntry(part) != null, "missing " + part)
                }
            }
        } finally { db.close() }
    }

    @Test fun anImeiStaysAnImeiAndDoesNotBecomeScientific() {
        val db = open()
        try {
            stock(db, "350600000000301")
            sell(db, "350600000000301", 1_800_000_000_000L)
            val f = File(root, "imei.xlsx")
            Workbook.write(db, f)
            ZipFile(f).use { zip ->
                val lines = read(zip, "xl/worksheets/sheet2.xml")   // "Bill lines"
                assertTrue(lines.contains("350600000000301"), "the IMEI is there in full")
                assertTrue(lines.contains("t=\"inlineStr\""), "and as text, not a number")
            }
        } finally { db.close() }
    }

    @Test fun theBillsAreSplitByFinancialYear() {
        val db = open()
        try {
            stock(db, "350600000000301\n350600000000302")
            sell(db, "350600000000301", 1_700_000_000_000L)   // 2023
            sell(db, "350600000000302", 1_800_000_000_000L)   // 2027
            val sheets = WorkbookStream.sheets(db)
            val billSheets = sheets.filter { it.name.startsWith("Bills ") }
            assertEquals(2, billSheets.size, "one sheet per year: " + billSheets.map { it.name })
        } finally { db.close() }
    }

    @Test fun aControlCharacterDoesNotBreakTheSheet() {
        val db = open()
        try {
            stock(db, "350600000000301")
            db.update("UPDATE branches SET name = 'A\u0001B' WHERE code = 'S01'")
            sell(db, "350600000000301", 1_800_000_000_000L)
            val f = File(root, "ctrl.xlsx")
            Workbook.write(db, f)   // must not throw, and must not emit the raw control byte
            ZipFile(f).use { zip ->
                val xml = read(zip, "xl/worksheets/sheet1.xml")
                assertTrue(!xml.contains('\u0001'), "the illegal character was dropped")
            }
        } finally { db.close() }
    }

    @Test fun csvsAreWrittenOnePerSheet() {
        val db = open()
        try {
            stock(db, "350600000000301")
            sell(db, "350600000000301", 1_800_000_000_000L)
            val files = Workbook.writeCsvs(db, File(root, "csv"))
            assertTrue(files.size >= 8, "one file per sheet, got " + files.size)
            val first = files.first().readText()
            assertTrue(first.startsWith("\uFEFF"), "a byte-order mark so Excel reads rupees")
        } finally { db.close() }
    }

    @Test fun theColumnLettersRunPastZ() {
        assertEquals("A", XlsxStream.columnName(1))
        assertEquals("Z", XlsxStream.columnName(26))
        assertEquals("AA", XlsxStream.columnName(27))
        assertEquals("AB", XlsxStream.columnName(28))
    }
}
