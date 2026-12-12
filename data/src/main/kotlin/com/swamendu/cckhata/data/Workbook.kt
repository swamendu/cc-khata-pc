package com.swamendu.cckhata.data

import java.io.File

/**
 * The whole book, in one spreadsheet.
 *
 * A shop's CA asks for the year's figures once and expects a workbook, not eight screenshots. Every
 * sheet here is a view the app already computes - nothing is recalculated in a second place, so the
 * workbook and the screen cannot disagree.
 *
 * Written with the same hand-rolled writer as the Installation Register, so no spreadsheet library
 * is added to the installer.
 */
object Workbook {

    /** Money as the shop reads it: rupees with two decimals, never paise. */
    private fun money(paise: Long): String =
        String.format(java.util.Locale.ENGLISH, "%.2f", paise / 100.0)

    private fun header(vararg names: String): List<String> = names.toList()

    fun build(db: Db): List<Pair<String, List<List<String>>>> {
        val sheets = mutableListOf<Pair<String, List<List<String>>>>()

        // ---- bills
        val bills = mutableListOf<List<String>>()
        bills.add(header("Invoice", "Date", "Buyer", "Phone", "GSTIN", "State", "Taxable",
            "CGST", "SGST", "IGST", "Total", "Status"))
        for (r in db.query(
            """SELECT inv, IFNULL(date,'') AS d, IFNULL(buyer,'') AS b, IFNULL(bphone,'') AS p,
                      IFNULL(bgst,'') AS g, IFNULL(bstate,'') AS s, IFNULL(taxable,0) AS tx,
                      IFNULL(cgst,0) AS c, IFNULL(sgst,0) AS sg, IFNULL(igst,0) AS ig,
                      IFNULL(total,0) AS t, IFNULL(quote,0) AS q, IFNULL(cancelled,0) AS x
               FROM bills ORDER BY ms"""
        )) {
            val status = when {
                ((r["x"] as? Number)?.toInt() ?: 0) != 0 -> "CANCELLED"
                ((r["q"] as? Number)?.toInt() ?: 0) != 0 -> "QUOTATION"
                else -> "BILL"
            }
            bills.add(listOf(
                r["inv"] as? String ?: "", r["d"] as? String ?: "", r["b"] as? String ?: "",
                r["p"] as? String ?: "", r["g"] as? String ?: "", r["s"] as? String ?: "",
                money((r["tx"] as? Number)?.toLong() ?: 0L), money((r["c"] as? Number)?.toLong() ?: 0L),
                money((r["sg"] as? Number)?.toLong() ?: 0L), money((r["ig"] as? Number)?.toLong() ?: 0L),
                money((r["t"] as? Number)?.toLong() ?: 0L), status
            ))
        }
        sheets.add("Bills" to bills)

        // ---- what was on each bill
        val lines = mutableListOf<List<String>>()
        lines.add(header("Invoice", "Model", "Brand", "Serial", "HSN", "Qty", "Rate", "Discount", "GST %", "Amount"))
        for (r in db.query("SELECT inv, IFNULL(lines,'') AS l FROM bills ORDER BY ms")) {
            val inv = r["inv"] as? String ?: ""
            for (l in BillView.parseLines(r["l"] as? String ?: "")) {
                lines.add(listOf(inv, l.model, l.brand, l.serial, l.hsn,
                    String.format(java.util.Locale.ENGLISH, "%.2f", l.qty),
                    money(l.ratePaise), String.format(java.util.Locale.ENGLISH, "%.2f", l.discount),
                    String.format(java.util.Locale.ENGLISH, "%.2f", l.gstRate), money(l.amountPaise)))
            }
        }
        sheets.add("Bill lines" to lines)

        // ---- the shelf
        val stock = mutableListOf<List<String>>()
        stock.add(header("Model", "Serial", "Status", "Cost", "Date in"))
        for (r in db.query(
            "SELECT IFNULL(sku,'') AS m, IFNULL(serial1,'') AS s, IFNULL(status,'') AS st, " +
                "IFNULL(cost,0) AS c, IFNULL(dateIn,'') AS d FROM units ORDER BY sku, serial1"
        )) {
            stock.add(listOf(r["m"] as? String ?: "", r["s"] as? String ?: "", r["st"] as? String ?: "",
                money((r["c"] as? Number)?.toLong() ?: 0L), r["d"] as? String ?: ""))
        }
        sheets.add("Stock" to stock)

        // ---- customers
        val cust = mutableListOf<List<String>>()
        cust.add(header("Phone", "Name", "Bills", "First", "Last"))
        for (r in db.query("SELECT phone, IFNULL(name,'') AS n, IFNULL(bills,0) AS b, IFNULL(firstMs,0) AS f, IFNULL(lastMs,0) AS l FROM customers ORDER BY name")) {
            cust.add(listOf(r["phone"] as? String ?: "", r["n"] as? String ?: "",
                ((r["b"] as? Number)?.toInt() ?: 0).toString(),
                ((r["f"] as? Number)?.toLong() ?: 0L).toString(), ((r["l"] as? Number)?.toLong() ?: 0L).toString()))
        }
        sheets.add("Customers" to cust)

        // ---- what was received
        val purchases = mutableListOf<List<String>>()
        purchases.add(header("Distributor", "Invoice", "Date", "Total"))
        for (r in db.query("SELECT distributor, IFNULL(no,'') AS i, IFNULL(date,'') AS d, IFNULL(total,0) AS t FROM grn ORDER BY createdMs")) {
            purchases.add(listOf(r["distributor"] as? String ?: "", r["i"] as? String ?: "",
                r["d"] as? String ?: "", money((r["t"] as? Number)?.toLong() ?: 0L)))
        }
        sheets.add("Purchases" to purchases)

        // ---- what is still owed, with returns already taken off
        val pay = mutableListOf<List<String>>()
        pay.add(header("Distributor", "Billed", "Paid", "Returned", "Balance"))
        for (o in Payables.outstanding(db)) {
            pay.add(listOf(o.distributor, money(o.billedPaise), money(o.paidPaise),
                money(o.returnedPaise), money(o.balancePaise)))
        }
        sheets.add("Payables" to pay)

        // ---- the tax the CA actually wants
        val gst = mutableListOf<List<String>>()
        gst.add(header("Invoice", "Date", "Taxable", "CGST", "SGST", "IGST", "Total"))
        for (r in db.query(
            """SELECT inv, IFNULL(date,'') AS d, IFNULL(taxable,0) AS tx, IFNULL(cgst,0) AS c,
                      IFNULL(sgst,0) AS sg, IFNULL(igst,0) AS ig, IFNULL(total,0) AS t
               FROM bills WHERE IFNULL(quote,0)=0 AND IFNULL(cancelled,0)=0 ORDER BY ms"""
        )) {
            gst.add(listOf(r["inv"] as? String ?: "", r["d"] as? String ?: "",
                money((r["tx"] as? Number)?.toLong() ?: 0L), money((r["c"] as? Number)?.toLong() ?: 0L),
                money((r["sg"] as? Number)?.toLong() ?: 0L), money((r["ig"] as? Number)?.toLong() ?: 0L),
                money((r["t"] as? Number)?.toLong() ?: 0L)))
        }
        sheets.add("GST" to gst)

        // ---- notes issued
        val notes = mutableListOf<List<String>>()
        notes.add(header("Number", "Date", "Distributor", "Model", "Serial", "Taxable", "GST", "Total", "Reason"))
        for (n in DebitNotes.list(db, 10_000)) {
            notes.add(listOf(n.no, n.date, n.distributor, n.model, n.imei,
                money(n.taxablePaise), money(n.gstPaise), money(n.totalPaise), n.reason))
        }
        sheets.add("Debit notes" to notes)

        return sheets
    }

    /**
     * Writes the workbook and returns the file.
     *
     * Streamed, not assembled: five lakh bills used to run out of memory here before a byte was
     * written. The bills are split by financial year because a sheet holds at most 1,048,576 rows.
     */
    fun write(db: Db, target: File): File = WorkbookStream.write(db, target)

    /** One CSV per sheet, for the tools that prefer them. */
    fun writeCsvs(db: Db, dir: File): List<File> = WorkbookStream.writeCsvs(db, dir)
}
