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
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * What happens when the gun cannot read the label, or reads it wrongly.
 *
 * A scanner that fails says nothing. A scanner that misreads types the wrong digits. Neither may
 * put a wrong phone on a bill, and neither may leave the cashier stuck: typing the number by hand
 * always works.
 */
class BarcodeScanTest {

    private val file: File = File.createTempFile("cckhata-scan", ".db")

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
            lines = listOf(GrnLine(model = "GALAXY A57", qty = 2.0, costRupees = 10000.0,
                hsn = "85171300", serials = "350600000000301\n350600000000302"))))
        return db
    }

    @Test fun aGoodScanFindsTheUnitOnTheShelf() {
        val db = open()
        try {
            val s = Barcode.resolve(db, "350600000000301")
            assertTrue(s is Barcode.Scan.Found, s.toString())
            s as Barcode.Scan.Found
            assertEquals("GALAXY A57", s.model, "the model fills itself in")
            assertEquals(1_000_000L, s.costPaise, "and so does the cost")
        } finally { db.close() }
    }

    @Test fun aMisreadCodeIsSaidOutLoudAndNothingIsFilledIn() {
        val db = open()
        try {
            val s = Barcode.resolve(db, "350600000000399")
            assertTrue(s is Barcode.Scan.NotInStock, s.toString())
            assertTrue(Barcode.say(s).contains("No unit on the shelf"), Barcode.say(s))
            assertTrue(Barcode.say(s).contains("Type the number by hand"), "and it says what to do instead")
        } finally { db.close() }
    }

    @Test fun aPhoneThatHasAlreadyGoneSaysSoRatherThanNotFindingIt() {
        val db = open()
        try {
            Billing.saveBill(db, "S01", NewBill(
                buyerName = "Ramesh", buyerState = "21", buyerAddr1 = "College Square", cash = 11800.0,
                lines = listOf(NewBillLine(model = "GALAXY A57", qty = 1.0, rate = 11800.0, cost = 10000.0,
                    serial = "350600000000301", brand = "SAMSUNG", hsn = "85171300"))))
            val s = Barcode.resolve(db, "350600000000301")
            assertTrue(s is Barcode.Scan.Gone, s.toString())
            assertTrue(Barcode.say(s).contains("sold"), Barcode.say(s))
        } finally { db.close() }
    }

    @Test fun theSamePhoneScannedTwiceIsCaught() {
        val db = open()
        try {
            val s = Barcode.resolve(db, "350600000000301", alreadyOn = listOf("350600000000301"))
            assertTrue(s is Barcode.Scan.AlreadyOnBill, s.toString())
        } finally { db.close() }
    }

    @Test fun aGunThatSaysNothingChangesNothing() {
        val db = open()
        try {
            assertTrue(Barcode.resolve(db, "   ") is Barcode.Scan.Nothing)
            assertTrue(Barcode.say(Barcode.Scan.Nothing).contains("Type the number by hand"))
        } finally { db.close() }
    }

    @Test fun aSerialThatIsNotInStockCannotBeBilledEvenByHand() {
        val db = open()
        try {
            var message = ""
            try {
                Billing.saveBill(db, "S01", NewBill(
                    buyerName = "Ramesh", buyerState = "21", buyerAddr1 = "College Square", cash = 11800.0,
                    lines = listOf(NewBillLine(model = "GALAXY A57", qty = 1.0, rate = 11800.0, cost = 10000.0,
                        serial = "350600000000399", brand = "SAMSUNG", hsn = "85171300"))))
            } catch (e: Exception) { message = e.message ?: "" }
            assertTrue(message.isNotBlank(), "the bill is refused, not saved with a phone the shop does not have")
            assertEquals(0, (db.query("SELECT COUNT(*) AS n FROM bills").first()["n"] as Number).toInt())
            assertEquals(2, com.swamendu.cckhata.data.StockReport.summary(db).units, "and the shelf is untouched")
        } finally { db.close() }
    }

    @Test fun typingTheNumberByHandStillWorks() {
        val db = open()
        try {
            // the manual route is the same lookup, so a cashier who types is never blocked
            assertTrue(Barcode.resolve(db, " 350600000000302 ") is Barcode.Scan.Found)
        } finally { db.close() }
    }
}
