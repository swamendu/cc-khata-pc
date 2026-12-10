package com.swamendu.cckhata.data

import java.io.ByteArrayInputStream
import java.io.File
import java.util.zip.ZipInputStream
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class InstallRegisterTest {

    private val file: File = File.createTempFile("cckhata-register", ".db")

    @AfterTest fun cleanUp() {
        file.delete()
        File(file.absolutePath + "-wal").delete()
        File(file.absolutePath + "-shm").delete()
    }

    private fun open(): Db {
        val db = Db.open(file.absolutePath)
        Schema.create(db)
        Schema.migrateToPaise(db)
        db.update("INSERT INTO branches(code,name,state,series,nextSerial,gstin) VALUES('S01','M','21','S01',1,'21ATOHY8756F1Z5')")
        Master.addModel(db, "SAMSUNG", "mobile", "GALAXY A57", hsn = "85171300")
        Purchase.receive(db, GrnDraft(distributor = "D", invoiceNo = "1", branch = "S01",
            lines = listOf(GrnLine(model = "GALAXY A57", qty = 1.0, costRupees = 10000.0,
                hsn = "85171300", serials = "350600000000301"))))
        Billing.saveBill(db, "S01", NewBill(
            buyerName = "Ramesh", buyerState = "21", buyerAddr1 = "College Square", buyerPin = "753003",
            buyerPhone = "9820000001", cash = 11800.0,
            lines = listOf(NewBillLine(model = "GALAXY A57", qty = 1.0, rate = 11800.0, cost = 10000.0,
                serial = "350600000000301", brand = "SAMSUNG", hsn = "85171300"))))
        return db
    }

    private val shop = Shop(code = "S01", name = "MOBILE MANIA", address = "COLLEGE SQUARE",
        address2 = "STATION ROAD", landmark = "", pincode = "753003", phone = "9776172542",
        email = "", gstin = "21ATOHY8756F1Z5", state = "21", upi = "", bank = "PNB",
        ifsc = "PUNB0024420", jurisdiction = "CUTTACK", defaultTax = 18.0, invoicePrefix = "S01")

    @Test fun theRegisterHasTheHeaderBlockTheClaimTeamAsksFor() {
        val db = open()
        try {
            val rows = InstallRegister.rows(db, shop, 0L, System.currentTimeMillis() + 86_400_000L)
            assertEquals("MOBILE MANIA", rows[0].first())
            assertTrue(rows[1].first().startsWith("REGD OFFICE :"))
            assertTrue(rows[2].first().contains("(GSTIN : 21ATOHY8756F1Z5)"))
            assertEquals("Installation Register", rows[4].first())
            assertTrue(rows[5].first().startsWith("Period :"))
        } finally { db.close() }
    }

    @Test fun theColumnsAreInTheOrderTheBrandsExpect() {
        val db = open()
        try {
            val rows = InstallRegister.rows(db, shop, 0L, System.currentTimeMillis() + 86_400_000L)
            assertEquals(listOf("Sl.", "Branch", "Date", "Bill Number", "Product Name", "Customer Name",
                "Address", "Pincode", "District", "Delivery Address", "Near Location", "Mobile No", "Phone",
                "Delivery Dt", "Remarks", "Brand", "Class", "Salesman", "Salesman MobNo", "Product Value",
                "Qty", "Product Srl No."), rows[6])
        } finally { db.close() }
    }

    @Test fun oneRowPerItemSold() {
        val db = open()
        try {
            val rows = InstallRegister.rows(db, shop, 0L, System.currentTimeMillis() + 86_400_000L)
            assertEquals(8, rows.size, "seven header rows and one item")
            val item = rows[7]
            assertEquals("1", item[0], "Sl.")
            assertEquals("S01", item[1], "Branch")
            assertEquals("S01/2627/00001", item[3], "Bill Number")
            assertEquals("GALAXY A57", item[4], "Product Name")
            assertEquals("Ramesh", item[5])
            assertEquals("753003", item[7], "Pincode")
            assertEquals("9820000001", item[11], "Mobile No")
            assertEquals("SAMSUNG", item[15], "Brand")
            assertEquals("11800.00", item[19], "Product Value")
            assertEquals("1", item[20], "Qty")
            assertEquals("350600000000301", item[21], "Product Srl No.")
        } finally { db.close() }
    }

    @Test fun aCancelledBillIsNotInTheRegister() {
        val db = open()
        try {
            Billing.cancel(db, "S01/2627/00001", "customer changed mind")
            val rows = InstallRegister.rows(db, shop, 0L, System.currentTimeMillis() + 86_400_000L)
            assertEquals(7, rows.size, "only the header block is left")
        } finally { db.close() }
    }

    @Test fun theWorkbookIsARealXlsx() {
        val db = open()
        try {
            val bytes = InstallRegister.build(db, shop, 0L, System.currentTimeMillis() + 86_400_000L)
            assertTrue(bytes.size > 500)
            assertEquals('P'.code.toByte(), bytes[0], "a zip starts with PK")
            assertEquals('K'.code.toByte(), bytes[1])
            val names = mutableListOf<String>()
            ZipInputStream(ByteArrayInputStream(bytes)).use { z ->
                var e = z.nextEntry
                while (e != null) { names.add(e.name); e = z.nextEntry }
            }
            assertTrue(names.contains("[Content_Types].xml"))
            assertTrue(names.contains("xl/workbook.xml"))
            assertTrue(names.contains("xl/worksheets/sheet1.xml"))
            assertTrue(names.contains("xl/_rels/workbook.xml.rels"))
        } finally { db.close() }
    }

    @Test fun aValueWithAnAmpersandDoesNotBreakTheSheet() {
        val db = open()
        try {
            val rows = listOf(listOf("Smith & Sons <Cuttack>"))
            val xml = Xlsx.sheetXml(rows)
            assertTrue(xml.contains("Smith &amp; Sons &lt;Cuttack&gt;"))
            assertTrue(!xml.contains("Smith & Sons <"))
        } finally { db.close() }
    }

    @Test fun theColumnsGoPastZ() {
        assertEquals("A", Xlsx.colName(0))
        assertEquals("Z", Xlsx.colName(25))
        assertEquals("AA", Xlsx.colName(26))
        assertEquals("AB", Xlsx.colName(27))
    }
}
