package com.swamendu.cckhata.data

import java.io.File
import java.nio.file.StandardCopyOption

/**
 * The day's sales and purchases, as vouchers Tally will import.
 *
 * The point is not to compete with Tally for the books - it is to feed it. A shop bills here and
 * its accountant keeps the accounts there, and the thing that used to be typed twice is now a file.
 *
 * The format is Tally's own XML. Three rules in it are easy to get wrong and fatal if you do:
 *
 *  - **A debit is negative.** Tally marks the leg `ISDEEMEDPOSITIVE = Yes` *and* writes the amount
 *    with a minus sign. Both, not one.
 *  - **The legs must net to zero.** A sales voucher is the party debited for the invoice total, and
 *    the sales and tax ledgers credited for exactly that much.
 *  - **The date is `yyyymmdd`.** Not `dd/mm/yyyy`, not an epoch - Tally's own "uni date".
 *
 * Ledger names must match the company's own, so every name here is a parameter with a sensible
 * default.
 */
object TallyExport {

    data class Ledgers(
        val sales: String = "Sales",
        val cgst: String = "Output CGST",
        val sgst: String = "Output SGST",
        val igst: String = "Output IGST",
        val purchase: String = "Purchase",
        val inputCgst: String = "Input CGST",
        val inputSgst: String = "Input SGST",
        val inputIgst: String = "Input IGST",
        val roundOff: String = "Round Off"
    )

    private fun rupee(paise: Long): String =
        String.format(java.util.Locale.ENGLISH, "%.2f", paise / 100.0)

    /** Tally's uni date: 2026-04-01 becomes 20260401. */
    fun uniDate(iso: String): String {
        val parts = iso.split("/", "-")
        if (parts.size != 3) return ""
        // the app stores dd/MM/yyyy; ISO would be yyyy-MM-dd
        return if (parts[0].length == 4) parts[0] + parts[1] + parts[2]
        else parts[2] + parts[1].padStart(2, '0') + parts[0].padStart(2, '0')
    }

    private fun esc(s: String): String = s
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        .replace("\"", "&quot;")

    private fun leg(w: Appendable, ledger: String, debit: Boolean, paise: Long) {
        w.append("<ALLLEDGERENTRIES.LIST><LEDGERNAME>").append(esc(ledger)).append("</LEDGERNAME>")
        w.append("<ISDEEMEDPOSITIVE>").append(if (debit) "Yes" else "No").append("</ISDEEMEDPOSITIVE>")
        // a debit is written negative - Tally's convention, and reversing it reverses the voucher
        w.append("<AMOUNT>").append(if (debit) "-" else "").append(rupee(paise)).append("</AMOUNT>")
        w.append("</ALLLEDGERENTRIES.LIST>")
    }

    private fun partyLeg(w: Appendable, party: String, paise: Long, billName: String) {
        w.append("<ALLLEDGERENTRIES.LIST><LEDGERNAME>").append(esc(party)).append("</LEDGERNAME>")
        w.append("<ISDEEMEDPOSITIVE>Yes</ISDEEMEDPOSITIVE>")
        w.append("<AMOUNT>-").append(rupee(paise)).append("</AMOUNT>")
        w.append("<BILLALLOCATIONS.LIST><NAME>").append(esc(billName.take(40)))
        w.append("</NAME><BILLTYPE>New Ref</BILLTYPE><AMOUNT>-").append(rupee(paise))
        w.append("</AMOUNT></BILLALLOCATIONS.LIST>")
        w.append("</ALLLEDGERENTRIES.LIST>")
    }

    /**
     * Sales vouchers for a period, written as they are read.
     *
     * A cancelled bill is left out: Tally must not receive a sale that never happened. A quotation
     * was never a sale either.
     */
    fun writeSales(db: Db, target: File, company: String, fromMs: Long, toMs: Long,
                   ledgers: Ledgers = Ledgers()): File {
        TallyCheck.requireClean(db, fromMs, toMs)
        return writeAtomically(target) { w ->
            open(w, company)
            var n = 0
            db.each(
                """SELECT ms, IFNULL(inv,'') AS i, IFNULL(date,'') AS d, IFNULL(buyer,'') AS b,
                          IFNULL(bphone,'') AS p, IFNULL(taxable,0) AS tx, IFNULL(cgst,0) AS c,
                          IFNULL(sgst,0) AS s, IFNULL(igst,0) AS ig, IFNULL(total,0) AS t
                   FROM bills
                   WHERE ms >= ? AND ms < ? AND IFNULL(quote,0)=0 AND IFNULL(cancelled,0)=0
                   ORDER BY ms""", fromMs, toMs
            ) { r ->
                val party = r.string("b").ifBlank { r.string("p") }.ifBlank { "Cash" }
                val total = r.long("t")
                val taxable = r.long("tx")
                val cgst = r.long("c"); val sgst = r.long("s"); val igst = r.long("ig")
                val tax = cgst + sgst + igst
                // the legs must come to exactly the invoice total, or Tally refuses the voucher
                val diff = total - (taxable + tax)

                w.append("<TALLYMESSAGE xmlns:UDF=\"TallyUDF\">")
                w.append("<VOUCHER VCHTYPE=\"Sales\" ACTION=\"Create\" OBJVIEW=\"Accounting Voucher View\">")
                w.append("<DATE>").append(uniDate(r.string("d"))).append("</DATE>")
                w.append("<VOUCHERTYPENAME>Sales</VOUCHERTYPENAME>")
                w.append("<VOUCHERNUMBER>").append(esc(r.string("i"))).append("</VOUCHERNUMBER>")
                w.append("<PARTYLEDGERNAME>").append(esc(party)).append("</PARTYLEDGERNAME>")
                w.append("<NARRATION>").append(esc("Bill " + r.string("i"))).append("</NARRATION>")
                partyLeg(w, party, total, r.string("i"))
                if (taxable != 0L) leg(w, ledgers.sales, debit = false, taxable)
                if (cgst != 0L) leg(w, ledgers.cgst, debit = false, cgst)
                if (sgst != 0L) leg(w, ledgers.sgst, debit = false, sgst)
                if (igst != 0L) leg(w, ledgers.igst, debit = false, igst)
                if (diff != 0L) leg(w, ledgers.roundOff, debit = diff > 0, Math.abs(diff))
                w.append("</VOUCHER></TALLYMESSAGE>")
                n++
            }
            close(w)
            n
        }
    }

