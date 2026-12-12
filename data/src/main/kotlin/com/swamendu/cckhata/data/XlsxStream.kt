package com.swamendu.cckhata.data

import java.io.BufferedOutputStream
import java.io.BufferedWriter
import java.io.File
import java.io.OutputStreamWriter
import java.nio.channels.FileChannel
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Writes a workbook as it is read, instead of building it first.
 *
 * The old writer assembled every row of every sheet into a list of lists, then one XML string per
 * sheet, then zipped it. At five lakh bills that ran out of memory before a byte was written.
 *
 * This writes each row straight into the sheet's XML, inside the zip, inside a temporary file -
 * so memory is one row, whatever the size of the book.
 *
 * Three decisions that matter more than they look:
 *
 *  - **Inline strings, no shared-string table.** A table of every distinct string in the book is
 *    exactly the memory problem being removed. DEFLATE compresses the repetition anyway.
 *  - **Text cells stay text.** Excel keeps 15 significant digits and turns a 15-digit IMEI into
 *    3.58E+14. Every IMEI, phone and GSTIN is written as a string in a text-formatted cell.
 *  - **One sheet per financial year.** A sheet holds at most 1,048,576 rows; that is Excel's
 *    limit, not ours, and no tool can put fifty lakh bills on one sheet.
 */
object XlsxStream {

    /** One cell's value: a number stays a number, everything else becomes text. */
    sealed class Cell {
        data class Text(val v: String) : Cell()
        data class Num(val v: Double) : Cell()
        object Blank : Cell()
    }

    class Sheet(
        val name: String,
        val header: List<String>,
        /** Write the rows here, one at a time. */
        val body: (emit: (List<Cell>) -> Unit) -> Unit
    )

    private const val MAX_ROWS = 1_048_575      // one less than Excel's ceiling, for the header

