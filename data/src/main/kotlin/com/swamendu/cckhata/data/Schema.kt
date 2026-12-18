package com.swamendu.cckhata.data

/**
 * The tables carried over from the Android app, verbatim where they still make sense.
 * Money stays REAL for now - moving to integer paise is PP-2.1 and is the one irreversible job.
 */
object Schema {
    private val DDL = listOf(
        """CREATE TABLE IF NOT EXISTS filed_months(monthMs INTEGER PRIMARY KEY, label TEXT DEFAULT '',
           filedMs INTEGER DEFAULT 0)""",
        """CREATE TABLE IF NOT EXISTS bill_pdfs(inv TEXT PRIMARY KEY, ms INTEGER DEFAULT 0,
           bytes BLOB, sha TEXT DEFAULT '', madeMs INTEGER DEFAULT 0)""",
        """CREATE TABLE IF NOT EXISTS branches(code TEXT PRIMARY KEY, name TEXT, address TEXT,
           pincode TEXT, gstin TEXT, phone TEXT, state TEXT, series TEXT, nextSerial INTEGER DEFAULT 1,
           invCode TEXT DEFAULT '', serialMonth TEXT DEFAULT '')""",
        """CREATE TABLE IF NOT EXISTS people(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT,
           role TEXT, branch TEXT, phone TEXT, active INTEGER DEFAULT 1, brand TEXT DEFAULT '')""",
        """CREATE TABLE IF NOT EXISTS bills(ms INTEGER PRIMARY KEY, quote INTEGER, inv TEXT, date TEXT,
           payMode TEXT, buyer TEXT, bgst TEXT, bphone TEXT, bstate TEXT,
           baddr1 TEXT DEFAULT '', baddr2 TEXT DEFAULT '', blmk TEXT DEFAULT '', bpin TEXT DEFAULT '',
           bd INTEGER DEFAULT 0,
           total REAL, taxable REAL, cgst REAL, sgst REAL, igst REAL, tax REAL, interState INTEGER,
           cogs REAL, profit REAL, paid REAL, balance REAL, cash REAL, upi REAL, card REAL,
           seller TEXT, lines TEXT, cancelled INTEGER DEFAULT 0, cancelReason TEXT DEFAULT '',
           branch TEXT DEFAULT '', series TEXT DEFAULT '', salesman TEXT DEFAULT '', gstin TEXT DEFAULT '')""",
        """CREATE TABLE IF NOT EXISTS customers(phone TEXT PRIMARY KEY, name TEXT, addr1 TEXT, addr2 TEXT,
           pin TEXT, gst TEXT, state TEXT, firstMs INTEGER DEFAULT 0, lastMs INTEGER DEFAULT 0,
           bills INTEGER DEFAULT 0)""",
        """CREATE TABLE IF NOT EXISTS stock(id INTEGER PRIMARY KEY AUTOINCREMENT, model TEXT, imei TEXT,
           hsn TEXT, cost REAL, mrp REAL, qty INTEGER, supplier TEXT, addedOn TEXT,
           brand TEXT DEFAULT '', cls TEXT DEFAULT '', branch TEXT DEFAULT '')""",
        """CREATE TABLE IF NOT EXISTS units(id INTEGER PRIMARY KEY AUTOINCREMENT, grnId INTEGER,
           lineId INTEGER, sku TEXT, serial1 TEXT, serial2 TEXT, cost REAL DEFAULT 0, dateIn TEXT,
           status TEXT DEFAULT 'PENDING', billMs INTEGER DEFAULT 0, branch TEXT DEFAULT '',
           mrp INTEGER DEFAULT 0, qty INTEGER DEFAULT 1)""",
        """CREATE TABLE IF NOT EXISTS schemes(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT,
           brand TEXT DEFAULT '', kind TEXT DEFAULT 'SLAB', fromMs INTEGER DEFAULT 0,
           toMs INTEGER DEFAULT 0, perUnit REAL DEFAULT 0, dealerShare REAL DEFAULT 0,
           status TEXT DEFAULT 'OPEN', note TEXT DEFAULT '')""",
        """CREATE TABLE IF NOT EXISTS scheme_claims(id INTEGER PRIMARY KEY AUTOINCREMENT,
           schemeId INTEGER, billMs INTEGER, inv TEXT DEFAULT '', day TEXT DEFAULT '',
           modelCode TEXT DEFAULT '', imei TEXT DEFAULT '', qty REAL DEFAULT 0,
           amount REAL DEFAULT 0, status TEXT DEFAULT 'ELIGIBLE', note TEXT DEFAULT '',
           createdMs INTEGER DEFAULT 0)""",
        // what the e-invoice portal said about a bill: an IRN cannot be invented locally
        """CREATE TABLE IF NOT EXISTS einvoice(inv TEXT PRIMARY KEY, status TEXT DEFAULT 'PENDING',
           irn TEXT DEFAULT '', ackNo TEXT DEFAULT '', ackDate TEXT DEFAULT '', qr TEXT DEFAULT '',
           error TEXT DEFAULT '', payload TEXT DEFAULT '', atMs INTEGER DEFAULT 0)""",
        """CREATE TABLE IF NOT EXISTS credit_notes(id INTEGER PRIMARY KEY AUTOINCREMENT, cnNo TEXT,
           billInv TEXT, billMs INTEGER, date TEXT, ms INTEGER, taxable REAL, cgst REAL, sgst REAL,
           igst REAL, tax REAL, total REAL, reason TEXT, who TEXT)""",
        """CREATE TABLE IF NOT EXISTS finance(ms INTEGER PRIMARY KEY, inv TEXT, date TEXT, buyer TEXT,
           phone TEXT, lender TEXT, tenure INTEGER DEFAULT 0, loanId TEXT, financed REAL DEFAULT 0,
           disbursed REAL DEFAULT 0, receivedAmt REAL DEFAULT 0, status TEXT DEFAULT 'PENDING',
           note TEXT DEFAULT '')""",
        """CREATE TABLE IF NOT EXISTS grn(id INTEGER PRIMARY KEY AUTOINCREMENT, no TEXT, distributor TEXT,
           brand TEXT DEFAULT '', date TEXT, docType TEXT DEFAULT 'INVOICE', paperTotal INTEGER DEFAULT 0,
           taxable INTEGER DEFAULT 0, gst INTEGER DEFAULT 0, total INTEGER DEFAULT 0,
           creditDays INTEGER DEFAULT 0, status TEXT DEFAULT 'OPEN', branch TEXT DEFAULT '',
           createdAt TEXT DEFAULT '', createdMs INTEGER DEFAULT 0)""",
        """CREATE TABLE IF NOT EXISTS devices(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT,
           tokenHash TEXT UNIQUE, pairedMs INTEGER DEFAULT 0, lastSeenMs INTEGER DEFAULT 0,
           revoked INTEGER DEFAULT 0)""",
        """CREATE TABLE IF NOT EXISTS trade_ins(id INTEGER PRIMARY KEY AUTOINCREMENT, imei TEXT,
           model TEXT, buyback INTEGER DEFAULT 0, sellerName TEXT DEFAULT '', sellerPhone TEXT DEFAULT '',
           condition TEXT DEFAULT '', declaration TEXT DEFAULT '', ms INTEGER DEFAULT 0,
           resaleMs INTEGER DEFAULT 0, resalePrice INTEGER DEFAULT 0, vendorId INTEGER DEFAULT 0,
           vendorRate INTEGER DEFAULT 0, note TEXT DEFAULT '', branch TEXT DEFAULT '')""",
        """CREATE TABLE IF NOT EXISTS allocation_events(id INTEGER PRIMARY KEY AUTOINCREMENT,
           inv TEXT, ms INTEGER, amount INTEGER DEFAULT 0, kind TEXT DEFAULT 'APPLIED',
           operator TEXT DEFAULT '', reason TEXT DEFAULT '')""",
        // A quote prepares a sale on the phone; it never takes an invoice number, so the GST series
        // is untouched until the manager at the counter turns it into a bill.
        """CREATE TABLE IF NOT EXISTS quotes(id INTEGER PRIMARY KEY AUTOINCREMENT, ref TEXT,
           state TEXT DEFAULT 'DRAFT', outlet TEXT DEFAULT '', gstin TEXT DEFAULT '',
           createdBy TEXT DEFAULT '', createdMs INTEGER DEFAULT 0, pushedMs INTEGER DEFAULT 0,
           parkedMs INTEGER DEFAULT 0, invoicedMs INTEGER DEFAULT 0, expiredMs INTEGER DEFAULT 0,
           inv TEXT DEFAULT '', buyerName TEXT DEFAULT '', buyerPhone TEXT DEFAULT '',
           buyerAddr TEXT DEFAULT '', lines TEXT DEFAULT '', quotedRupees REAL DEFAULT 0,
           finalRupees REAL DEFAULT 0, editedBy TEXT DEFAULT '', editedMs INTEGER DEFAULT 0,
           note TEXT DEFAULT '')""",
        // A discount large enough to need the owner's agreement. The approval is a ceiling, not a
        // target, and it expires - a price agreed at 11 is not good at 6.
        """CREATE TABLE IF NOT EXISTS discounts(id INTEGER PRIMARY KEY AUTOINCREMENT,
           quoteId INTEGER, outlet TEXT DEFAULT '', model TEXT DEFAULT '', serial TEXT DEFAULT '',
           listPaise INTEGER DEFAULT 0, askedPaise INTEGER DEFAULT 0, state TEXT DEFAULT 'PENDING',
           requestedBy TEXT DEFAULT '', requestedMs INTEGER DEFAULT 0, decidedBy TEXT DEFAULT '',
           decidedMs INTEGER DEFAULT 0, approvedPaise INTEGER DEFAULT 0, note TEXT DEFAULT '')""",
        """CREATE TABLE IF NOT EXISTS quote_events(id INTEGER PRIMARY KEY AUTOINCREMENT,
           quoteId INTEGER, ms INTEGER, kind TEXT DEFAULT '', who TEXT DEFAULT '',
           detail TEXT DEFAULT '')""",
        """CREATE TABLE IF NOT EXISTS audits(id INTEGER PRIMARY KEY AUTOINCREMENT, ms INTEGER, date TEXT,
           branch TEXT, countedBy TEXT, note TEXT DEFAULT '', bookUnits REAL DEFAULT 0,
           countedUnits REAL DEFAULT 0, varianceUnits REAL DEFAULT 0)""",
        """CREATE TABLE IF NOT EXISTS audit_lines(id INTEGER PRIMARY KEY AUTOINCREMENT, auditId INTEGER,
           model TEXT, bookQty REAL DEFAULT 0, countedQty REAL DEFAULT 0, cost INTEGER DEFAULT 0)""",
        """CREATE TABLE IF NOT EXISTS scheme_slabs(id INTEGER PRIMARY KEY AUTOINCREMENT, schemeId INTEGER,
           fromQty REAL DEFAULT 0, toQty REAL DEFAULT 0, perUnit INTEGER DEFAULT 0)""",
        """CREATE TABLE IF NOT EXISTS scheme_models(id INTEGER PRIMARY KEY AUTOINCREMENT, schemeId INTEGER,
           modelCode TEXT DEFAULT '', modelName TEXT DEFAULT '', perUnit INTEGER DEFAULT 0)""",
        """CREATE TABLE IF NOT EXISTS grn_lines(id INTEGER PRIMARY KEY AUTOINCREMENT, grnId INTEGER,
           sku TEXT, model TEXT, variant TEXT DEFAULT '', category TEXT DEFAULT 'mobile',
           hsn TEXT DEFAULT '', gstRate REAL DEFAULT 18, units REAL DEFAULT 0,
           price INTEGER DEFAULT 0, taxable INTEGER DEFAULT 0, identType TEXT DEFAULT 'IMEI')""",
        "CREATE UNIQUE INDEX IF NOT EXISTS ux_grn_no ON grn(distributor, no)",
        "CREATE INDEX IF NOT EXISTS idx_grn_lines ON grn_lines(grnId)",
        """CREATE TABLE IF NOT EXISTS users(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT UNIQUE,
           role TEXT, salt TEXT, hash TEXT, active INTEGER DEFAULT 1, createdMs INTEGER DEFAULT 0,
           lastLoginMs INTEGER DEFAULT 0)""",
        """CREATE TABLE IF NOT EXISTS skus(sku TEXT PRIMARY KEY, brand TEXT, category TEXT, model TEXT,
           variant TEXT, hsn TEXT, gstRate REAL DEFAULT 18, mrp INTEGER DEFAULT 0,
           identType TEXT DEFAULT 'SERIAL', modelId INTEGER DEFAULT 0, modelCode TEXT DEFAULT '',
           dp INTEGER DEFAULT 0, mop INTEGER DEFAULT 0, cashPrice INTEGER DEFAULT 0,
           cardPrice INTEGER DEFAULT 0, financePrice INTEGER DEFAULT 0)""",
        """CREATE TABLE IF NOT EXISTS grn_payments(id INTEGER PRIMARY KEY AUTOINCREMENT, grnId INTEGER DEFAULT 0,
           distributor TEXT DEFAULT '', ms INTEGER DEFAULT 0, amount INTEGER DEFAULT 0,
           mode TEXT DEFAULT 'NEFT', ref TEXT DEFAULT '', note TEXT DEFAULT '',
           kind TEXT DEFAULT 'CHALLAN')""",
        """CREATE TABLE IF NOT EXISTS brands(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT UNIQUE)""",
        """CREATE TABLE IF NOT EXISTS categories(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT UNIQUE)""",
        """CREATE TABLE IF NOT EXISTS models(id INTEGER PRIMARY KEY AUTOINCREMENT, brand TEXT,
           category TEXT, name TEXT, hsn TEXT DEFAULT '', gstRate REAL DEFAULT 18,
           warrantyMonths INTEGER DEFAULT 12, serialised INTEGER DEFAULT 1, UNIQUE(brand, name))""",
        """CREATE TABLE IF NOT EXISTS ledger(id INTEGER PRIMARY KEY AUTOINCREMENT, ms INTEGER DEFAULT 0,
           date TEXT DEFAULT '', party TEXT DEFAULT '', type TEXT DEFAULT 'DEBIT',
           amt INTEGER DEFAULT 0, descr TEXT DEFAULT '', branch TEXT DEFAULT '')""",
        """CREATE TABLE IF NOT EXISTS expenses(id INTEGER PRIMARY KEY AUTOINCREMENT, ms INTEGER DEFAULT 0,
           note TEXT DEFAULT '', amount INTEGER DEFAULT 0)""",
        """CREATE TABLE IF NOT EXISTS distributors(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT,
           gstin TEXT DEFAULT '', phone TEXT DEFAULT '', address TEXT DEFAULT '',
           creditLimit INTEGER DEFAULT 0, creditDays INTEGER DEFAULT 0, brands TEXT DEFAULT '',
           active INTEGER DEFAULT 1)""",
        """CREATE TABLE IF NOT EXISTS vendors(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT DEFAULT '',
           phone TEXT DEFAULT '', note TEXT DEFAULT '', active INTEGER DEFAULT 1)""",
        """CREATE TABLE IF NOT EXISTS change_log(id INTEGER PRIMARY KEY AUTOINCREMENT, ms INTEGER DEFAULT 0,
           who TEXT DEFAULT '', action TEXT DEFAULT '', detail TEXT DEFAULT '')""",
        """CREATE TABLE IF NOT EXISTS stock_adjust(id INTEGER PRIMARY KEY AUTOINCREMENT, ms INTEGER DEFAULT 0,
           model TEXT DEFAULT '', brand TEXT DEFAULT '', delta INTEGER DEFAULT 0,
           reason TEXT DEFAULT '', by TEXT DEFAULT '', branch TEXT DEFAULT '')""",
        """CREATE TABLE IF NOT EXISTS sku_price_history(id INTEGER PRIMARY KEY AUTOINCREMENT, sku TEXT,
           modelCode TEXT DEFAULT '', brand TEXT DEFAULT '', dp INTEGER DEFAULT 0, mop INTEGER DEFAULT 0,
           cashPrice INTEGER DEFAULT 0, cardPrice INTEGER DEFAULT 0, financePrice INTEGER DEFAULT 0,
           validFrom INTEGER DEFAULT 0, validTo INTEGER DEFAULT 0, source TEXT DEFAULT '')""",
        """CREATE TABLE IF NOT EXISTS hsn_tax_rates(id INTEGER PRIMARY KEY AUTOINCREMENT, hsn TEXT,
           rate REAL DEFAULT 18, validFrom INTEGER DEFAULT 0, validTo INTEGER DEFAULT 0,
           note TEXT DEFAULT '')""",
        """CREATE TABLE IF NOT EXISTS purchases(ms INTEGER PRIMARY KEY, distributor TEXT DEFAULT '',
           invoiceNo TEXT DEFAULT '', date TEXT DEFAULT '', branch TEXT DEFAULT '',
           taxable INTEGER DEFAULT 0, gst INTEGER DEFAULT 0, total INTEGER DEFAULT 0,
           creditDays INTEGER DEFAULT 0, note TEXT DEFAULT '')""",
        """CREATE TABLE IF NOT EXISTS purchase_lines(ms INTEGER, model TEXT DEFAULT '', brand TEXT DEFAULT '',
           category TEXT DEFAULT '', hsn TEXT DEFAULT '', qty INTEGER DEFAULT 0, cost INTEGER DEFAULT 0,
           gstRate REAL DEFAULT 18, serials TEXT DEFAULT '')""",
        """CREATE TABLE IF NOT EXISTS warranty_claims(id INTEGER PRIMARY KEY AUTOINCREMENT,
           outSerial TEXT DEFAULT '', outModel TEXT DEFAULT '', inSerial TEXT DEFAULT '',
           inModel TEXT DEFAULT '', brand TEXT DEFAULT '', customerName TEXT DEFAULT '',
           customerPhone TEXT DEFAULT '', claimNo TEXT DEFAULT '', ms INTEGER DEFAULT 0,
           replenished INTEGER DEFAULT 0, note TEXT DEFAULT '')""",
        """CREATE TABLE IF NOT EXISTS settlements(utr TEXT PRIMARY KEY, bank TEXT DEFAULT '',
           date TEXT DEFAULT '', amount INTEGER DEFAULT 0, mode TEXT DEFAULT 'SINGLE',
           note TEXT DEFAULT '', createdMs INTEGER DEFAULT 0)""",
        """CREATE TABLE IF NOT EXISTS sales_day(day TEXT, brand TEXT, units REAL DEFAULT 0,
           value INTEGER DEFAULT 0, cogs INTEGER DEFAULT 0, bills INTEGER DEFAULT 0,
           ms INTEGER DEFAULT 0, PRIMARY KEY(day, brand))""",
        """CREATE TABLE IF NOT EXISTS dist_brands(distributor TEXT, brand TEXT, categories TEXT,
           PRIMARY KEY(distributor, brand))""",
        """CREATE TABLE IF NOT EXISTS price_drops(id INTEGER PRIMARY KEY AUTOINCREMENT, sku TEXT DEFAULT '',
           model TEXT DEFAULT '', oldDp INTEGER DEFAULT 0, newDp INTEGER DEFAULT 0,
           effectiveMs INTEGER DEFAULT 0, heldUnits REAL DEFAULT 0, claimAmt INTEGER DEFAULT 0,
           note TEXT DEFAULT '', createdMs INTEGER DEFAULT 0)""",
        """CREATE TABLE IF NOT EXISTS debit_notes(id INTEGER PRIMARY KEY AUTOINCREMENT,
           no TEXT DEFAULT '', distributor TEXT DEFAULT '', date TEXT DEFAULT '', ms INTEGER DEFAULT 0,
           model TEXT DEFAULT '', imei TEXT DEFAULT '', qty INTEGER DEFAULT 0,
           taxable INTEGER DEFAULT 0, gst INTEGER DEFAULT 0, total INTEGER DEFAULT 0,
           reason TEXT DEFAULT '')""",
        """CREATE TABLE IF NOT EXISTS meta(k TEXT PRIMARY KEY, v TEXT)""",
        "CREATE INDEX IF NOT EXISTS idx_bills_ms ON bills(ms)",
        "CREATE INDEX IF NOT EXISTS idx_bills_inv ON bills(inv)",
        // a walk-in has no phone, so the index only holds real customers: smaller, and it keeps
        // the customer-history screen instant without slowing the rebuild, which reads NOT INDEXED
        "CREATE INDEX IF NOT EXISTS idx_bills_bphone ON bills(bphone) WHERE bphone IS NOT NULL AND bphone <> ''",
        "CREATE UNIQUE INDEX IF NOT EXISTS ux_bills_inv ON bills(inv) WHERE inv IS NOT NULL AND inv <> ''",
        "CREATE UNIQUE INDEX IF NOT EXISTS ux_units_serial ON units(serial1) WHERE serial1 IS NOT NULL AND serial1 <> ''"
    )

