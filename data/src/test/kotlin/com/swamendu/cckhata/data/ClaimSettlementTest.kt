package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Money a brand owes the shop, and how far the claim has got.
 *
 * The four states are ported from the Android app: ELIGIBLE, UPLOADED, CLAIMED, SETTLED. One
 * difference is deliberate - the Android cycles SETTLED back to ELIGIBLE, which would un-receive
 * money that has arrived. Here SETTLED is final.
 */
class ClaimSettlementTest {

    private val file: File = File.createTempFile("cckhata-claim", ".db")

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
        val now = System.currentTimeMillis()
        Schemes.createPerUnit(db, "Diwali", "SAMSUNG", 700.0, 200.0, now - 86_400_000L, now + 86_400_000L)
        Billing.saveBill(db, "S01", NewBill(
            buyerName = "Ramesh", buyerState = "21", buyerAddr1 = "College Square", cash = 11800.0,
            lines = listOf(NewBillLine(model = "GALAXY A57", qty = 1.0, rate = 11800.0, cost = 10000.0,
                serial = "350600000000301", brand = "SAMSUNG", hsn = "85171300"))), now)
        return db
    }

    @Test fun aClaimMovesForwardOneStepAtATime() {
        val db = open()
        try {
            val c = Schemes.claims(db).first()
            assertEquals("ELIGIBLE", c.status, "a fresh claim is eligible, not claimed")
            assertEquals("UPLOADED", Schemes.advanceClaim(db, c.id))
            assertEquals("CLAIMED", Schemes.advanceClaim(db, c.id))
            assertEquals("SETTLED", Schemes.advanceClaim(db, c.id))
            assertNull(Schemes.advanceClaim(db, c.id), "and then there is nowhere left to go")
        } finally { db.close() }
    }

    @Test fun aSettledClaimCannotBeUnsettled() {
        val db = open()
        try {
            val c = Schemes.claims(db).first()
            Schemes.setClaimStatus(db, c.id, "SETTLED")
            var threw = false
            try { Schemes.setClaimStatus(db, c.id, "ELIGIBLE") } catch (e: Exception) { threw = true }
            assertTrue(threw, "money received is not un-received")
            assertEquals("SETTLED", Schemes.claims(db).first().status)
        } finally { db.close() }
    }

    @Test fun aClaimCannotBeSetToSomethingThatIsNotAState() {
        val db = open()
        try {
            val c = Schemes.claims(db).first()
            var threw = false
            try { Schemes.setClaimStatus(db, c.id, "PAID") } catch (e: Exception) { threw = true }
            assertTrue(threw, "the four states are the only states")
        } finally { db.close() }
    }

    @Test fun settingTheSameStateTwiceIsRefused() {
        val db = open()
        try {
            val c = Schemes.claims(db).first()
            var threw = false
            try { Schemes.setClaimStatus(db, c.id, "ELIGIBLE") } catch (e: Exception) { threw = true }
            assertTrue(threw, "it is already eligible")
        } finally { db.close() }
    }

    @Test fun anUnknownClaimIsRefused() {
        val db = open()
        try {
            var threw = false
            try { Schemes.setClaimStatus(db, 99999L, "CLAIMED") } catch (e: Exception) { threw = true }
            assertTrue(threw, "there is no such claim")
        } finally { db.close() }
    }

    @Test fun theTotalsSayWhatIsOwedAndWhereItHasGotTo() {
        val db = open()
        try {
            val c = Schemes.claims(db).first()
            val amount = c.amountPaise
            assertEquals(mapOf("ELIGIBLE" to amount), Schemes.claimTotals(db))
            Schemes.setClaimStatus(db, c.id, "CLAIMED")
            assertEquals(mapOf("CLAIMED" to amount), Schemes.claimTotals(db),
                "the money is still owed, it has just moved along")
        } finally { db.close() }
    }

    @Test fun theStatesAreTheFourTheAndroidAppUses() {
        assertEquals(listOf("ELIGIBLE", "UPLOADED", "CLAIMED", "SETTLED"), Schemes.CLAIM_STATES)
        assertNull(Schemes.nextClaimStatus("SETTLED"))
        assertEquals("UPLOADED", Schemes.nextClaimStatus("ELIGIBLE"))
    }
}
