package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RegisterImportTest {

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
        db.update("INSERT INTO branches(code,name,state,series,nextSerial,gstin) VALUES('S01','M','21','S01',1,'21X')")
        return db
    }

    private val csv = """
        Bill Number,Date,Customer Name,Mobile No,Address,Pincode,Brand,Class,Product Name,Product Value,Qty,Product Srl No.
        B-1001,01-10-2026,Ramesh Das,9820000001,College Square,753003,SAMSUNG,mobile,GALAXY A57,11800,1,350600000000301
        B-1001,01-10-2026,Ramesh Das,9820000001,College Square,753003,BOAT,accessories,SCREEN GUARD,600,2,
        B-1002,02-10-2026,Sita Sahoo,9820000002,Buxi Bazar,753001,REDMI,mobile,NOTE 15,16999,1,350600000000302
    """.trimIndent()

    @Test fun aRegisterBecomesAPlanWithNothingWritten() {
        val db = open()
        try {
            val p = RegisterImport.plan(csv)
            assertTrue(p.ok, p.error)
            assertEquals(2, p.bills.size, "two bills under the header")
            assertEquals(3, p.bills.sumOf { it.lines.size }, "three lines")
            assertEquals(0, (db.query("SELECT COUNT(*) AS n FROM bills").firstOrNull()?.get("n") as? Number)?.toInt(),
                "a plan writes nothing")
        } finally { db.close() }
    }

    @Test fun thePlanCountsWhatWasFound() {
        val p = RegisterImport.plan(csv)
        assertEquals(2, p.phones, "two different customers")
        assertEquals(3, p.products, "three different products")
        assertEquals(0, p.zeroValue)
        assertEquals(0, p.noBrand)
    }

    @Test fun aFileWithoutABillNumberColumnIsRefused() {
        val p = RegisterImport.plan("Date,Product Name,Value\n01-10-2026,PHONE,100")
        assertTrue(!p.ok)
        assertTrue(p.error.contains("Bill Number"))
    }

    @Test fun aFileMissingAProductOrValueIsRefused() {
        val p = RegisterImport.plan("Bill Number,Date\nB-1,01-10-2026")
        assertTrue(!p.ok)
    }

    @Test fun rowsWithoutAValueOrABrandAreCountedNotHidden() {
        val p = RegisterImport.plan("""
            Bill Number,Product Name,Product Value,Brand
            B-1,PHONE,0,
            B-1,GUARD,100,
        """.trimIndent())
        assertEquals(1, p.zeroValue, "a zero-value row is counted so the shop can see it")
        assertEquals(2, p.noBrand, "both rows came in without a brand")
        assertEquals("OTHER", p.bills.first().lines[0].brand, "and an unbranded line is not left blank")
    }

    @Test fun aSerialUsedTwiceIsCounted() {
        val p = RegisterImport.plan("""
            Bill Number,Product Name,Product Value,Product Srl No.
            B-1,PHONE,100,350600000000301
            B-2,PHONE,100,350600000000301
        """.trimIndent())
        assertEquals(1, p.duplicateSerials, "the same IMEI on two bills is a warning")
    }

    @Test fun applyingWritesTheBillsAndTheirLines() {
        val db = open()
        try {
            val p = RegisterImport.plan(csv)
            assertEquals(2, RegisterImport.apply(db, p))
            assertEquals(2, (db.query("SELECT COUNT(*) AS n FROM bills").firstOrNull()?.get("n") as? Number)?.toInt())
            val first = db.query("SELECT inv, buyer, bphone, lines FROM bills ORDER BY ms LIMIT 1").first()
            assertEquals("B-1001", first["inv"])
            assertEquals("Ramesh Das", first["buyer"])
            assertEquals("9820000001", first["bphone"])
            val lines = first["lines"] as? String ?: ""
            assertTrue(lines.contains("GALAXY A57") && lines.contains("SCREEN GUARD"))
        } finally { db.close() }
    }

    @Test fun applyingTwiceDoesNotDuplicate() {
        val db = open()
        try {
            val p = RegisterImport.plan(csv)
            RegisterImport.apply(db, p)
            assertEquals(0, RegisterImport.apply(db, p), "the same bill number is not imported twice")
            assertEquals(2, (db.query("SELECT COUNT(*) AS n FROM bills").firstOrNull()?.get("n") as? Number)?.toInt())
        } finally { db.close() }
    }

    @Test fun tabSeparatedFilesWorkToo() {
        val p = RegisterImport.plan("Bill Number\tProduct Name\tProduct Value\nB-1\tPHONE\t100")
        assertTrue(p.ok, p.error)
        assertEquals(1, p.bills.size)
    }

    @Test fun anEmptyFileIsRefused() {
        assertTrue(!RegisterImport.plan("   ").ok)
    }
}
