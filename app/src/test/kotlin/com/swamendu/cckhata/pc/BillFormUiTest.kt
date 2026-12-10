package com.swamendu.cckhata.pc

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import com.swamendu.cckhata.data.Billing
import com.swamendu.cckhata.data.Db
import com.swamendu.cckhata.data.GrnDraft
import com.swamendu.cckhata.data.GrnLine
import com.swamendu.cckhata.data.Master
import com.swamendu.cckhata.data.Purchase
import com.swamendu.cckhata.data.Schema
import com.swamendu.cckhata.data.StockReport
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The screen that takes the money, driven the way a cashier drives it.
 *
 * A field bound to the wrong variable, or a save button wired to the wrong function, would pass
 * every other test in this repo. Here the values are typed into the real boxes and the bill is
 * written by clicking the real button - and the printer is put in file mode first, so the whole
 * save-and-print path runs without a printer and without a browser window.
 */
@OptIn(ExperimentalTestApi::class)
class BillFormUiTest {

    private val file: File = File.createTempFile("cckhata-billui", ".db")
    private val outDir: File = File.createTempFile("cckhata-billui-out", "").also { it.delete(); it.mkdirs() }

    @AfterTest fun cleanUp() {
        file.delete()
        File(file.absolutePath + "-wal").delete()
        File(file.absolutePath + "-shm").delete()
        outDir.deleteRecursively()
    }

    private fun seeded(): Db {
        val db = Db.open(file.absolutePath)
        Schema.create(db)
        Schema.migrateToPaise(db)
        db.update("INSERT INTO branches(code,name,state,series,nextSerial,gstin) VALUES('S01','Mobile Mania','21','S01',1,'21ABCDE1234F1Z5')")
        Master.addModel(db, "SAMSUNG", "mobile", "GALAXY A57", hsn = "85171300")
        Purchase.receive(db, GrnDraft(distributor = "D", invoiceNo = "1", branch = "S01",
            lines = listOf(GrnLine(model = "GALAXY A57", qty = 2.0, costRupees = 11800.0,
                hsn = "85171300", serials = "350600000000301\n350600000000302"))))
        // the printer writes to a file, so the save-and-print path runs with no hardware
        Printer.save(db, PrinterConfig(PrinterMode.FILE, File(outDir, "receipt.bin").absolutePath, 48))
        return db
    }

    private fun bills(db: Db) = db.query(
        "SELECT inv, total, taxable, cgst, sgst, buyer, bphone FROM bills ORDER BY ms")

    @Test fun aCashierTypesABillAndItIsSaved() = runComposeUiTest {
        val db = seeded()
        try {
            setContent { BillScreen(db, "owner") { } }

            onNodeWithTag("billBuyer").performTextInput("Ramesh Das")
            onNodeWithTag("billPhone").performTextInput("9820000001")
            onNodeWithTag("model0").performTextInput("GALAXY A57")
            onNodeWithTag("serial0").performTextInput("350600000000301")
            onNodeWithTag("qty0").performTextClearance()
            onNodeWithTag("qty0").performTextInput("1")
            onNodeWithTag("rate0").performTextClearance()
            onNodeWithTag("rate0").performTextInput("11800")
            onNodeWithTag("saveBill").performClick()
            waitForIdle()

            val rows = bills(db)
            assertEquals(1, rows.size, "the button wrote one bill")
            val r = rows.first()
            assertEquals("Ramesh Das", r["buyer"], "the name typed is the name saved")
            assertEquals("9820000001", r["bphone"], "and so is the phone")
            assertEquals(1_180_000L, (r["total"] as Number).toLong(), "the rate typed is the total")
            assertEquals(1_000_000L, (r["taxable"] as Number).toLong(), "11,800 including 18% is 10,000 of goods")
        } finally { db.close() }
    }