    fun create(db: Db) {
        DDL.forEach { db.exec(it) }
        // columns added after a table already exists: CREATE TABLE IF NOT EXISTS will not add them
        for (sql in ADDED_COLUMNS) {
            try { db.exec(sql) } catch (e: Exception) { /* already there */ }
        }
    }

    private val ADDED_COLUMNS = listOf(
        // a sales rep belongs to one brand; a manager belongs to none
        "ALTER TABLE people ADD COLUMN brand TEXT DEFAULT ''",
        // the People screen writes to users, so the brand a rep is assigned lives there too
        "ALTER TABLE users ADD COLUMN brand TEXT DEFAULT ''",
        // the brand rule and the second signature, on the audit tables that already exist
        "ALTER TABLE audits ADD COLUMN brand TEXT DEFAULT ''",
        "ALTER TABLE audits ADD COLUMN state TEXT DEFAULT ''",
        "ALTER TABLE audits ADD COLUMN verifiedBy TEXT DEFAULT ''",
        "ALTER TABLE audits ADD COLUMN verifiedMs INTEGER DEFAULT 0",
        "ALTER TABLE audit_lines ADD COLUMN serial TEXT DEFAULT ''",
        "ALTER TABLE audit_lines ADD COLUMN brand TEXT DEFAULT ''",
        "ALTER TABLE audit_lines ADD COLUMN scannedMs INTEGER DEFAULT 0",
        "ALTER TABLE audit_lines ADD COLUMN result TEXT DEFAULT ''",
        // what the paired phone is allowed to do, decided by the person it belongs to
        "ALTER TABLE devices ADD COLUMN role TEXT DEFAULT 'CASHIER'",
        "ALTER TABLE units ADD COLUMN mrp INTEGER DEFAULT 0",
        "ALTER TABLE units ADD COLUMN branch TEXT DEFAULT ''",
        "ALTER TABLE bills ADD COLUMN gstin TEXT DEFAULT ''",
        "ALTER TABLE units ADD COLUMN cls TEXT DEFAULT ''",
        "ALTER TABLE bills ADD COLUMN baddr1 TEXT DEFAULT ''",
        "ALTER TABLE bills ADD COLUMN baddr2 TEXT DEFAULT ''",
        "ALTER TABLE bills ADD COLUMN blmk TEXT DEFAULT ''",
        "ALTER TABLE bills ADD COLUMN bpin TEXT DEFAULT ''",
        "ALTER TABLE grn ADD COLUMN createdMs INTEGER DEFAULT 0",
        "ALTER TABLE bills ADD COLUMN bd INTEGER DEFAULT 0",
        "ALTER TABLE branches ADD COLUMN defaultTax REAL DEFAULT 18",
        "ALTER TABLE branches ADD COLUMN divisor INTEGER DEFAULT 1",
        "ALTER TABLE bills ADD COLUMN bpan TEXT DEFAULT ''",
        "ALTER TABLE bills ADD COLUMN form97 INTEGER DEFAULT 0",
        "ALTER TABLE bills ADD COLUMN finance TEXT DEFAULT ''",
        "ALTER TABLE bills ADD COLUMN convertedTo TEXT DEFAULT ''",
        "ALTER TABLE bills ADD COLUMN reported INTEGER DEFAULT 0",
        // the paise between the parts and the rounded total: without it a bill's own figures
        // never add up to what the customer paid, and a CA cannot say why
        "ALTER TABLE bills ADD COLUMN roundOff REAL DEFAULT 0",
        "ALTER TABLE credit_notes ADD COLUMN nature TEXT DEFAULT 'RETURN'",
        // a brand scheme arrives one of two ways, and they are not the same thing:
        // FINANCIAL - a commercial credit note, no input credit to reverse (Circular 251/08/2025)
        // GST - a Section 34 credit note, which reverses the input credit the shop claimed
        "ALTER TABLE scheme_claims ADD COLUMN mode TEXT DEFAULT 'FINANCIAL'",
        // a traded handset usually leaves for a second-hand vendor the same day; vendorRate is what
        // he quoted, buyback is what the customer was given, and the gap is the shop's spread
        "ALTER TABLE trade_ins ADD COLUMN vendor TEXT DEFAULT ''",
        // a handset taken in against a bill. Without this column the exchange silently fell into
        // the round-off ledger, so a 7,000 trade-in was posted as a 7,000 "rounding".
        "ALTER TABLE bills ADD COLUMN exchange INTEGER DEFAULT 0",
        "ALTER TABLE users ADD COLUMN phone TEXT DEFAULT ''",
        "ALTER TABLE sales_day ADD COLUMN ms INTEGER DEFAULT 0",
        "ALTER TABLE units ADD COLUMN qty INTEGER DEFAULT 1",
        "ALTER TABLE finance ADD COLUMN settledDate TEXT DEFAULT ''",
        "ALTER TABLE finance ADD COLUMN settlementUtr TEXT DEFAULT ''",
        "ALTER TABLE branches ADD COLUMN landmark TEXT DEFAULT ''",
        "ALTER TABLE branches ADD COLUMN jurisdiction TEXT DEFAULT ''",
        "ALTER TABLE branches ADD COLUMN ifsc TEXT DEFAULT ''",
        "ALTER TABLE branches ADD COLUMN bank TEXT DEFAULT ''",
        "ALTER TABLE branches ADD COLUMN upi TEXT DEFAULT ''",
        "ALTER TABLE branches ADD COLUMN email TEXT DEFAULT ''",
        "ALTER TABLE branches ADD COLUMN address2 TEXT DEFAULT ''"
    )

