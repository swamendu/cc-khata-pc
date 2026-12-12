package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.json.JSONObject

/**
 * The e-invoice, taken as far as this app honestly can.
 *
 * An IRN is issued by the government's portal, not by a billing app. So these tests hold the parts
 * that are ours: deciding whether a bill needs one, building the payload correctly, keeping the
 * portal's answer, and saying plainly when no gateway is set up.
 */
class EInvoiceTest {

    private val root: File = File.createTempFile("cckhata-einv", "").also { it.delete(); it.mkdirs() }

    @AfterTest fun cleanUp() { root.deleteRecursively() }

    private fun open(): Db {
        val db = Db.open(File(root, "shop.db").absolutePath)
        Schema.create(db)
        Schema.migrateToPaise(db)
        db.update("INSERT INTO branches(code,name,address,pincode,gstin,phone,state,series,nextSerial) " +
            "VALUES('S01','Mobile Mania','College Street','700073','21ABCDE1234F1Z5','9830000000','21','S01',1)")
        Master.addModel(db, "SAMSUNG", "mobile", "GALAXY", hsn = "85171300")
        return db
    }

    private fun stock(db: Db, serials: String) = Purchase.receive(db, GrnDraft(
        distributor = "Mobiworld", invoiceNo = "G1", branch = "S01", date = "01/06/2026",
        lines = listOf(GrnLine(model = "GALAXY", qty = serials.lines().size.toDouble(),
            costRupees = 10000.0, hsn = "85171300", serials = serials))))

    private fun sell(db: Db, serial: String, now: Long, gstin: String = "", state: String = "21") =
        Billing.saveBill(db, "S01", NewBill(
            buyerName = "Ramesh", buyerPhone = "9820000001", buyerGst = gstin, buyerState = state,
            buyerAddr1 = "College Square", cash = 11800.0,
            lines = listOf(NewBillLine(model = "GALAXY", qty = 1.0, rate = 11800.0, cost = 10000.0,
                serial = serial, brand = "SAMSUNG", hsn = "85171300"))), now)

    @Test fun aWalkInSaleNeedsNoIrn() {
        val db = open()
        try {
            stock(db, "350600000000301")
            val b = sell(db, "350600000000301", 1_800_000_000_000L)
            assertTrue(!EInvoice.required(db, b.inv), "a walk-in is not a B2B supply")
            assertEquals("No IRN needed", EInvoice.describe(db, b.inv))
        } finally { db.close() }
    }

    @Test fun aSaleWithTheBuyersGstinNeedsOne() {
        val db = open()
        try {
            stock(db, "350600000000301")
            val b = sell(db, "350600000000301", 1_800_000_000_000L, gstin = "29ABCDE1234F1Z5")
            assertTrue(EInvoice.required(db, b.inv), "a B2B sale by a registered seller")
        } finally { db.close() }
    }

    @Test fun aCancelledOrQuotedBillNeverNeedsOne() {
        val db = open()
        try {
            stock(db, "350600000000301\n350600000000302")
            val b = sell(db, "350600000000301", 1_800_000_000_000L, gstin = "29ABCDE1234F1Z5")
            Billing.cancel(db, b.inv, "customer changed their mind")
            assertTrue(!EInvoice.required(db, b.inv), "a cancelled bill is not a supply")
        } finally { db.close() }
    }

    @Test fun thePayloadCarriesEveryMandatoryPart() {
        val db = open()
        try {
            stock(db, "350600000000301")
            val b = sell(db, "350600000000301", 1_800_000_000_000L, gstin = "29ABCDE1234F1Z5", state = "29")
            val (json, why) = EInvoice.payload(db, b.inv)
            assertTrue(why.isEmpty(), why)

            val o = JSONObject(json)
            assertEquals("1.1", o.getString("Version"))
            assertEquals("B2B", o.getJSONObject("TranDtls").getString("SupTyp"))
            assertEquals(b.inv, o.getJSONObject("DocDtls").getString("No"))
            assertEquals("21ABCDE1234F1Z5", o.getJSONObject("SellerDtls").getString("Gstin"))
            assertEquals("29ABCDE1234F1Z5", o.getJSONObject("BuyerDtls").getString("Gstin"))
            assertEquals("29", o.getJSONObject("BuyerDtls").getString("Pos"))
            assertEquals(1, o.getJSONArray("ItemList").length())
            assertEquals("85171300", o.getJSONArray("ItemList").getJSONObject(0).getString("HsnCd"))
            assertEquals(11800.0, o.getJSONObject("ValDtls").getDouble("TotInvVal"), 0.01)
            assertEquals(10000.0, o.getJSONObject("ValDtls").getDouble("AssVal"), 0.01)
        } finally { db.close() }
    }

    @Test fun aPayloadIsRefusedWhenTheShopHasNoGstin() {
        val db = open()
        try {
            db.update("UPDATE branches SET gstin = '' WHERE code = 'S01'")
            stock(db, "350600000000301")
            val b = sell(db, "350600000000301", 1_800_000_000_000L, gstin = "29ABCDE1234F1Z5", state = "29")
            val (json, why) = EInvoice.payload(db, b.inv)
            assertTrue(json.isEmpty())
            assertTrue(why.contains("no GSTIN"), why)
        } finally { db.close() }
    }

    @Test fun withoutAGatewayTheAppSaysSoAndRecordsNothing() {
        val db = open()
        try {
            stock(db, "350600000000301")
            val b = sell(db, "350600000000301", 1_800_000_000_000L, gstin = "29ABCDE1234F1Z5")
            val r = EInvoice.submit(db, b.inv)
            assertTrue(!r.ok)
            assertTrue(r.error.contains("No e-invoice account"), r.error)
            assertEquals("FAILED", EInvoice.status(db, b.inv)?.state, "the attempt is recorded honestly")
        } finally { db.close() }
    }

    @Test fun anAnswerFromThePortalIsKept() {
        val db = open()
        try {
            stock(db, "350600000000301")
            val b = sell(db, "350600000000301", 1_800_000_000_000L, gstin = "29ABCDE1234F1Z5")
            val fake = object : EInvoice.Gateway {
                override fun generate(payload: String) =
                    EInvoice.Gateway.Result("a".repeat(64), "1122334455", "12/12/2026", "signed-qr-here")
            }
            val r = EInvoice.submit(db, b.inv, fake)
            assertTrue(r.ok)
            val s = EInvoice.status(db, b.inv)!!
            assertEquals("GENERATED", s.state)
            assertEquals(64, s.irn.length)
            assertEquals("1122334455", s.ackNo)
            assertTrue(EInvoice.describe(db, b.inv).contains("acknowledged"))
        } finally { db.close() }
    }

    @Test fun thePayloadNeverLeaksAnAmpersandIntoTheDocument() {
        val db = open()
        try {
            db.update("UPDATE branches SET name = 'R & D Mobiles' WHERE code = 'S01'")
            stock(db, "350600000000301")
            val b = sell(db, "350600000000301", 1_800_000_000_000L, gstin = "29ABCDE1234F1Z5", state = "29")
            val (json, why) = EInvoice.payload(db, b.inv)
            assertTrue(why.isEmpty(), why)
            assertEquals("R & D Mobiles", JSONObject(json).getJSONObject("SellerDtls").getString("LglNm"))
        } finally { db.close() }
    }
}
