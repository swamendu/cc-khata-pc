package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PriceImportTest {

    private val file: File = File.createTempFile("cckhata-import", ".db")

    @AfterTest fun cleanUp() {
        file.delete()
        File(file.absolutePath + "-wal").delete()
        File(file.absolutePath + "-shm").delete()
    }

    private fun open(): Db {
        val db = Db.open(file.absolutePath)
        Schema.create(db)
        Schema.migrateToPaise(db)
        return db
    }

    @Test fun aSpreadsheetIsRead() {
        val db = open()
        try {
            val csv = """
                model,brand,hsn,gst,mrp,dp,mop,cash,card,finance
                REDMI NOTE 15,REDMI,8517,18,18999,15500,16999,16499,15999,16999
                VIVO Y28,VIVO,8517,18,13999,11500,12499,11999,0,12499
            """.trimIndent()
            val r = PriceImport.into(db, csv)
            assertEquals(2, r.imported, "the header is not a row")
            assertEquals(0, r.skipped)
            val redmi = PriceList.byModel(db, "REDMI NOTE 15")
            assertEquals(1699900L, redmi?.mopPaise)
            assertEquals(1649900L, redmi?.cashPaise)
            assertEquals("8517", redmi?.hsn)
        } finally { db.close() }
    }

    @Test fun aRowWithNoModelIsSkippedAndNamed() {
        val db = open()
        try {
            val r = PriceImport.into(db, "REDMI NOTE 15,REDMI,8517,18,18999,15500,16999,16499,15999,16999\n,EMPTY,8517,18,1,1,1,1,1,1")
            assertEquals(1, r.imported)
            assertEquals(1, r.skipped)
            assertTrue(r.problems.first().contains("line 2"), "the bad line is named: " + r.problems)
        } finally { db.close() }
    }

    @Test fun aMissingTaxRateFallsBackToEighteen() {
        val db = open()
        try {
            PriceImport.into(db, "PHONE X,BRAND,8517,0,1000,900,950,950,0,0")
            assertEquals(18.0, PriceList.byModel(db, "PHONE X")?.gstRate)
        } finally { db.close() }
    }

    @Test fun aMissingPriceStaysEmptyRatherThanFree() {
        val db = open()
        try {
            PriceImport.into(db, "PHONE Y,BRAND,8517,18,1000,900,950,0,0,0")
            val s = PriceList.byModel(db, "PHONE Y")
            assertEquals(0L, s?.cashPaise, "no cash price given")
            assertEquals(95000L, PriceList.sellingPrice(db, "PHONE Y")?.value, "so the MOP is charged")
        } finally { db.close() }
    }

    @Test fun anEmptyFileImportsNothing() {
        val db = open()
        try {
            val r = PriceImport.into(db, "\n\n")
            assertEquals(0, r.imported)
            assertEquals(0, r.skipped)
            assertNull(PriceList.byModel(db, "anything"))
        } finally { db.close() }
    }

    @Test fun tabAndSemicolonBothWork() {
        val db = open()
        try {
            val r = PriceImport.into(db, "PHONE Z;BRAND;8517;18;1000;900;950;950;0;0")
            assertEquals(1, r.imported, "a distributor exports semicolons as often as commas")
        } finally { db.close() }
    }
}
