package com.swamendu.cckhata.pc

import com.swamendu.cckhata.data.Billing
import com.swamendu.cckhata.data.Db
import com.swamendu.cckhata.data.GrnDraft
import com.swamendu.cckhata.data.GrnLine
import com.swamendu.cckhata.data.Master
import com.swamendu.cckhata.data.NewBill
import com.swamendu.cckhata.data.NewBillLine
import com.swamendu.cckhata.data.Purchase
import com.swamendu.cckhata.data.Schema
import java.io.File

/**
 * Writes a real invoice using the same code path a shop uses: a bill is saved through
 * Billing.saveBill and the paper is rendered from the saved row, never from the form.
 */
object Demos {

    fun invoice(dir: File): Int {
        dir.mkdirs()
        val dbFile = File(dir, "demo-shop.db")
        dbFile.delete()
        val db = Db.open(dbFile.absolutePath)
        try {
            Schema.create(db)
            Schema.migrateToPaise(db)

            val name = "Mobile Mania"
            val gstin = "21ATOHY8756F1Z5"
            db.update(
                """INSERT OR REPLACE INTO branches(code, name, address, pincode, gstin, phone, state, series,
                   nextSerial, invCode, serialMonth) VALUES('S01',?,?,?,?,?,?,?,1,?,'')""",
                name, "College Square, Station Road", "753003", gstin, "9776172542", "21", "S01", "S01"
            )
            com.swamendu.cckhata.data.ShopSettings.save(db, com.swamendu.cckhata.data.Shop(
                code = "S01", name = name, address = "College Square",
                address2 = "Station Road, Cuttack",
                landmark = "Infront of Ravenshaw University", pincode = "753003",
                phone = "9776172542", email = "mobilemaniashop11@gmail.com",
                gstin = gstin, state = "21", upi = "mobilemania@upi",
                bank = "PUNJAB NATIONAL BANK", ifsc = "PUNB0024420",
                jurisdiction = "CUTTACK", defaultTax = 18.0, invoicePrefix = "S01"
            ), who = "Ramesh Roy")
            db.update("INSERT OR REPLACE INTO people(name, role, phone, active) VALUES('Ramesh Roy','Owner','9776172542',1)")
            db.update("INSERT OR REPLACE INTO customers(phone,name,addr1,pin,lastMs,bills) VALUES('9776124931','Sandhyarani Samal','Kumarpada, Nuabazar','753004',?,1)",
                System.currentTimeMillis())

            Master.addCategory(db, "mobile")
            Master.addModel(db, "SAMSUNG", "mobile", "GALAXY A57", hsn = "85171300", gstRate = 18.0, warrantyMonths = 12)
            Master.addModel(db, "REDMI", "mobile", "NOTE 15", hsn = "85171300", gstRate = 18.0, warrantyMonths = 12)
            Master.addModel(db, "BOAT", "accessories", "SCREEN GUARD", hsn = "39269099", gstRate = 18.0, warrantyMonths = 0)

            Purchase.receive(db, GrnDraft(
                distributor = "Sri Mobiles", invoiceNo = "SM/2026/0411", branch = "S01",
                lines = listOf(
                    GrnLine(model = "GALAXY A57", qty = 1.0, costRupees = 18500.0, serials = "350600000000310"),
                    GrnLine(model = "NOTE 15", qty = 1.0, costRupees = 12500.0, serials = "350600000000311"),
                    // an accessory has no serial, so it is received by quantity
                    GrnLine(model = "SCREEN GUARD", qty = 5.0, costRupees = 60.0,
                        category = "accessories", hsn = "39269099", serials = "")
                )
            ))

            val bill = NewBill(
                salesman = "Ramesh Roy",
                buyerName = "Sandhyarani Samal",
                buyerPhone = "9776124931",
                buyerAddr1 = "Kumarpada, Nuabazar",
                buyerLandmark = "Near Nua Bazar",
                buyerPin = "753004",
                buyerState = "21",
                lines = listOf(
                    NewBillLine(model = "GALAXY A57", qty = 1.0, rate = 21999.0, cost = 18500.0,
                        serial = "350600000000310", brand = "SAMSUNG", hsn = "85171300", gstRate = 18.0),
                    NewBillLine(model = "NOTE 15", qty = 1.0, rate = 15999.0, cost = 12500.0,
                        serial = "350600000000311", brand = "REDMI", hsn = "85171300", gstRate = 18.0),
                    NewBillLine(model = "SCREEN GUARD", qty = 1.0, rate = 199.0, cost = 60.0,
                        brand = "BOAT", hsn = "39269099", gstRate = 18.0, category = "accessories")
                ),
                billDiscount = 197.0,
                cash = 20000.0,
                upi = 18000.0
            )

            val saved = Billing.saveBill(db, "S01", bill)
            val html = Printing.billHtml(saved.inv, Billing.today(), name, gstin, bill, saved.totals)
            File(dir, "demo-invoice.html").writeText(html)

            // the A4 tax invoice, rendered from the saved row exactly as the bill screen does
            val detail = com.swamendu.cckhata.data.BillView.byInv(db, saved.inv)
            val shop = com.swamendu.cckhata.data.ShopSettings.load(db)
            if (detail != null && shop != null) {
                File(dir, "demo-invoice-a4.html").writeText(InvoiceA4.render(detail, shop))
                File(dir, "demo-invoice-a5.html").writeText(InvoiceA4.render(detail, shop, paper = "A5"))
                // the same bill drawn by the direct-print path, so the layout is proved without a printer
                javax.imageio.ImageIO.write(PrintDirect.preview(detail, shop, a5 = false), "png",
                    File(dir, "demo-print-a4.png"))
                javax.imageio.ImageIO.write(PrintDirect.preview(detail, shop, a5 = true), "png",
                    File(dir, "demo-print-a5.png"))
                javax.imageio.ImageIO.write(PrintDirect.preview(detail, shop, a5 = false, dpi = 300), "png",
                    File(dir, "demo-print-a4-300dpi.png"))
            }

            // a second bill with enough lines to run onto a second page, so pagination is proved
            val bulkSerials = (320..349).map { "350600000000" + it }
            Purchase.receive(db, GrnDraft(
                distributor = "Sri Mobiles", invoiceNo = "SM/2026/0412", branch = "S01",
                lines = listOf(GrnLine(model = "GALAXY A57", qty = 30.0, costRupees = 18500.0,
                    serials = bulkSerials.joinToString("\n")))
            ))
            val bulk = NewBill(
                salesman = "Ramesh Roy", buyerName = "Bulk Buyer", buyerPhone = "9776124931",
                buyerState = "21",
                lines = bulkSerials.map { ser ->
                    NewBillLine(model = "GALAXY A57", qty = 1.0, rate = 21999.0, cost = 18500.0,
                        serial = ser, brand = "SAMSUNG", hsn = "85171300", gstRate = 18.0)
                },
                cash = 30 * 21999.0
            )
            val bulkSaved = Billing.saveBill(db, "S01", bulk)
            com.swamendu.cckhata.data.BillView.byInv(db, bulkSaved.inv)?.let { d2 ->
                com.swamendu.cckhata.data.ShopSettings.load(db)?.let { sh ->
                    File(dir, "demo-invoice-multipage.html").writeText(InvoiceA4.render(d2, sh))
                }
            }

            val summary = StringBuilder()
            summary.append("invoice   ").append(saved.inv).append('\n')
            summary.append("total     ").append(saved.totals.grand.format()).append('\n')
            summary.append("taxable   ").append(saved.totals.taxable.format()).append('\n')
            summary.append("cgst      ").append(saved.totals.cgst.format()).append('\n')
            summary.append("sgst      ").append(saved.totals.sgst.format()).append('\n')
            summary.append("paid      ").append(saved.totals.paid.format()).append('\n')
            summary.append("balance   ").append(saved.totals.balance.format()).append('\n')
            File(dir, "demo-invoice.txt").writeText(summary.toString())
            print(summary)
            return 0
        } finally {
            db.close()
        }
    }
}
