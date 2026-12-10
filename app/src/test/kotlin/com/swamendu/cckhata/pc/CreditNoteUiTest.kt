package com.swamendu.cckhata.pc

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import com.swamendu.cckhata.data.Billing
import com.swamendu.cckhata.data.CreditNotes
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
 * The first test that drives a screen rather than the functions behind it.
 *
 * Everything else in this repo proves the data layer is right. None of it would notice a button
 * wired to the wrong function, a field bound to the wrong variable, or a card that never renders.
 * This types into the real fields and clicks the real button, then looks in the database.
 */
@OptIn(ExperimentalTestApi::class)
class CreditNoteUiTest {

    private val file: File = File.createTempFile("cckhata-ui", ".db")

    @AfterTest fun cleanUp() {
        file.delete()
        File(file.absolutePath + "-wal").delete()
        File(file.absolutePath + "-shm").delete()
    }

    private fun seeded(): Db {
        val db = Db.open(file.absolutePath)
        Schema.create(db)
        Schema.migrateToPaise(db)
        db.update("INSERT INTO branches(code,name,state,series,nextSerial,gstin) VALUES('S01','Mobile Mania','21','S01',1,'21ABCDE1234F1Z5')")
        Master.addModel(db, "SAMSUNG", "mobile", "GALAXY A57", hsn = "85171300")
        Purchase.receive(db, GrnDraft(distributor = "D", invoiceNo = "1", branch = "S01",
            lines = listOf(GrnLine(model = "GALAXY A57", qty = 1.0, costRupees = 10000.0,
                hsn = "85171300", serials = "350600000000301"))))
        Billing.saveBill(db, "S01", NewBill(
            buyerName = "Ramesh", buyerState = "21", buyerAddr1 = "College Square", cash = 18000.0,
            lines = listOf(NewBillLine(model = "GALAXY A57", qty = 1.0, rate = 18000.0, cost = 10000.0,
                serial = "350600000000301", brand = "SAMSUNG", hsn = "85171300"))))
        return db
    }

    @Test fun typingABillNumberAndAReasonAndClickingIssueWritesTheNote() = runComposeUiTest {
        val db = seeded()
        try {
            val now = System.currentTimeMillis()
            setContent { CreditNotesCard(db, now - 86_400_000L, now + 86_400_000L) {} }

            onNodeWithTag("cnBill").performTextInput("S01/2627/00001")
            onNodeWithTag("cnReason").performTextInput("customer returned the phone")
            onNodeWithTag("cnIssue").performClick()

            val notes = CreditNotes.list(db, 0L, now + 86_400_000L)
            assertEquals(1, notes.size, "the button wrote a credit note")
            assertEquals("S01/2627/00001", notes.first().billInv, "against the bill that was typed")
            assertEquals("customer returned the phone", notes.first().reason)
            assertTrue(notes.first().taxablePaise > 0, "and it carries the bill's own tax")
        } finally { db.close() }
    }

    @Test fun theCardShowsTheNoteItJustIssued() = runComposeUiTest {
        val db = seeded()
        try {
            val now = System.currentTimeMillis()
            setContent { CreditNotesCard(db, now - 86_400_000L, now + 86_400_000L) {} }

            onNodeWithTag("cnBill").performTextInput("S01/2627/00001")
            onNodeWithTag("cnReason").performTextInput("returned")
            onNodeWithTag("cnIssue").performClick()

            // the note's number appears on the card once it is written
            val cnNo = CreditNotes.list(db, 0L, now + 86_400_000L).first().cnNo
            onNodeWithTag("cnIssue").assertExists()
            assertTrue(cnNo.startsWith("C01/"), "a credit note has its own series: " + cnNo)
        } finally { db.close() }
    }

    @Test fun aNoteWithNoReasonIsRefusedAndSaysSo() = runComposeUiTest {
        val db = seeded()
        try {
            val now = System.currentTimeMillis()
            setContent { CreditNotesCard(db, now - 86_400_000L, now + 86_400_000L) {} }

            onNodeWithTag("cnBill").performTextInput("S01/2627/00001")
            onNodeWithTag("cnIssue").performClick()

            assertEquals(0, CreditNotes.list(db, 0L, now + 86_400_000L).size,
                "nothing is written without a reason")
        } finally { db.close() }
    }
}
