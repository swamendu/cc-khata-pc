package com.swamendu.cckhata.data

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Reading a spreadsheet the way the shop's old system writes one: a zip holding shared strings and
 * a sheet of cells that point into them.
 */
class XlsxReaderTest {

    /** Builds the smallest real XLSX that has the shape this reader expects. */
    private fun xlsx(shared: List<String>, cells: List<List<String>>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            z.putNextEntry(ZipEntry("xl/sharedStrings.xml"))
            z.write(("""<?xml version="1.0" encoding="UTF-8"?><sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""" +
                shared.joinToString("") { "<si><t>" + it.replace("&", "&amp;").replace("<", "&lt;") + "</t></si>" } +
                "</sst>").toByteArray())
            z.closeEntry()

            z.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
            val body = StringBuilder()
            cells.forEachIndexed { r, row ->
                body.append("<row r=\"").append(r + 1).append("\">")
                row.forEachIndexed { c, v ->
                    val ref = ('A' + c) + "" + (r + 1)
                    if (v.isBlank()) return@forEachIndexed
                    if (v.startsWith("n:")) {
                        body.append("<c r=\"").append(ref).append("\"><v>").append(v.drop(2)).append("</v></c>")
                    } else {
                        body.append("<c r=\"").append(ref).append("\" t=\"s\"><v>").append(v).append("</v></c>")
                    }
                }
                body.append("</row>")
            }
            z.write(("""<?xml version="1.0" encoding="UTF-8"?><worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>""" +
                body + "</sheetData></worksheet>").toByteArray())
            z.closeEntry()
        }
        return out.toByteArray()
    }

    @Test fun theSharedStringsComeBackInOrder() {
        val bytes = xlsx(listOf("Bill Number", "Date", "Customer"), emptyList())
        assertEquals(listOf("Bill Number", "Date", "Customer"), XlsxReader.sharedStrings(
            XlsxReader.entries(bytes, setOf("xl/sharedStrings.xml"))["xl/sharedStrings.xml"]))
    }

    @Test fun theRowsKeepTheirColumns() {
        val shared = listOf("Bill Number", "Product", "B-1", "PHONE")
        val bytes = xlsx(shared, listOf(listOf("0", "1"), listOf("2", "3")))
        val rows = XlsxReader.rows(bytes)
        assertEquals(2, rows.size)
        assertEquals(listOf("Bill Number", "Product"), rows[0])
        assertEquals(listOf("B-1", "PHONE"), rows[1])
    }

    @Test fun aNumberComesBackAsItsDigits() {
        val shared = listOf("Bill Number", "Value", "B-1")
        val bytes = xlsx(shared, listOf(listOf("0", "1"), listOf("2", "n:18000")))
        val rows = XlsxReader.rows(bytes)
        assertEquals("18000", rows[1][1], "a number is not a shared string")
    }

    @Test fun aGapKeepsTheColumnItBelongsTo() {
        val shared = listOf("Bill Number", "Product", "Value", "B-1", "PHONE")
        // the middle cell is missing entirely, so Value must still land in column three
        val bytes = xlsx(shared, listOf(listOf("0", "1", "2"), listOf("3", "", "4")))
        val rows = XlsxReader.rows(bytes)
        assertEquals("PHONE", rows[1][2], "a missing cell does not shift the row")
    }

    @Test fun aFileThatIsNotASpreadsheetIsRefused() {
        assertFalse(XlsxReader.looksLikeXlsx("Bill Number,Product\nB-1,PHONE".toByteArray()))
        assertTrue(XlsxReader.looksLikeXlsx(xlsx(listOf("x"), listOf(listOf("0")))))
    }

    @Test fun rubbishBytesDoNotThrow() {
        assertTrue(XlsxReader.rows(byteArrayOf(1, 2, 3, 4, 5)).isEmpty())
        assertTrue(XlsxReader.sharedStrings(byteArrayOf(9, 9, 9)).isEmpty())
    }

    @Test fun anExcelDateIsReadAsTheDateTheShopWrote() {
        // 45000 is 2023-03-15 in Excel's count of days
        assertEquals("15-03-2023", XlsxReader.excelDate(45000.0))
    }

    @Test fun aSpreadsheetBecomesTheSamePlanAsTheCsv() {
        val shared = listOf("Bill Number", "Product Name", "Product Value", "B-1", "PHONE")
        val bytes = xlsx(shared, listOf(
            listOf("0", "1", "2"),
            listOf("3", "4", "n:18000")
        ))
        val fromXlsx = RegisterImport.planXlsx(bytes)
        assertTrue(fromXlsx.ok, fromXlsx.error)
        assertEquals(1, fromXlsx.bills.size)
        assertEquals("B-1", fromXlsx.bills.first().inv)
        assertEquals("PHONE", fromXlsx.bills.first().lines.first().desc)
        assertEquals(18000.0, fromXlsx.bills.first().lines.first().rateRupees, 0.01)

        val fromCsv = RegisterImport.plan("Bill Number,Product Name,Product Value\nB-1,PHONE,18000")
        assertEquals(fromCsv.bills.size, fromXlsx.bills.size, "one set of rules, two ways in")
    }

    @Test fun aFileWithNoBillNumberColumnSaysSo() {
        val bytes = xlsx(listOf("Something", "Else"), listOf(listOf("0", "1")))
        val p = RegisterImport.planXlsx(bytes)
        assertFalse(p.ok)
        assertTrue(p.error.contains("Bill Number", ignoreCase = true), p.error)
    }
}