    /**
     * Purchase vouchers for a period: the distributor is credited, the purchase and the input tax
     * are debited - the mirror image of a sale.
     */
    fun writePurchases(db: Db, target: File, company: String, year: String,
                       ledgers: Ledgers = Ledgers()): File =
        writeAtomically(target) { w ->
            open(w, company, reportName = "Vouchers")
            db.each(
                """SELECT IFNULL(no,'') AS n, IFNULL(date,'') AS d, IFNULL(distributor,'') AS s,
                          IFNULL(taxable,0) AS tx, IFNULL(gst,0) AS g, IFNULL(total,0) AS t
                   FROM grn WHERE substr(date, 7, 4) = ? ORDER BY id""", year
            ) { r ->
                val party = r.string("s").ifBlank { "Sundry Creditor" }
                val total = r.long("t")
                val taxable = r.long("tx")
                val gst = r.long("g")
                val diff = total - (taxable + gst)

                w.append("<TALLYMESSAGE xmlns:UDF=\"TallyUDF\">")
                w.append("<VOUCHER VCHTYPE=\"Purchase\" ACTION=\"Create\" OBJVIEW=\"Accounting Voucher View\">")
                w.append("<DATE>").append(uniDate(r.string("d"))).append("</DATE>")
                w.append("<VOUCHERTYPENAME>Purchase</VOUCHERTYPENAME>")
                w.append("<VOUCHERNUMBER>").append(esc(r.string("n"))).append("</VOUCHERNUMBER>")
                w.append("<PARTYLEDGERNAME>").append(esc(party)).append("</PARTYLEDGERNAME>")
                w.append("<NARRATION>").append(esc("Challan " + r.string("n"))).append("</NARRATION>")
                // the distributor is credited, so this leg is not a debit
                w.append("<ALLLEDGERENTRIES.LIST><LEDGERNAME>").append(esc(party)).append("</LEDGERNAME>")
                w.append("<ISDEEMEDPOSITIVE>No</ISDEEMEDPOSITIVE><AMOUNT>").append(rupee(total))
                w.append("</AMOUNT></ALLLEDGERENTRIES.LIST>")
                if (taxable != 0L) leg(w, ledgers.purchase, debit = true, taxable)
                if (gst != 0L) leg(w, ledgers.inputCgst, debit = true, gst / 2)
                if (gst != 0L) leg(w, ledgers.inputSgst, debit = true, gst - gst / 2)
                if (diff != 0L) leg(w, ledgers.roundOff, debit = diff < 0, Math.abs(diff))
                w.append("</VOUCHER></TALLYMESSAGE>")
            }
            close(w)
            0
        }


