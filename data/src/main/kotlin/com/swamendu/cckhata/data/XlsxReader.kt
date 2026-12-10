package com.swamendu.cckhata.data

import java.io.ByteArrayInputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipInputStream
import javax.xml.stream.XMLInputFactory
import javax.xml.stream.XMLStreamConstants

/**
 * Reading a spreadsheet, ported from `readXlsxRows` and `parseSharedStrings`.
 *
 * An XLSX is a zip of XML. The shop's old billing system exports one, and the shop should not have
 * to save it as CSV first - that step is where a phone number turns into a date and a leading zero
 * disappears. Reading it here keeps the values as the spreadsheet holds them.
 *
 * Only the first worksheet is read, which is what the Android app does and what a sales register is.
 */
object XlsxReader {

    /** The text of `xl/sharedStrings.xml`, one entry per `<si>`. */
    fun sharedStrings(bytes: ByteArray?): List<String> {
        if (bytes == null) return emptyList()
        val out = mutableListOf<String>()
        try {
            val reader = XMLInputFactory.newInstance().createXMLStreamReader(ByteArrayInputStream(bytes))
            var inSi = false
            val sb = StringBuilder()
            while (reader.hasNext()) {
                when (reader.next()) {
                    XMLStreamConstants.START_ELEMENT ->
                        if (reader.localName == "si") { inSi = true; sb.setLength(0) }
                    XMLStreamConstants.CHARACTERS, XMLStreamConstants.CDATA ->
                        if (inSi) sb.append(reader.text)
                    XMLStreamConstants.END_ELEMENT ->
                        if (reader.localName == "si") { inSi = false; out.add(sb.toString()) }
                }
            }
        } catch (e: Exception) { }
        return out
    }

    /** The rows of the first worksheet, cell by cell. A blank cell keeps its column. */
    fun rows(bytes: ByteArray): List<List<String>> {
        val parts = entries(bytes, setOf("xl/sharedStrings.xml", "xl/worksheets/sheet1.xml"))
        val shared = sharedStrings(parts["xl/sharedStrings.xml"])
        val sheet = parts["xl/worksheets/sheet1.xml"] ?: return emptyList()

        val rows = mutableListOf<List<String>>()
        try {
            val reader = XMLInputFactory.newInstance().createXMLStreamReader(ByteArrayInputStream(sheet))
            var row = mutableListOf<String>()
            var col = 0
            var type = ""
            var inCell = false
            var inValue = false
            val text = StringBuilder()

            while (reader.hasNext()) {
                when (reader.next()) {
                    XMLStreamConstants.START_ELEMENT -> when (reader.localName) {
                        "row" -> { row = mutableListOf(); col = 0 }
                        "c" -> {
                            val ref = attr(reader, "r")
                            type = attr(reader, "t")
                            var idx = 0
                            for (ch in ref) {
                                if (ch.isLetter()) idx = idx * 26 + (ch.uppercaseChar() - 'A' + 1) else break
                            }
                            col = if (idx > 0) idx - 1 else col
                            text.setLength(0); inCell = true
                        }
                        "v", "t" -> inValue = true
                    }
                    XMLStreamConstants.CHARACTERS, XMLStreamConstants.CDATA ->
                        if (inCell && inValue) text.append(reader.text)
                    XMLStreamConstants.END_ELEMENT -> when (reader.localName) {
                        "v", "t" -> inValue = false
                        "c" -> {
                            var v = text.toString()
                            if (type == "s") v = shared.getOrNull(v.trim().toIntOrNull() ?: -1) ?: ""
                            while (row.size < col) row.add("")
                            if (row.size == col) row.add(v) else row[col] = v
                            inCell = false
                        }
                        "row" -> rows.add(row)
                    }
                }
            }
        } catch (e: Exception) { }
        return rows
    }

    /** The named entries of a zip, so a caller can read what it needs in one pass. */
    fun entries(bytes: ByteArray, wanted: Set<String>): Map<String, ByteArray> {
        val out = HashMap<String, ByteArray>()
        try {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                var e = zis.nextEntry
                while (e != null) {
                    if (wanted.contains(e.name)) out[e.name] = zis.readBytes()
                    e = zis.nextEntry
                }
            }
        } catch (e: Exception) { }
        return out
    }

    /** Is this a spreadsheet, or something else the shop picked by mistake? */
    fun looksLikeXlsx(bytes: ByteArray): Boolean =
        bytes.size > 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()

    private fun attr(r: javax.xml.stream.XMLStreamReader, name: String): String {
        for (i in 0 until r.attributeCount) if (r.getAttributeLocalName(i) == name) return r.getAttributeValue(i) ?: ""
        return ""
    }

    /**
     * An Excel date is a count of days from 30 December 1899. Ported from `excelDate`, so a
     * register exported by another system shows the date the shop wrote, not a serial number.
     */
    fun excelDate(serial: Double): String {
        val ms = Math.round(serial) * 86_400_000L - 2_209_161_600_000L
        return SimpleDateFormat("dd-MM-yyyy", Locale.ENGLISH).format(Date(ms))
    }
}
