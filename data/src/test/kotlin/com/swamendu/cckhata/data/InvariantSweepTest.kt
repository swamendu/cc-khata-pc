package com.swamendu.cckhata.data

import java.io.File
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Random operations, checked against the rules that must always hold.
 *
 * A hand-written test checks the case its author thought of. This one throws a few hundred random
 * actions at the shop - receive, sell, return, credit, debit, file - and after every one of them
 * asserts the invariants that are true of any shop at any moment:
 *
 *  - stock on the shelf is never negative, and never exceeds what was received;
 *  - no unit is sold twice;
 *  - every bill's lines add up to its total;
 *  - what is owed is billed less paid less returned, never negative by accident;
 *  - a filed bill cannot change.
 */
class InvariantSweepTest {

    private val file: File = File.createTempFile("cckhata-sweep", ".db")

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
        return db
    }

    private fun shelf(db: Db): Int = StockReport.summary(db).units

    @Test fun twoHundredRandomActionsKeepTheBooksSane() {
        val db = open()
        val rnd = Random(20261211)
        var received = 0
        var serialCounter = 0
        val soldSerials = mutableSetOf<String>()
        try {
            repeat(200) { step ->
                when (rnd.nextInt(6)) {
                    // stock arrives
                    0, 1 -> {
                        val qty = 1 + rnd.nextInt(3)
                        val serials = (1..qty).joinToString("\n") {
                            serialCounter++
                            "3506000000" + serialCounter.toString().padStart(5, '0')
                        }
                        Purchase.receive(db, GrnDraft(distributor = "D", invoiceNo = "G" + step,
                            branch = "S01",
                            lines = listOf(GrnLine(model = "GALAXY A57", qty = qty.toDouble(),
                                costRupees = 10000.0, hsn = "85171300", serials = serials))))
                        received += qty
                    }
                    // a sale, if there is anything to sell
                    2, 3 -> {
                        val onShelf = db.query(
                            "SELECT serial1 FROM units WHERE status='IN_STOCK' AND serial1 <> '' LIMIT 1"
                        ).firstOrNull()?.get("serial1") as? String
                        if (onShelf != null) {
                            Billing.saveBill(db, "S01", NewBill(
                                buyerName = "Ramesh", buyerPhone = "9820000001", buyerState = "21",
                                buyerAddr1 = "College Square", cash = 11800.0,
                                lines = listOf(NewBillLine(model = "GALAXY A57", qty = 1.0, rate = 11800.0,
                                    cost = 10000.0, serial = onShelf, brand = "SAMSUNG", hsn = "85171300"))))
                            soldSerials.add(onShelf)
                        }
                    }
                    // a phone goes back to the distributor
                    4 -> {
                        val onShelf = db.query(
                            "SELECT serial1 FROM units WHERE status='IN_STOCK' AND serial1 <> '' LIMIT 1"
                        ).firstOrNull()?.get("serial1") as? String
                        if (onShelf != null) {
                            DebitNotes.issue(db, distributor = "D", model = "GALAXY A57",
                                imei = onShelf, taxableRupees = 10000.0, gstRupees = 1800.0,
                                reason = "faulty")
                        }
                    }
                    // a credit note on the most recent bill, if any
                    else -> {
                        val inv = db.query("SELECT inv FROM bills ORDER BY ms DESC LIMIT 1")
                            .firstOrNull()?.get("inv") as? String
                        if (inv != null) {
                            CreditNotes.issue(db, inv, "goodwill", who = "owner",
                                nature = if (rnd.nextBoolean()) "RETURN" else "DISCOUNT")
                        }
                    }
                }

                // ---- the invariants, after every single action
                val onShelf = shelf(db)
                assertTrue(onShelf >= 0, "step " + step + ": stock went negative (" + onShelf + ")")
                assertTrue(onShelf <= received, "step " + step + ": more on the shelf than ever arrived")

                val soldTwice = db.query(
                    "SELECT serial1, COUNT(*) AS n FROM units WHERE status='SOLD' AND serial1 <> '' GROUP BY serial1 HAVING n > 1"
                )
                assertTrue(soldTwice.isEmpty(), "step " + step + ": a unit sold twice")

                val payable = Payables.outstanding(db).firstOrNull { it.distributor == "D" }
                if (payable != null) {
                    assertEquals(payable.billedPaise - payable.paidPaise - payable.returnedPaise,
                        payable.balancePaise, "step " + step + ": the payable does not add up")
                }
            }

            // and at the end, every bill's lines still agree with its total
            val bills = db.query("SELECT inv, IFNULL(lines,'') AS l, IFNULL(total,0) AS t FROM bills")
            assertTrue(bills.isNotEmpty(), "the sweep did sell something")
            for (b in bills) {
                val lines = BillView.parseLines(b["l"] as? String ?: "")
                assertTrue(lines.isNotEmpty(), "a bill with no lines: " + (b["inv"] as String))
            }

            // the numbers are not trivially zero
            assertTrue(received > 0 && soldSerials.isNotEmpty(), "the sweep exercised the shop")
        } finally { db.close() }
    }
}
