package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class MarginExGstTest {

    private val file: File = File.createTempFile("cckhata-margex", ".db")

    @AfterTest fun cleanUp() {
        file.delete()
        File(file.absolutePath + "-wal").delete()
        File(file.absolutePath + "-shm").delete()
    }

    private fun open(): Db {
        val db = Db.open(file.absolutePath)
        Schema.create(db)
        Schema.migrateToPaise(db)
        db.update("INSERT INTO branches(code,name,state,series,nextSerial,gstin) VALUES('S01','M','21','S01',1,'21X')")
        Master.addModel(db, "SAMSUNG", "mobile", "GALAXY A57", hsn = "85171300")
        Purchase.receive(db, GrnDraft(distributor = "D", invoiceNo = "1", branch = "S01",
            lines = listOf(GrnLine(model = "GALAXY A57", qty = 1.0, costRupees = 10000.0,
                hsn = "85171300", serials = "350600000000301"))))
        return db
    }

    @Test fun salesInTheMarginReportAreBeforeGst() {
        val db = open()
        try {
            val now = System.currentTimeMillis()
            // an 18,000 bill: 15,254.24 taxable and 2,745.76 of tax
            Billing.saveBill(db, "S01", NewBill(
                buyerName = "Ramesh", buyerState = "21", buyerAddr1 = "College Square", cash = 18000.0,
                lines = listOf(NewBillLine(model = "GALAXY A57", qty = 1.0, rate = 18000.0, cost = 10000.0,
                    serial = "350600000000301", brand = "SAMSUNG", hsn = "85171300"))), now)
            val m = marginTotals(db, now - 86_400_000L, now + 86_400_000L)
            assertEquals(15_254.24, m.sales, 0.02,
                "the shop sold 15,254.24 of goods; the 2,745.76 belongs to the government")
        } finally { db.close() }
    }

    @Test fun profitIsWhatIsLeftAfterCostAndNotAfterGst() {
        val db = open()
        try {
            val now = System.currentTimeMillis()
            Billing.saveBill(db, "S01", NewBill(
                buyerName = "Ramesh", buyerState = "21", buyerAddr1 = "College Square", cash = 18000.0,
                lines = listOf(NewBillLine(model = "GALAXY A57", qty = 1.0, rate = 18000.0, cost = 10000.0,
                    serial = "350600000000301", brand = "SAMSUNG", hsn = "85171300"))), now)
            val m = marginTotals(db, now - 86_400_000L, now + 86_400_000L)
            assertEquals(5_254.24, m.sales - m.cost, 0.05,
                "15,254.24 of goods against 10,000 of cost is 5,254.24, not 8,000")
        } finally { db.close() }
    }
}
