package com.swamendu.cckhata.data

import java.io.File
import java.nio.file.StandardCopyOption

/**
 * The annual return, worked out from the book the app already keeps.
 *
 * GSTR-9 asks for the year in sections: outward supplies split by buyer and by rate, credit and
 * debit notes, input tax credit, and what is payable against what was paid. Every figure here comes
 * from the same bills and challans the monthly return uses - nothing is recomputed by a second
 * formula, so the annual and the monthly cannot disagree.
 *
 * The rate is read off each bill: tax as a percentage of its taxable value, snapped to a slab. A
 * bill carrying two rates at once is split by the rate that dominates it, which is a real
 * approximation and is said so on the screen.
 */
object Gstr9 {

    /** The slabs a rate is snapped to, so 17.98% becomes 18%. */
    private val SLABS: List<Double> = listOf(0.0, 0.25, 3.0, 5.0, 12.0, 18.0, 28.0, 40.0)

    data class RateRow(
        val rate: Int,
        val taxablePaise: Long,
        val cgstPaise: Long,
        val sgstPaise: Long,
        val igstPaise: Long,
        val bills: Int
    ) {
        val taxPaise: Long get() = cgstPaise + sgstPaise + igstPaise
    }

    data class Report(
        val b2b: List<RateRow>,
        val b2cLarge: List<RateRow>,
        val b2cSmall: List<RateRow>,
        /** Credit notes issued in the year - they reduce the year's outward supply. */
        val creditNotePaise: Long,
        val creditNoteTaxPaise: Long,
        val debitNotePaise: Long,
        val debitNoteTaxPaise: Long,
        /** Input tax credit from the challans. */
        val itcCgstPaise: Long,
        val itcSgstPaise: Long,
        val itcIgstPaise: Long,
        val purchasesTaxablePaise: Long,
        val cancelledBills: Int
    ) {
        val outwardTaxable: Long get() = (b2b + b2cLarge + b2cSmall).sumOf { it.taxablePaise } - creditNotePaise
        val outwardTax: Long get() = (b2b + b2cLarge + b2cSmall).sumOf { it.taxPaise } - creditNoteTaxPaise
        val itcPaise: Long get() = itcCgstPaise + itcSgstPaise + itcIgstPaise
        val payablePaise: Long get() = outwardTax - itcPaise
        /** Turnover for the year, which is what the return calls "aggregate turnover". */
        val turnoverPaise: Long get() = outwardTaxable + creditNotePaise
    }

    fun summary(db: Db, fromMs: Long, toMs: Long): Report {
        val buckets = LinkedHashMap<String, MutableMap<Int, LongArray>>()   // section -> rate -> [taxable, cgst, sgst, igst, count]

        db.each(
            """SELECT IFNULL(bgst,'') AS g, IFNULL(taxable,0) AS tx, IFNULL(cgst,0) AS c,
                      IFNULL(sgst,0) AS s, IFNULL(igst,0) AS ig, IFNULL(total,0) AS t,
                      IFNULL(interState,0) AS x
               FROM bills
               WHERE ms >= ? AND ms < ? AND IFNULL(quote,0)=0 AND IFNULL(cancelled,0)=0""", fromMs, toMs
        ) { r ->
            val taxable = r.long("tx")
            val tax = r.long("c") + r.long("s") + r.long("ig")
            val section = com.swamendu.cckhata.domain.gstrSection(
                r.string("g"), r.long("t") / 100.0, r.int("x") != 0, fromMs)
            val rate = slab(taxable, tax)
            val cell = buckets.getOrPut(section) { LinkedHashMap() }
                .getOrPut(rate) { LongArray(5) }
            cell[0] += taxable; cell[1] += r.long("c"); cell[2] += r.long("s")
            cell[3] += r.long("ig"); cell[4] += 1
        }

        fun rows(section: String): List<RateRow> =
            (buckets[section] ?: emptyMap()).entries.sortedBy { it.key }.map { (rate, v) ->
                RateRow(rate, v[0], v[1], v[2], v[3], v[4].toInt())
            }

        val notes = CreditNotes.list(db, fromMs, toMs)

        var debitNoteTaxable = 0L; var debitNoteTax = 0L
        db.each("SELECT IFNULL(taxable,0) AS tx, IFNULL(gst,0) AS g FROM debit_notes WHERE ms >= ? AND ms < ?",
            fromMs, toMs) { r ->
            debitNoteTaxable += r.long("tx"); debitNoteTax += r.long("g")
        }

        // a challan stores its date as text, so the year is matched on the date it carries
        val years = yearsIn(fromMs, toMs)
        var itcCgst = 0L; var itcSgst = 0L; var itcIgst = 0L; var purchaseTaxable = 0L
        if (years.isNotEmpty()) {
            val marks = years.joinToString(",") { "?" }
            db.each(
                "SELECT IFNULL(taxable,0) AS tx, IFNULL(gst,0) AS g FROM grn " +
                    "WHERE substr(date, 7, 4) IN (" + marks + ")",
                *years.toTypedArray()
            ) { r ->
                purchaseTaxable += r.long("tx")
                val gst = r.long("g")
                itcCgst += gst / 2
                itcSgst += gst - gst / 2
            }
        }

        val cancelled = (db.query(
            "SELECT COUNT(*) AS n FROM bills WHERE ms >= ? AND ms < ? AND IFNULL(cancelled,0)=1",
            fromMs, toMs).firstOrNull()?.get("n") as? Number)?.toInt() ?: 0

        return Report(
            b2b = rows("B2B"),
            b2cLarge = rows("B2C large"),
            b2cSmall = rows("B2C small"),
            creditNotePaise = notes.sumOf { it.taxablePaise },
            creditNoteTaxPaise = notes.sumOf { it.taxPaise },
            debitNotePaise = debitNoteTaxable,
            debitNoteTaxPaise = debitNoteTax,
            itcCgstPaise = itcCgst,
            itcSgstPaise = itcSgst,
            itcIgstPaise = itcIgst,
            purchasesTaxablePaise = purchaseTaxable,
            cancelledBills = cancelled
        )
    }

