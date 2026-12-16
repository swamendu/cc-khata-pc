package com.swamendu.cckhata.data

import com.swamendu.cckhata.domain.BillItem
import com.swamendu.cckhata.domain.BillTotalsPaise
import com.swamendu.cckhata.domain.InvoiceNumber
import com.swamendu.cckhata.domain.Paise
import com.swamendu.cckhata.domain.computeBillPaise
import java.util.Calendar

data class NewBillLine(
    val model: String = "",
    val qty: Double = 1.0,
    val rate: Double = 0.0,
    val discount: Double = 0.0,
    val gstRate: Double = 18.0,
    val cost: Double = 0.0,
    val serial: String = "",
    val category: String = "mobile",
    val brand: String = "",
    val hsn: String = "",
    /** A phone taken in trade on this line: tax falls on the margin alone. */
    val marginCost: Double = 0.0
)

data class NewBill(
    /** A quotation is not a sale: it is stored, numbered and printed, but never counted. */
    val quote: Boolean = false,
    val buyerName: String = "",
    val buyerPhone: String = "",
    val buyerGst: String = "",
    val buyerState: String = "",
    /** FINANCE|lender|months|emi|disbursed|loanId, exactly as the Android app stores it. */
    val finance: String = "",
    val buyerPan: String = "",
    val form97: Boolean = false,
    val buyerAddr1: String = "",
    val buyerAddr2: String = "",
    val buyerLandmark: String = "",
    val buyerPin: String = "",
    val lines: List<NewBillLine> = emptyList(),
    val billDiscount: Double = 0.0,
    val exchange: Double = 0.0,
    val cash: Double = 0.0,
    val upi: Double = 0.0,
    val card: Double = 0.0,
    val financed: Double = 0.0,
    val salesman: String = ""
)

data class SavedBill(val inv: String, val totals: BillTotalsPaise)

object Billing {

    /** The last ten digits of a phone number: what makes two entries the same customer. */
    fun normalisePhone(raw: String): String {
        val digits = raw.filter { it.isDigit() }
        return if (digits.length > 10) digits.takeLast(10) else digits
    }

    fun currentFy(now: Long = System.currentTimeMillis()): String {
        val c = Calendar.getInstance().apply { timeInMillis = now }
        return InvoiceNumber.financialYear(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1)
    }

    /**
     * A cancelled bill never happened, but its number did.
     *
     * The stock comes back to the shelf, the reason is recorded, and the number stays spent - a
     * voided invoice is never reissued, because the series must stay consecutive and honest.
     */
    fun cancel(db: Db, inv: String, reason: String): Long {
        require(reason.isNotBlank()) { "a cancellation needs a reason" }
        val row = db.query("SELECT ms, IFNULL(cancelled,0) AS c FROM bills WHERE inv = ?", inv.trim())
            .firstOrNull() ?: throw IllegalStateException("no bill numbered " + inv)
        if (((row["c"] as? Number)?.toInt() ?: 0) != 0) {
            throw IllegalStateException("that bill is already cancelled")
        }
        val ms = (row["ms"] as? Number)?.toLong() ?: 0L
        db.tx {
            db.update("UPDATE bills SET cancelled = 1, cancelReason = ? WHERE ms = ?", reason.trim(), ms)
            db.update("UPDATE units SET status = 'IN_STOCK', billMs = 0 WHERE billMs = ?", ms)
        }
        return ms
    }

    fun today(now: Long = System.currentTimeMillis()): String {
        val c = Calendar.getInstance().apply { timeInMillis = now }
        return String.format("%02d/%02d/%04d", c.get(Calendar.DAY_OF_MONTH),
            c.get(Calendar.MONTH) + 1, c.get(Calendar.YEAR))
    }

    /**
     * The next invoice number for this outlet.
     *
     * The counter lives on the branch row and is moved in the same transaction as the bill, so two
     * tills cannot mint the same number. A unique index on bills(inv) is the second guard: if this
     * ever loses a race, the insert fails instead of printing a duplicate.
     */
    fun allocateInvoiceNo(db: Db, outletCode: String, now: Long = System.currentTimeMillis()): String {
        val row = db.query("SELECT nextSerial, serialMonth FROM branches WHERE code = ?", outletCode)
            .firstOrNull() ?: throw IllegalStateException("no outlet " + outletCode)
        val fy = currentFy(now)
        val storedFy = row["serialMonth"] as? String ?: ""
        // serialMonth now holds the financial year; a new year restarts at one
        val serial = if (storedFy == fy) ((row["nextSerial"] as? Number)?.toInt() ?: 1) else 1
        val inv = InvoiceNumber.format(outletCode, fy, serial)
        db.update("UPDATE branches SET nextSerial = ?, serialMonth = ? WHERE code = ?",
            serial + 1, fy, outletCode)
        return inv
    }

