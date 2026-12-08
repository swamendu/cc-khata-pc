package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The paise migration is the one irreversible step in the port: run it twice and the shop's
 * money is multiplied by ten thousand. These tests exist to make that impossible.
 */
class MigrationTest {

    private val file: File = File.createTempFile("cckhata-test", ".db")

    @AfterTest fun cleanUp() {
        file.delete()
        File(file.absolutePath + "-wal").delete()
        File(file.absolutePath + "-shm").delete()
    }

    private fun freshDb(): Db = Db.open(file.absolutePath).also { Schema.create(it) }

    @Test fun rupeesBecomePaiseExactlyOnce() {
        val db = freshDb()
        try {
            // a database written by PP-1.2 holds rupees in a REAL column
            db.update(
                "INSERT INTO bills(ms, quote, inv, date, total, taxable, cgst, sgst, igst, tax, cogs) " +
                "VALUES(1,0,'S01/2627/00001','08/12/2026',79999.0,67795.76,6101.62,6101.62,0,12203.24,71000.0)"
            )
            Schema.migrateToPaise(db)

            val row = db.query("SELECT total, cogs, tax FROM bills WHERE ms = 1").first()
            assertEquals(7999900L, (row["total"] as Number).toLong(), "79,999 rupees becomes 7,999,900 paise")
            assertEquals(7100000L, (row["cogs"] as Number).toLong(), "cost is converted too")
            assertEquals(1220324L, (row["tax"] as Number).toLong(), "the tax is converted")
        } finally {
            db.close()
        }
    }

    @Test fun runningItAgainChangesNothing() {
        val db = freshDb()
        try {
            db.update(
                "INSERT INTO bills(ms, quote, inv, date, total, cogs) VALUES(2,0,'S01/2627/00002','08/12/2026',25000.0,21500.0)"
            )
            Schema.migrateToPaise(db)
            Schema.migrateToPaise(db)
            Schema.migrateToPaise(db)

            val row = db.query("SELECT total FROM bills WHERE ms = 2").first()
            assertEquals(2500000L, (row["total"] as Number).toLong(),
                "three runs must not multiply the money three times")
        } finally {
            db.close()
        }
    }

    @Test fun aFreshDatabaseIsAlreadyInPaise() {
        val db = freshDb()
        try {
            Schema.migrateToPaise(db)
            db.update(
                "INSERT INTO bills(ms, quote, inv, date, total, cogs) VALUES(3,0,'S01/2627/00003','08/12/2026',1549900,1380000)"
            )
            Schema.migrateToPaise(db)
            val row = db.query("SELECT total FROM bills WHERE ms = 3").first()
            assertEquals(1549900L, (row["total"] as Number).toLong(),
                "a value written in paise after the marker is left alone")
        } finally {
            db.close()
        }
    }
}
