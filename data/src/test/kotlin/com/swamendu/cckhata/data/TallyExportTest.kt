package com.swamendu.cckhata.data

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.w3c.dom.Element

/**
 * The export that turns Tally from a rival into the back office this app feeds.
 *
 * Tally is unforgiving about three things: a debit must be written negative, the legs must net to
 * zero, and the date must be its own `yyyymmdd`. Each is checked here, on real XML, parsed the way
 * Tally will parse it.
 */
class TallyExportTest {

    private val root: File = File.createTempFile("cckhata-tally", "").also { it.delete(); it.mkdirs() }

    @AfterTest fun cleanUp() { root.deleteRecursively() }

    private fun open(): Db {
        val db = Db.open(File(root, "shop.db").absolutePath)
        Schema.create(db)
        Schema.migrateToPaise(db)
        db.update("INSERT INTO branches(code,name,state,series,nextSerial,gstin) VALUES('S01','M','21','S01',1,'21X')")
        Master.addModel(db, "SAMSUNG", "mobile", "GALAXY", hsn = "85171300")
        return db
    }

    private fun sell(db: Db, serial: String, now: Long, name: String = "Ramesh") =
        Billing.saveBill(db, "S01", NewBill(
            buyerName = name, buyerPhone = "9820000001", buyerState = "21",
            buyerAddr1 = "College Square", cash = 11800.0,
            lines = listOf(NewBillLine(model = "GALAXY", qty = 1.0, rate = 11800.0, cost = 10000.0,
                serial = serial, brand = "SAMSUNG", hsn = "85171300"))), now)

    private fun stock(db: Db, serials: String) = Purchase.receive(db, GrnDraft(
        distributor = "Mobiworld", invoiceNo = "1", branch = "S01",
        lines = listOf(GrnLine(model = "GALAXY", qty = serials.lines().size.toDouble(),
            costRupees = 10000.0, hsn = "85171300", serials = serials))))

    private fun vouchers(f: File): List<Element> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(f)
        val list = doc.getElementsByTagName("VOUCHER")
        return (0 until list.length).map { list.item(it) as Element }
    }

    private fun legs(v: Element): List<Pair<String, Pair<Boolean, Double>>> {
        val out = mutableListOf<Pair<String, Pair<Boolean, Double>>>()
        val list = v.getElementsByTagName("ALLLEDGERENTRIES.LIST")
        for (i in 0 until list.length) {
            val e = list.item(i) as Element
            val name = e.getElementsByTagName("LEDGERNAME").item(0).textContent
            val debit = e.getElementsByTagName("ISDEEMEDPOSITIVE").item(0).textContent == "Yes"
            val amount = e.getElementsByTagName("AMOUNT").item(0).textContent.toDouble()
            out.add(name to (debit to amount))
        }
        return out
    }

    @Test fun oneBillBecomesOneSalesVoucher() {
        val db = open()
        try {
            stock(db, "350600000000301\n350600000000302")
            sell(db, "350600000000301", 1_800_000_000_000L)
            sell(db, "350600000000302", 1_800_000_001_000L)
            val f = File(root, "sales.xml")
            TallyExport.writeSales(db, f, "Mobile Mania", 0L, Long.MAX_VALUE)
            assertEquals(2, vouchers(f).size)
        } finally { db.close() }
    }

    @Test fun theLegsComeToZeroAndThePartyIsDebitedNegative() {
        val db = open()
        try {
            stock(db, "350600000000301")
            sell(db, "350600000000301", 1_800_000_000_000L)
            val f = File(root, "sales.xml")
            TallyExport.writeSales(db, f, "Mobile Mania", 0L, Long.MAX_VALUE)

            val v = vouchers(f).first()
            val legs = legs(v)
            val sum = legs.sumOf { it.second.second }
            assertEquals(0.0, sum, 0.005, "the legs must net to zero or Tally refuses the voucher")

            val party = legs.first { it.first == "Ramesh" }
            assertTrue(party.second.first, "the party leg is deemed positive")
            assertTrue(party.second.second < 0, "and written negative, which is what makes it a debit")

            assertTrue(legs.any { it.first == "Sales" && it.second.second > 0 }, "sales credited")
            assertTrue(legs.any { it.first == "Output CGST" }, "CGST credited")
            assertTrue(legs.any { it.first == "Output SGST" }, "SGST credited")
        } finally { db.close() }
    }

    @Test fun theDateIsTallysOwnUniDate() {
        val db = open()
        try {
            stock(db, "350600000000301")
            sell(db, "350600000000301", 1_800_000_000_000L)
            val f = File(root, "sales.xml")
            TallyExport.writeSales(db, f, "Mobile Mania", 0L, Long.MAX_VALUE)
            val date = vouchers(f).first().getElementsByTagName("DATE").item(0).textContent
            assertEquals(8, date.length, "yyyymmdd, was " + date)
            assertTrue(date.startsWith("20"), date)
        } finally { db.close() }
    }

    @Test fun aCancelledBillIsNotSentToTally() {
        val db = open()
        try {
            stock(db, "350600000000301\n350600000000302")
            val keep = sell(db, "350600000000301", 1_800_000_000_000L)
            val gone = sell(db, "350600000000302", 1_800_000_001_000L)
            Billing.cancel(db, gone.inv, "customer changed their mind", "owner")
            val f = File(root, "sales.xml")
            TallyExport.writeSales(db, f, "Mobile Mania", 0L, Long.MAX_VALUE)
            val numbers = vouchers(f).map {
                it.getElementsByTagName("VOUCHERNUMBER").item(0).textContent
            }
            assertTrue(numbers.contains(keep.inv), "the real sale is there")
            assertTrue(!numbers.contains(gone.inv), "the cancelled one is not")
        } finally { db.close() }
    }

    @Test fun aNameWithAnAmpersandDoesNotBreakTheFile() {
        val db = open()
        try {
            stock(db, "350600000000301")
            sell(db, "350600000000301", 1_800_000_000_000L, "R & D Traders")
            val f = File(root, "sales.xml")
            TallyExport.writeSales(db, f, "Mobile Mania", 0L, Long.MAX_VALUE)
            val v = vouchers(f).first()
            assertEquals("R & D Traders", v.getElementsByTagName("PARTYLEDGERNAME").item(0).textContent)
        } finally { db.close() }
    }

    @Test fun theFileNamesItsCompany() {
        val db = open()
        try {
            stock(db, "350600000000301")
            sell(db, "350600000000301", 1_800_000_000_000L)
            val f = File(root, "sales.xml")
            TallyExport.writeSales(db, f, "Mobile Mania - 2026-2027", 0L, Long.MAX_VALUE)
            val text = f.readText()
            assertTrue(text.contains("SVCURRENTCOMPANY"), "Tally needs to know which company")
            assertTrue(text.contains("Mobile Mania - 2026-2027"), "and its exact name")
            assertTrue(text.contains("<TALLYREQUEST>Import Data</TALLYREQUEST>"))
        } finally { db.close() }
    }
}
