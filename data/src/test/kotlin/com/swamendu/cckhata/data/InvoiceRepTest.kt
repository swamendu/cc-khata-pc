package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test

/**
 * The bill must say who served the customer.
 *
 * On a brand's counter the person who built the sale is that brand's own sales rep, and the manager
 * only raises the bill. Without the name on the invoice, a disputed price or a warranty claim has
 * nobody to ask.
 */
class InvoiceRepTest {

    private val root: File = File.createTempFile("cckhata-rep", "").also { it.delete(); it.mkdirs() }
    private var n = 0
    private val findings = StringBuilder()

    @AfterTest fun cleanUp() {
        if (findings.isNotEmpty()) {
            File("build/data-failures.txt").apply { parentFile?.mkdirs() }.appendText(findings.toString())
        }
        root.deleteRecursively()
    }

    private fun fail(what: String, detail: String) { findings.append("  - " + what + ": " + detail + "\n") }

    private fun open(): Db {
        n++
        val db = Db.open(File(root, "shop$n.db").absolutePath)
        Schema.create(db); Schema.migrateToPaise(db)
        db.update("INSERT INTO branches(code,name,state,series,nextSerial,gstin) VALUES('S01','Mobile Mania','21','S01',1,'21ABCDE1234F1ZC')")
        Master.addModel(db, "SAMSUNG", "mobile", "GALAXY", hsn = "85171300")
        Purchase.receive(db, GrnDraft(distributor = "Mobiworld", invoiceNo = "G1", branch = "S01",
            date = "01/06/2026", lines = listOf(GrnLine(model = "GALAXY", qty = 1.0,
                costRupees = 10000.0, hsn = "85171300", serials = "3506000000301"))))
        return db
    }

    @Test fun theBillCarriesTheRepWhoBuiltIt() {
        val db = open()
        try {
            val saved = Billing.saveBill(db, "S01", NewBill(
                buyerName = "Ramesh", buyerPhone = "9820000001", buyerState = "21",
                buyerAddr1 = "College Square", cash = 18000.0,
                salesman = "Rehan (Samsung rep)",
                lines = listOf(NewBillLine(model = "GALAXY", qty = 1.0, rate = 18000.0,
                    cost = 10000.0, serial = "3506000000301", hsn = "85171300"))
            ), 1_780_000_000_000L)

            val d = BillView.byInv(db, saved.inv)
                ?: run { fail("the bill was not written", saved.inv); return }
            if (d.salesman != "Rehan (Samsung rep)") {
                fail("the rep was not stored with the bill", d.salesman)
            }
        } finally { db.close() }
    }

    @Test fun aWalkInWithNoRepStillSaves() {
        val db = open()
        try {
            val saved = Billing.saveBill(db, "S01", NewBill(
                buyerName = "Ramesh", buyerState = "21", buyerAddr1 = "College Square", cash = 18000.0,
                lines = listOf(NewBillLine(model = "GALAXY", qty = 1.0, rate = 18000.0,
                    cost = 10000.0, serial = "3506000000301", hsn = "85171300"))
            ), 1_780_000_000_000L)
            val d = BillView.byInv(db, saved.inv) ?: run { fail("the bill was not written", ""); return }
            if (d.salesman.isNotBlank()) fail("a rep appeared from nowhere", d.salesman)
        } finally { db.close() }
    }
}