    private fun yearsIn(fromMs: Long, toMs: Long): List<String> {
        val cal = java.util.Calendar.getInstance()
        cal.timeInMillis = fromMs
        val first = cal.get(java.util.Calendar.YEAR)
        cal.timeInMillis = toMs - 1
        val last = cal.get(java.util.Calendar.YEAR)
        return (first..last).map { it.toString() }
    }

    /** 18, not 17.98: a bill's own rounding must not create a slab of its own. */
    fun slab(taxablePaise: Long, taxPaise: Long): Int {
        if (taxablePaise <= 0L) return 0
        val raw = taxPaise * 100.0 / taxablePaise
        val nearest: Double = SLABS.minByOrNull { Math.abs(it - raw) } ?: 18.0
        return nearest.toInt()
    }

    /** One row per section and rate, in the shape the GSTR-9 offline tool wants. */
    fun rows(report: Report): List<List<String>> {
        val out = mutableListOf<List<String>>()
        fun add(section: String, what: String, rows: List<RateRow>) {
            for (r in rows) {
                out.add(listOf(section, what + " at " + r.rate + "%", r.bills.toString(),
                    money(r.taxablePaise), money(r.cgstPaise), money(r.sgstPaise),
                    money(r.igstPaise), money(r.taxPaise)))
            }
        }
        add("4A", "B2B supplies", report.b2b)
        add("4B", "B2C large", report.b2cLarge)
        add("4C", "B2C small", report.b2cSmall)
        out.add(listOf("4D", "Credit notes issued", "", money(-report.creditNotePaise),
            "", "", "", money(-report.creditNoteTaxPaise)))
        out.add(listOf("6", "Debit notes issued", "", money(report.debitNotePaise),
            "", "", "", money(report.debitNoteTaxPaise)))
        out.add(listOf("9", "Total turnover", "", money(report.turnoverPaise), "", "", "",
            money(report.outwardTax)))
        out.add(listOf("10", "Input tax credit on purchases", "",
            money(report.purchasesTaxablePaise), money(report.itcCgstPaise),
            money(report.itcSgstPaise), money(report.itcIgstPaise), money(report.itcPaise)))
        out.add(listOf("15", "Tax payable", "", "", "", "", "", money(report.outwardTax)))
        out.add(listOf("16", "Net tax after credit", "", "", "", "", "", money(report.payablePaise)))
        return out
    }

    private fun money(paise: Long): String =
        String.format(java.util.Locale.ENGLISH, "%.2f", paise / 100.0)

    /** Writes the summary as a CSV a CA can open next to the GSTR-9 offline tool. */
    fun writeCsv(db: Db, target: File, fromMs: Long, toMs: Long): File {
        val parent = target.absoluteFile.parentFile
        if (parent != null && !parent.exists()) parent.mkdirs()
        val tmp = File(parent, "." + target.name + ".building")
        tmp.delete()
        var moved = false
        try {
            tmp.bufferedWriter(Charsets.UTF_8).use { w ->
                w.write("\uFEFF")
                w.write("Section,Description,Bills,Taxable,CGST,SGST,IGST,Total\r\n")
                for (row in rows(summary(db, fromMs, toMs))) {
                    w.write(row.joinToString(",") { cell ->
                        if (cell.any { it == ',' || it == '"' }) "\"" + cell.replace("\"", "\"\"") + "\"" else cell
                    })
                    w.write("\r\n")
                }
            }
            java.nio.file.Files.move(tmp.toPath(), target.toPath(),
                StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            moved = true
            return target
        } finally {
            if (!moved) tmp.delete()
        }
    }
}