    @Test fun sellingABillTakesTheUnitOffTheShelf() = runComposeUiTest {
        val db = seeded()
        try {
            assertEquals(2, StockReport.summary(db).units)
            setContent { BillScreen(db, "owner") { } }

            onNodeWithTag("billBuyer").performTextInput("Ramesh Das")
            onNodeWithTag("billPhone").performTextInput("9820000001")
            onNodeWithTag("model0").performTextInput("GALAXY A57")
            onNodeWithTag("serial0").performTextInput("350600000000301")
            onNodeWithTag("qty0").performTextClearance()
            onNodeWithTag("qty0").performTextInput("1")
            onNodeWithTag("rate0").performTextClearance()
            onNodeWithTag("rate0").performTextInput("11800")
            onNodeWithTag("saveBill").performClick()
            waitForIdle()

            assertEquals(1, StockReport.summary(db).units, "one unit left with the sale")
        } finally { db.close() }
    }

    @Test fun theReceiptWasWrittenToThePrinterFile() = runComposeUiTest {
        val db = seeded()
        try {
            setContent { BillScreen(db, "owner") { } }

            onNodeWithTag("billBuyer").performTextInput("Ramesh Das")
            onNodeWithTag("billPhone").performTextInput("9820000001")
            onNodeWithTag("model0").performTextInput("GALAXY A57")
            onNodeWithTag("serial0").performTextInput("350600000000301")
            onNodeWithTag("qty0").performTextClearance()
            onNodeWithTag("qty0").performTextInput("1")
            onNodeWithTag("rate0").performTextClearance()
            onNodeWithTag("rate0").performTextInput("11800")
            onNodeWithTag("saveBill").performClick()
            waitForIdle()

            // in file mode the printer writes to the home directory, named after the bill
            val inv = bills(db).first()["inv"] as String
            val printed = File(System.getProperty("user.home"), "cckhata-" + inv.replace("/", "-") + ".bin")
            try {
                assertTrue(printed.exists() && printed.length() > 0,
                    "the receipt reached the printer: " + printed.absolutePath)
                val text = printed.readText(Charsets.ISO_8859_1)
                assertTrue(text.contains(inv), "and it carries the bill number: $inv")
            } finally { printed.delete() }
        } finally { db.close() }
    }

    @Test fun clickingSaveWithNoProductNameWritesNothing() = runComposeUiTest {
        val db = seeded()
        try {
            setContent { BillScreen(db, "owner") { } }
            // a name and a rate, but no product - the hole the last stage found
            onNodeWithTag("billBuyer").performTextInput("Ramesh Das")
            onNodeWithTag("billPhone").performTextInput("9820000001")
            onNodeWithTag("rate0").performTextClearance()
            onNodeWithTag("rate0").performTextInput("11800")
            onNodeWithTag("saveBill").performClick()
            waitForIdle()

            assertEquals(0, bills(db).size, "nothing is written for a nameless line")
            assertEquals(2, StockReport.summary(db).units, "and nothing left the shelf")
        } finally { db.close() }
    }

    @Test fun twoBillsTypedOneAfterAnotherGetDifferentNumbers() = runComposeUiTest {
        val db = seeded()
        try {
            setContent { BillScreen(db, "owner") { } }

            fun typeOne(serial: String) {
                onNodeWithTag("billBuyer").performTextClearance()
                onNodeWithTag("billBuyer").performTextInput("Ramesh")
                onNodeWithTag("billPhone").performTextClearance()
                onNodeWithTag("billPhone").performTextInput("9820000001")
                onNodeWithTag("model0").performTextClearance()
                onNodeWithTag("model0").performTextInput("GALAXY A57")
                onNodeWithTag("serial0").performTextClearance()
                onNodeWithTag("serial0").performTextInput(serial)
                onNodeWithTag("qty0").performTextClearance()
                onNodeWithTag("qty0").performTextInput("1")
                onNodeWithTag("rate0").performTextClearance()
                onNodeWithTag("rate0").performTextInput("11800")
                onNodeWithTag("saveBill").performClick()
                waitForIdle()
            }
            typeOne("350600000000301")
            typeOne("350600000000302")

            val rows = bills(db)
            assertEquals(2, rows.size, "two clicks, two bills")
            assertTrue(rows[0]["inv"] != rows[1]["inv"], "with two different numbers")
        } finally { db.close() }
    }
}
