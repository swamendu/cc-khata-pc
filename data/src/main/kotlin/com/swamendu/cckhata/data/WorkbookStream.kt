package com.swamendu.cckhata.data

import java.io.File

/**
 * The whole book as a workbook, written as it is read.
 *
 * Every sheet here is a view the app already computes, so the workbook and the screen cannot
 * disagree. The bills are split by financial year because a sheet holds at most 1,048,576 rows -
 * Excel's limit, not ours.
 */
object WorkbookStream {

    private fun money(paise: Long): XlsxStream.Cell =
        XlsxStream.Cell.Num(paise / 100.0)

    private fun text(s: String?): XlsxStream.Cell = XlsxStream.Cell.Text(s ?: "")

    /** One sheet per financial year for the bills, then the supporting sheets. */
    fun sheets(db: Db): List<XlsxStream.Sheet> {
        val out = mutableListOf<XlsxStream.Sheet>()

        // ---- bills, a sheet per financial year
        val years = db.query(
            "SELECT DISTINCT substr(date, 7, 4) AS y FROM bills WHERE IFNULL(date,'') <> '' ORDER BY y"
        ).mapNotNull { it["y"] as? String }.filter { it.length == 4 }

        val header = listOf("Invoice", "Date", "Buyer", "Phone", "GSTIN", "State",
            "Taxable", "CGST", "SGST", "IGST", "Total", "Status")

        for (y in years) {
            out.add(XlsxStream.Sheet("Bills " + y, header) { emit ->
                db.each(
                    """SELECT inv, IFNULL(date,'') AS d, IFNULL(buyer,'') AS b, IFNULL(bphone,'') AS p,
                              IFNULL(bgst,'') AS g, IFNULL(bstate,'') AS s, IFNULL(taxable,0) AS tx,
                              IFNULL(cgst,0) AS c, IFNULL(sgst,0) AS sg, IFNULL(igst,0) AS ig,
                              IFNULL(total,0) AS t, IFNULL(quote,0) AS q, IFNULL(cancelled,0) AS x
                       FROM bills WHERE substr(date, 7, 4) = ? ORDER BY ms""", y
                ) { r ->
                    val status = when {
                        r.int("x") != 0 -> "CANCELLED"
                        r.int("q") != 0 -> "QUOTATION"
                        else -> "BILL"
                    }
                    emit(listOf(text(r.string("inv")), text(r.string("d")), text(r.string("b")),
                        text(r.string("p")), text(r.string("g")), text(r.string("s")),
                        money(r.long("tx")), money(r.long("c")), money(r.long("sg")),
                        money(r.long("ig")), money(r.long("t")), text(status)))
                }
            })
        }

        // ---- bill lines, with the IMEI as text so Excel cannot turn it into 3.58E+14
        out.add(XlsxStream.Sheet("Bill lines",
            listOf("Invoice", "Model", "Brand", "IMEI", "HSN", "Qty", "Rate", "Discount", "GST%", "Amount")) { emit ->
            db.each("SELECT inv, IFNULL(lines,'[]') AS l FROM bills ORDER BY ms") { r ->
                for (line in BillView.parseLines(r.string("l"))) {
                    emit(listOf(text(r.string("inv")), text(line.model), text(line.brand),
                        text(line.serial), text(line.hsn), XlsxStream.Cell.Num(line.qty),
                        XlsxStream.Cell.Num(line.ratePaise / 100.0), XlsxStream.Cell.Num(line.discount),
                        XlsxStream.Cell.Num(line.gstRate), XlsxStream.Cell.Num(line.amountPaise / 100.0)))
                }
            }
        })

        out.add(XlsxStream.Sheet("Stock",
            listOf("Model", "Serial", "Status", "Cost", "MRP", "Date in")) { emit ->
            db.each(
                "SELECT IFNULL(sku,'') AS k, IFNULL(serial1,'') AS s, IFNULL(status,'') AS st, " +
                    "IFNULL(cost,0) AS c, IFNULL(mrp,0) AS m, IFNULL(dateIn,'') AS d FROM units ORDER BY sku, serial1"
            ) { r ->
                emit(listOf(text(r.string("k")), text(r.string("s")), text(r.string("st")),
                    money(r.long("c")), money(r.long("m")), text(r.string("d"))))
            }
        })

        out.add(XlsxStream.Sheet("Customers",
            listOf("Phone", "Name", "Bills", "First", "Last")) { emit ->
            db.each("SELECT phone, IFNULL(name,'') AS n, IFNULL(bills,0) AS b, IFNULL(firstMs,0) AS f, " +
                "IFNULL(lastMs,0) AS l FROM customers ORDER BY phone") { r ->
                emit(listOf(text(r.string("phone")), text(r.string("n")),
                    XlsxStream.Cell.Num(r.long("b").toDouble()),
                    text(day(r.long("f"))), text(day(r.long("l")))))
            }
        })

        out.add(XlsxStream.Sheet("Purchases",
            listOf("Challan", "Date", "Distributor", "Total")) { emit ->
            db.each("SELECT IFNULL(no,'') AS n, IFNULL(date,'') AS d, IFNULL(distributor,'') AS s, " +
                "IFNULL(total,0) AS t FROM grn ORDER BY ms") { r ->
                emit(listOf(text(r.string("n")), text(r.string("d")), text(r.string("s")),
                    money(r.long("t"))))
            }
        })

        out.add(XlsxStream.Sheet("Payables",
            listOf("Distributor", "Billed", "Paid", "Returned", "Balance")) { emit ->
            for (p in Payables.outstanding(db)) {
                emit(listOf(text(p.distributor), money(p.billedPaise), money(p.paidPaise),
                    money(p.returnedPaise), money(p.balancePaise)))
            }
        })

        out.add(XlsxStream.Sheet("GST",
            listOf("Invoice", "Date", "GSTIN", "Section", "Taxable", "CGST", "SGST", "IGST", "Total")) { emit ->
            db.each(
                """SELECT IFNULL(inv,'') AS i, IFNULL(date,'') AS d, IFNULL(bgst,'') AS g,
                          IFNULL(taxable,0) AS tx, IFNULL(cgst,0) AS c, IFNULL(sgst,0) AS sg,
                          IFNULL(igst,0) AS ig, IFNULL(total,0) AS t, IFNULL(interState,0) AS x
                   FROM bills WHERE IFNULL(quote,0)=0 AND IFNULL(cancelled,0)=0 ORDER BY ms"""
            ) { r ->
                val section = com.swamendu.cckhata.domain.gstrSection(
                    r.string("g"), r.long("t") / 100.0, r.int("x") != 0, 0L)
                emit(listOf(text(r.string("i")), text(r.string("d")), text(r.string("g")),
                    text(section), money(r.long("tx")), money(r.long("c")),
                    money(r.long("sg")), money(r.long("ig")), money(r.long("t"))))
            }
        })

        out.add(XlsxStream.Sheet("Debit notes",
            listOf("Number", "Date", "Distributor", "Model", "IMEI", "Taxable", "GST", "Total", "Reason")) { emit ->
            db.each(
                "SELECT IFNULL(dnNo,'') AS n, IFNULL(date,'') AS d, IFNULL(distributor,'') AS s, " +
                    "IFNULL(model,'') AS m, IFNULL(imei,'') AS i, IFNULL(taxable,0) AS tx, " +
                    "IFNULL(gst,0) AS g, IFNULL(total,0) AS t, IFNULL(reason,'') AS r FROM debit_notes ORDER BY ms"
            ) { r ->
                emit(listOf(text(r.string("n")), text(r.string("d")), text(r.string("s")),
                    text(r.string("m")), text(r.string("i")), money(r.long("tx")),
                    money(r.long("g")), money(r.long("t")), text(r.string("r"))))
            }
        })

        return out
    }