    /**
     * Credit and debit notes as vouchers, so the accountant's books show the reversals too.
     *
     * A credit note reduces what the customer owes and reverses the output tax; a debit note takes
     * a purchase back from the distributor and reverses the input tax.
     */
    fun writeNotes(db: Db, target: File, company: String, fromMs: Long, toMs: Long,
                   ledgers: Ledgers = Ledgers()): File =
        writeAtomically(target) { w ->
            open(w, company)
            db.each(
                """SELECT IFNULL(cnNo,'') AS n, IFNULL(date,'') AS d, IFNULL(billInv,'') AS bi,
                          IFNULL(taxable,0) AS tx, IFNULL(cgst,0) AS c, IFNULL(sgst,0) AS sg,
                          IFNULL(igst,0) AS ig
                   FROM credit_notes WHERE ms >= ? AND ms < ? ORDER BY ms""", fromMs, toMs
            ) { r ->
                val taxable = r.long("tx")
                val tax = r.long("c") + r.long("sg") + r.long("ig")
                w.append("<TALLYMESSAGE xmlns:UDF=\"TallyUDF\">")
                w.append("<VOUCHER VCHTYPE=\"Credit Note\" ACTION=\"Create\" OBJVIEW=\"Accounting Voucher View\">")
                w.append("<DATE>").append(uniDate(r.string("d"))).append("</DATE>")
                w.append("<VOUCHERTYPENAME>Credit Note</VOUCHERTYPENAME>")
                w.append("<VOUCHERNUMBER>").append(esc(r.string("n"))).append("</VOUCHERNUMBER>")
                w.append("<NARRATION>").append(esc("Against bill " + r.string("bi"))).append("</NARRATION>")
                if (taxable != 0L) leg(w, ledgers.sales, debit = true, taxable)
                if (r.long("c") != 0L) leg(w, ledgers.cgst, debit = true, r.long("c"))
                if (r.long("sg") != 0L) leg(w, ledgers.sgst, debit = true, r.long("sg"))
                if (r.long("ig") != 0L) leg(w, ledgers.igst, debit = true, r.long("ig"))
                if (taxable + tax != 0L) {
                    w.append("<ALLLEDGERENTRIES.LIST><LEDGERNAME>Sundry Debtors</LEDGERNAME>")
                    w.append("<ISDEEMEDPOSITIVE>No</ISDEEMEDPOSITIVE><AMOUNT>")
                    w.append(rupee(taxable + tax)).append("</AMOUNT></ALLLEDGERENTRIES.LIST>")
                }
                w.append("</VOUCHER></TALLYMESSAGE>")
            }
            db.each(
                """SELECT IFNULL(no,'') AS n, IFNULL(date,'') AS d, IFNULL(distributor,'') AS s,
                          IFNULL(taxable,0) AS tx, IFNULL(gst,0) AS g
                   FROM debit_notes WHERE ms >= ? AND ms < ? ORDER BY ms""", fromMs, toMs
            ) { r ->
                val taxable = r.long("tx")
                val gst = r.long("g")
                val party = r.string("s").ifBlank { "Sundry Creditor" }
                w.append("<TALLYMESSAGE xmlns:UDF=\"TallyUDF\">")
                w.append("<VOUCHER VCHTYPE=\"Debit Note\" ACTION=\"Create\" OBJVIEW=\"Accounting Voucher View\">")
                w.append("<DATE>").append(uniDate(r.string("d"))).append("</DATE>")
                w.append("<VOUCHERTYPENAME>Debit Note</VOUCHERTYPENAME>")
                w.append("<VOUCHERNUMBER>").append(esc(r.string("n"))).append("</VOUCHERNUMBER>")
                w.append("<NARRATION>").append(esc("Returned to " + party)).append("</NARRATION>")
                w.append("<ALLLEDGERENTRIES.LIST><LEDGERNAME>").append(esc(party)).append("</LEDGERNAME>")
                w.append("<ISDEEMEDPOSITIVE>Yes</ISDEEMEDPOSITIVE><AMOUNT>-")
                w.append(rupee(taxable + gst)).append("</AMOUNT></ALLLEDGERENTRIES.LIST>")
                if (taxable != 0L) leg(w, ledgers.purchase, debit = false, taxable)
                if (gst != 0L) leg(w, ledgers.inputCgst, debit = false, gst / 2)
                if (gst != 0L) leg(w, ledgers.inputSgst, debit = false, gst - gst / 2)
                w.append("</VOUCHER></TALLYMESSAGE>")
            }
            close(w)
            0
        }

    private fun open(w: Appendable, company: String, reportName: String = "Vouchers") {
        w.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>")
        w.append("<ENVELOPE><HEADER><TALLYREQUEST>Import Data</TALLYREQUEST></HEADER><BODY>")
        w.append("<IMPORTDATA><REQUESTDESC><REPORTNAME>").append(reportName).append("</REPORTNAME>")
        w.append("<STATICVARIABLES><SVCURRENTCOMPANY>").append(esc(company))
        w.append("</SVCURRENTCOMPANY></STATICVARIABLES></REQUESTDESC><REQUESTDATA>")
    }

    private fun close(w: Appendable) {
        w.append("</REQUESTDATA></IMPORTDATA></BODY></ENVELOPE>")
    }

    /** Writes to a temporary file and moves it into place, so a half file is never left behind. */
    private fun writeAtomically(target: File, block: (Appendable) -> Int): File {
        val parent = target.absoluteFile.parentFile
        if (parent != null && !parent.exists()) parent.mkdirs()
        val tmp = File(parent, "." + target.name + ".building")
        tmp.delete()
        var moved = false
        try {
            tmp.bufferedWriter(Charsets.UTF_8).use { w -> block(w) }
            java.nio.file.Files.move(tmp.toPath(), target.toPath(),
                StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            moved = true
            return target
        } finally {
            if (!moved) tmp.delete()
        }
    }

    /** One sentence for the screen. */
    fun describe(file: File, bills: Int): String =
        bills.toString() + " vouchers, " +
            String.format(java.util.Locale.ENGLISH, "%.1f KB", file.length() / 1024.0) +
            " - import it in Tally with Gateway of Tally, Import Data"
}