    fun write(target: File, sheets: List<Sheet>, progress: ((String, Long) -> Unit)? = null): File {
        val parent = target.absoluteFile.parentFile
        if (parent != null && !parent.exists()) parent.mkdirs()
        val tmp = File(parent, "." + target.name + ".building")
        tmp.delete()

        var moved = false
        try {
            FileChannel.open(tmp.toPath(), StandardOpenOption.WRITE,
                StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.CREATE).use { ch ->
                val fileOut = BufferedOutputStream(java.nio.channels.Channels.newOutputStream(ch), 64 * 1024)
                // the zip must not close the channel: it is forced to the disk after the zip ends
                val plain = object : java.io.FilterOutputStream(fileOut) {
                    override fun close() { flush() }
                }
                ZipOutputStream(plain).use { zip ->
                    zip.setLevel(java.util.zip.Deflater.BEST_SPEED)
                    sheets.forEachIndexed { i, sheet ->
                        zip.putNextEntry(ZipEntry("xl/worksheets/sheet" + (i + 1) + ".xml"))
                        writeSheet(zip, sheet) { n -> progress?.invoke(sheet.name, n) }
                        zip.closeEntry()
                    }
                    // the workbook's own parts are written last: only now is the sheet list known
                    entry(zip, "[Content_Types].xml", contentTypes(sheets.size))
                    entry(zip, "_rels/.rels", RELS)
                    entry(zip, "xl/workbook.xml", workbookXml(sheets))
                    entry(zip, "xl/_rels/workbook.xml.rels", workbookRels(sheets.size))
                    entry(zip, "xl/styles.xml", STYLES)
                }
                fileOut.flush()
                ch.force(true)
            }
            java.nio.file.Files.move(tmp.toPath(), target.toPath(),
                StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            moved = true
            return target
        } finally {
            if (!moved) tmp.delete()
        }
    }

    private fun entry(zip: ZipOutputStream, name: String, text: String) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(text.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private fun writeSheet(out: java.io.OutputStream, sheet: Sheet, tick: (Long) -> Unit) {
        val w = BufferedWriter(OutputStreamWriter(out, Charsets.UTF_8), 32 * 1024)
        w.write("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
        w.write("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">")
        w.write("<cols>")
        sheet.header.forEachIndexed { i, _ ->
            w.write("<col min=\"" + (i + 1) + "\" max=\"" + (i + 1) + "\" width=\"18\" customWidth=\"1\"/>")
        }
        w.write("</cols>")
        w.write("<sheetData>")

        var row = 0
        var count = 0L

        fun writeRow(values: List<Cell>) {
            row++
            if (row > MAX_ROWS) return
            w.write("<row r=\"" + row + "\">")
            values.forEachIndexed { i, cell ->
                val ref = columnName(i + 1) + row
                when (cell) {
                    is Cell.Text -> {
                        val t = xmlText(cell.v)
                        if (t.isNotEmpty()) {
                            w.write("<c r=\"" + ref + "\" s=\"2\" t=\"inlineStr\"><is><t xml:space=\"preserve\">")
                            w.write(t)
                            w.write("</t></is></c>")
                        }
                    }
                    is Cell.Num -> {
                        if (cell.v.isFinite()) {
                            w.write("<c r=\"" + ref + "\" s=\"3\"><v>" + cell.v + "</v></c>")
                        }
                    }
                    Cell.Blank -> {}
                }
            }
            w.write("</row>")
        }

        writeRow(sheet.header.map { Cell.Text(it) })
        sheet.body { values ->
            writeRow(values)
            count++
            if (count % 500 == 0L) tick(count)
        }
        tick(count)

        w.write("</sheetData></worksheet>")
        w.flush()
    }

    /** Excel's column letters: 1 -> A, 27 -> AA. */
    fun columnName(n: Int): String {
        var x = n
        val sb = StringBuilder()
        while (x > 0) {
            val r = (x - 1) % 26
            sb.insert(0, ('A'.code + r).toChar())
            x = (x - 1) / 26
        }
        return sb.toString()
    }

    /**
     * XML-safe text.
     *
     * A single control character from a scanner or a pasted note makes Excel refuse the whole
     * sheet, so they are dropped; unpaired surrogates go too; and Excel's 32,767-character cell
     * limit is enforced here rather than by a corrupted file.
     */
    fun xmlText(raw: String): String {
        val limit = minOf(raw.length, 32_767)
        val sb = StringBuilder(limit + 16)
        var i = 0
        while (i < limit) {
            val ch = raw[i]
            when {
                ch == '&' -> sb.append("&amp;")
                ch == '<' -> sb.append("&lt;")
                ch == '>' -> sb.append("&gt;")
                ch == '"' -> sb.append("&quot;")
                ch == '\t' || ch == '\n' || ch == '\r' -> sb.append(ch)
                ch.code in 0x20..0xD7FF -> sb.append(ch)
                ch.code in 0xE000..0xFFFD -> sb.append(ch)
                Character.isHighSurrogate(ch) && i + 1 < limit && Character.isLowSurrogate(raw[i + 1]) -> {
                    sb.append(ch).append(raw[i + 1]); i++
                }
                // anything else is an illegal XML 1.0 character or a broken pair: drop it
            }
            i++
        }
        return sb.toString()
    }

    private fun sheetNames(sheets: List<Sheet>): List<String> {
        // Excel: 31 characters, and no : \ / ? * [ ]
        val used = mutableSetOf<String>()
        return sheets.map { s ->
            var base = s.name.replace(Regex("[:\\\\/?*\\[\\]]"), "-").take(31)
            if (base.isBlank()) base = "Sheet"
            var name = base
            var n = 2
            while (!used.add(name)) { name = (base.take(28) + " (" + n + ")"); n++ }
            name
        }
    }

    private fun workbookXml(sheets: List<Sheet>): String {
        val names = sheetNames(sheets)
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
        sb.append("<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" ")
        sb.append("xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"><sheets>")
        names.forEachIndexed { i, n ->
            sb.append("<sheet name=\"").append(xmlText(n)).append("\" sheetId=\"").append(i + 1)
            sb.append("\" r:id=\"rId").append(i + 1).append("\"/>")
        }
        sb.append("</sheets></workbook>")
        return sb.toString()
    }

    private fun workbookRels(count: Int): String {
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
        sb.append("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">")
        for (i in 1..count) {
            sb.append("<Relationship Id=\"rId").append(i)
            sb.append("\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" ")
            sb.append("Target=\"worksheets/sheet").append(i).append(".xml\"/>")
        }
        sb.append("<Relationship Id=\"rId").append(count + 1)
        sb.append("\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" ")
        sb.append("Target=\"styles.xml\"/>")
        sb.append("</Relationships>")
        return sb.toString()
    }

    private fun contentTypes(count: Int): String {
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
        sb.append("<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">")
        sb.append("<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>")
        sb.append("<Default Extension=\"xml\" ContentType=\"application/xml\"/>")
        sb.append("<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>")
        sb.append("<Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>")
        for (i in 1..count) {
            sb.append("<Override PartName=\"/xl/worksheets/sheet").append(i)
            sb.append(".xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>")
        }
        sb.append("</Types>")
        return sb.toString()
    }

    private const val RELS = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>"""

    /** 0 general, 1 bold header, 2 text, 3 two decimals. */
    private const val STYLES = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><fonts count="2"><font><sz val="10"/><name val="Calibri"/></font><font><b/><sz val="10"/><name val="Calibri"/></font></fonts><fills count="2"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill></fills><borders count="1"><border/></borders><cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs><cellXfs count="4"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/><xf numFmtId="0" fontId="1" fillId="0" borderId="0" xfId="0" applyFont="1"/><xf numFmtId="49" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/><xf numFmtId="4" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/></cellXfs></styleSheet>"""
}