    private fun day(ms: Long): String =
        if (ms <= 0L) "" else java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale.ENGLISH)
            .format(java.util.Date(ms))

    /** Writes the workbook, streaming every row. */
    fun write(db: Db, target: File, progress: ((String, Long) -> Unit)? = null): File =
        XlsxStream.write(target, sheets(db), progress)

    /**
     * One CSV per sheet, for the tools that prefer them.
     *
     * Written with a UTF-8 byte-order mark so Excel opens rupee signs correctly, and every value
     * quoted only when it must be - a CA importing into Tally or a GST utility wants plain RFC 4180.
     */
    fun writeCsvs(db: Db, dir: File): List<File> {
        if (!dir.exists()) dir.mkdirs()
        val files = mutableListOf<File>()
        for (sheet in sheets(db)) {
            val f = File(dir, safeName(sheet.name) + ".csv")
            f.bufferedWriter(Charsets.UTF_8).use { w ->
                w.write("\uFEFF")
                w.write(sheet.header.joinToString(",") { csvText(it) })
                w.write("\r\n")
                sheet.body { cells ->
                    w.write(cells.joinToString(",") { csv(it) })
                    w.write("\r\n")
                }
            }
            files.add(f)
        }
        return files
    }

    private fun safeName(s: String): String = s.replace(Regex("[:\\\\/?*\\[\\]|]"), "-").trim()

    /** A plain header cell, quoted the same way a value is. */
    private fun csvText(v: String): String =
        if (v.any { it == ',' || it == '"' || it == '\n' || it == '\r' })
            "\"" + v.replace("\"", "\"\"") + "\"" else v

    private fun csv(cell: XlsxStream.Cell): String = when (cell) {
        is XlsxStream.Cell.Text -> {
            val v = cell.v
            if (v.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + v.replace("\"", "\"\"") + "\"" else v
        }
        is XlsxStream.Cell.Num -> String.format(java.util.Locale.ENGLISH, "%.2f", cell.v)
        XlsxStream.Cell.Blank -> ""
    }
}