    fun totalsFor(bill: NewBill, sellerState: String, divisor: Boolean = true): BillTotalsPaise = computeBillPaise(
        items = bill.lines.map { BillItem(it.qty, it.rate, it.discount, it.gstRate, it.marginCost) },
        billDiscountRupees = bill.billDiscount,
        exchangeRupees = bill.exchange,
        cashRupees = bill.cash,
        upiRupees = bill.upi,
        cardRupees = bill.card,
        sellerState = sellerState,
        buyerState = bill.buyerState,
        financedRupees = bill.financed,
        divisor = divisor
    )

    fun saveBill(db: Db, outletCode: String, bill: NewBill, now: Long = System.currentTimeMillis(),
                 divisor: Boolean = true): SavedBill {
        // A bill with nothing on it is not a sale. Saving one burns an invoice number out of the
        // shop's annual series, puts a zero-rupee bill into the day's takings, and lands in GSTR-1
        // as a B2C supply of nothing - all from pressing Save on an empty form.
        require(bill.lines.isNotEmpty()) { "a bill needs at least one item on it" }
        require(bill.lines.any { it.qty > 0.0 }) { "a bill needs at least one item with a quantity" }
        return saveBillChecked(db, outletCode, bill, now, divisor)
    }

    private fun saveBillChecked(db: Db, outletCode: String, bill: NewBill, now: Long,
                                divisor: Boolean): SavedBill =
        db.tx {
            // ms is the primary key, so two bills in the same millisecond would collide.
            // Take the later of the clock and one past the last bill already saved.
            val lastMs = (db.query("SELECT IFNULL(MAX(ms),0) AS m FROM bills")
                .firstOrNull()?.get("m") as? Number)?.toLong() ?: 0L
            val billMs = maxOf(now, lastMs + 1)
            val inv = allocateInvoiceNo(db, outletCode, now)
            // the customer list is read from its own table, so a sale must put the buyer there.
            // Without this a new shop bills all day and still shows an empty Customers screen,
            // until somebody remembers to press "Rebuild customers" in Diagnostics.
            if (bill.buyerPhone.isNotBlank() && !bill.quote) {
                // the same person types their number four ways: 9820000001, +91 9820000001,
                // 09820000001, 98200-00001. The list must hold one customer, not four.
                val phone = normalisePhone(bill.buyerPhone)
                val name = bill.buyerName.trim()
                db.update(
                    """INSERT INTO customers(phone, name, addr1, addr2, pin, gst, state, firstMs, lastMs, bills)
                       VALUES(?,?,?,?,?,?,?,?,?,1)
                       ON CONFLICT(phone) DO UPDATE SET
                         name = CASE WHEN excluded.name <> '' THEN excluded.name ELSE customers.name END,
                         addr1 = CASE WHEN excluded.addr1 <> '' THEN excluded.addr1 ELSE customers.addr1 END,
                         addr2 = CASE WHEN excluded.addr2 <> '' THEN excluded.addr2 ELSE customers.addr2 END,
                         pin = CASE WHEN excluded.pin <> '' THEN excluded.pin ELSE customers.pin END,
                         gst = CASE WHEN excluded.gst <> '' THEN excluded.gst ELSE customers.gst END,
                         state = CASE WHEN excluded.state <> '' THEN excluded.state ELSE customers.state END,
                         firstMs = CASE WHEN customers.firstMs = 0 THEN excluded.firstMs ELSE customers.firstMs END,
                         lastMs = MAX(customers.lastMs, excluded.lastMs),
                         bills = customers.bills + 1""",
                    phone, name, bill.buyerAddr1.trim(), bill.buyerAddr2.trim(),
                    bill.buyerPin.trim(), bill.buyerGst.trim(), bill.buyerState.trim(),
                    now, now
                )
            }
            val branch = db.query("SELECT state, gstin, series FROM branches WHERE code = ?", outletCode)
                .firstOrNull()
            val sellerState = branch?.get("state") as? String ?: "21"
            val gstin = branch?.get("gstin") as? String ?: ""
            val series = inv.substringBeforeLast('/', inv)

            // a bill is a list of things that were sold, and each of them has a name. A line
            // with nothing in it used to save: the stock guard skipped it because it had neither
            // a serial nor a model, and the invoice went out with a blank row.
            val unnamed = bill.lines.indexOfFirst { it.model.isBlank() }
            if (unnamed >= 0) {
                throw IllegalStateException("line " + (unnamed + 1) + " has no product name")
            }

            // The same handset listed twice on one invoice. Each line passed the stock gate on its
            // own, because both were in stock when the bill was checked - the duplicate only became
            // visible when the shelf was written back. A phone sold twice on one bill is a phone the
            // shop has promised twice.
            val seen = HashMap<String, Int>()
            for ((i, l) in bill.lines.withIndex()) {
                val sn = l.serial.trim().uppercase()
                if (sn.isEmpty()) continue
                val first = seen.putIfAbsent(sn, i)
                if (first != null) {
                    throw IllegalStateException("the same handset is on line " + (first + 1) +
                        " and line " + (i + 1) + ": " + sn)
                }
            }

            // the one rule that blocks: no serial in stock, no bill
            val entries = Stock.entries(db, outletCode)
            for (l in bill.lines) {
                if (l.serial.isBlank() && l.model.isBlank()) continue
                val problem = com.swamendu.cckhata.domain.billLineProblem(
                    entries, l.category, l.serial, l.model, l.qty
                )
                if (problem != null) throw IllegalStateException(l.model + ": " + problem.message)
            }

            val t = totalsFor(bill, sellerState, divisor)

            // the two gates are not warnings: above these thresholds the invoice would be short of
            // a particular the law requires, so it does not get written
            val gateStop = com.swamendu.cckhata.domain.billGateProblems(
                taxableRupees = t.taxable.value / 100.0,
                totalRupees = t.grand.value / 100.0,
                buyerName = bill.buyerName,
                buyerAddr = (bill.buyerAddr1 + " " + bill.buyerAddr2).trim(),
                buyerState = bill.buyerState,
                buyerGst = bill.buyerGst,
                pan = bill.buyerPan,
                form97 = bill.form97
            )
            if (gateStop.isNotEmpty()) throw IllegalStateException(gateStop.first())
            val cogs = Paise.of(bill.lines.sumOf { it.cost * it.qty })
            val profit = t.grand - cogs
            val mode = when {
                bill.financed > 0 -> "Finance"
                bill.card > 0 && bill.cash <= 0 && bill.upi <= 0 -> "Card"
                bill.upi > 0 && bill.cash <= 0 && bill.card <= 0 -> "UPI"
                else -> "Cash"
            }

            db.update(
                """INSERT INTO bills(ms, quote, inv, date, payMode, buyer, bgst, bphone, bstate,
                   total, taxable, cgst, sgst, igst, tax, interState, cogs, profit, paid, balance,
                   cash, upi, card, seller, lines, cancelled, branch, series, salesman, gstin,
                   baddr1, baddr2, blmk, bpin, bd, bpan, form97, finance, roundOff, exchange)
                   VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,0,?,?,?,?,?,?,?,?,?,?,?,?,?,?)""",
                billMs, if (bill.quote) 1 else 0, inv, today(billMs), mode, bill.buyerName, bill.buyerGst, bill.buyerPhone, bill.buyerState,
                t.grand.value, t.taxable.value, t.cgst.value, t.sgst.value, t.igst.value, t.tax.value,
                if (t.interState) 1 else 0, cogs.value, profit.value, t.paid.value, t.balance.value,
                Paise.of(bill.cash).value, Paise.of(bill.upi).value, Paise.of(bill.card).value,
                outletCode, linesJson(bill.lines), outletCode, series, bill.salesman, gstin,
                bill.buyerAddr1, bill.buyerAddr2, bill.buyerLandmark, bill.buyerPin,
                Math.round(bill.billDiscount * 100), bill.buyerPan.trim().uppercase(), if (bill.form97) 1 else 0,
                bill.finance.trim(), t.roundOff.value, Math.round(bill.exchange * 100)
            )
            // a quotation promises nothing: the goods stay on the shelf and no scheme is claimed
            if (!bill.quote) {
                Stock.markSold(db, bill.lines.map { it.serial }.filter { it.isNotBlank() }, billMs)
                Schemes.applyForBill(db, billMs, inv, bill.lines)
            }
            SavedBill(inv, t)
        }

    /** The line items as the Android app stores them, so a backup round-trips. */
    fun linesJson(lines: List<NewBillLine>): String =
        lines.joinToString(prefix = "[", postfix = "]", separator = ",") { l ->
            // the serial belongs on the line: without it a saved bill cannot say which handset
            // went out on which row, and a backup would lose the link
            "{\"model\":\"" + esc(l.model) + "\",\"brand\":\"" + esc(l.brand) +
            "\",\"serial\":\"" + esc(l.serial) + "\",\"hsn\":\"" + esc(l.hsn) + "\",\"qty\":" + l.qty +
            ",\"rate\":" + l.rate + ",\"discount\":" + l.discount +
            ",\"gstRate\":" + l.gstRate + ",\"cost\":" + l.cost + ",\"marginCost\":" + l.marginCost + "}"
        }

    private fun esc(s: String): String =
        s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ")
}