    /**
     * The columns that hold money. They store PAISE, not rupees.
     * A database written before PP-2.1 holds rupees, so it is multiplied once and marked.
     * The marker is what stops a second run doubling the shop's money.
     */
    private val MONEY_COLUMNS: Map<String, List<String>> = mapOf(
        "bills" to listOf("total", "taxable", "cgst", "sgst", "igst", "tax", "cogs", "profit",
            "paid", "balance", "cash", "upi", "card"),
        "credit_notes" to listOf("taxable", "cgst", "sgst", "igst", "tax", "total"),
        "debit_notes" to listOf("taxable", "gst", "total"),
        "finance" to listOf("financed", "disbursed", "receivedAmt"),
        "schemes" to listOf("perUnit", "dealerShare"),
        "scheme_claims" to listOf("amount"),
        "stock" to listOf("cost", "mrp"),
        "units" to listOf("cost", "mrp"),
        "grn" to listOf("total", "taxable", "gst", "paperTotal"),
        "grn_lines" to listOf("price", "taxable"),
        "scheme_slabs" to listOf("perUnit"),
        "skus" to listOf("mrp", "dp", "mop", "cashPrice", "cardPrice", "financePrice"),
        "grn_payments" to listOf("amount"),
        "ledger" to listOf("amt"),
        "expenses" to listOf("amount"),
        "distributors" to listOf("creditLimit"),
        "sku_price_history" to listOf("dp", "mop", "cashPrice", "cardPrice", "financePrice"),
        "purchases" to listOf("taxable", "gst", "total"),
        "purchase_lines" to listOf("cost"),
        "sales_day" to listOf("value", "cogs"),
        "price_drops" to listOf("oldDp", "newDp", "claimAmt"),
        "credit_notes" to listOf("taxable", "cgst", "sgst", "igst", "tax", "total"),
        "debit_notes" to listOf("taxable", "gst", "total"),
        "trade_ins" to listOf("buyback", "resalePrice", "vendorRate"),
        "audit_lines" to listOf("cost")
    )

    fun migrateToPaise(db: Db) {
        val already = db.query("SELECT v FROM meta WHERE k = 'money_unit'")
            .firstOrNull()?.get("v") as? String
        if (already == "paise") return
        db.tx {
            for ((table, cols) in MONEY_COLUMNS) {
                for (c in cols) {
                    try {
                        db.exec("UPDATE " + table + " SET " + c + " = CAST(ROUND(IFNULL(" + c +
                            ",0) * 100) AS INTEGER) WHERE " + c + " IS NOT NULL")
                    } catch (e: Exception) {
                        // a table this build does not have yet must not stop the rest
                    }
                }
            }
            db.update("INSERT OR REPLACE INTO meta(k, v) VALUES('money_unit', 'paise')")
        }
    }
}
