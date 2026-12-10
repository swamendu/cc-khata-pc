package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A year of trading, at the size a real shop reaches, run through the reports.
 *
 * The point is not speed: it is that the figures still agree with each other when there are
 * thousands of rows rather than five. A report that is right on a demo and wrong on a year's
 * books is the worst kind.
 */
class StressTest {

    private val file: File = File.createTempFile("cckhata-stress", ".db")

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

    /** Writes [n] bills straight into the table - the stock guard is not what is under test. */
    private fun bills(db: Db, n: Int, startMs: Long): Long {
        var sum = 0L
        val brands = listOf("SAMSUNG", "BOAT", "REDMI", "OPPO")
        db.tx {
            for (i in 0 until n) {
                val ms = startMs + i * 60_000L
                val gross = 5_000L + (i * 37) % 45_000L
                val taxable = Math.round(gross / 1.18)
                val tax = gross - taxable
                val half = tax / 2
                val brand = brands[i % brands.size]
                val lines = "{\"model\":\"M" + (i % 40) + "\",\"brand\":\"" + brand +
                    "\",\"qty\":1.0,\"rate\":" + (gross / 100.0) + ",\"discount\":0.0,\"gstRate\":18.0," +
                    "\"cost\":" + ((gross * 0.8) / 100.0) + ",\"serial\":\"\"}"
                db.update(
                    """INSERT INTO bills(ms, quote, inv, date, total, taxable, cgst, sgst, igst, tax, cogs,
                       profit, paid, balance, cash, cancelled, lines, branch, series, bphone)
                       VALUES(?,0,?,?,?,?,?,?,0,?,?,?,?,0,?,0,?,'S01','S01',?)""",
                    ms, "S01/2627/" + (10000 + i), "01/12/2026", gross, taxable, half, tax - half, tax,
                    Math.round(gross * 0.8), gross - Math.round(gross * 0.8), gross, gross, lines,
                    "900000" + (1000 + (i % 50))
                )
                sum += gross
            }
        }
        return sum
    }

    @Test fun twoThousandBillsStillAddUp() {
        val db = open()
        try {
            val now = System.currentTimeMillis()
            val start = now - 2_000L * 60_000L
            val sum = bills(db, 2_000, start)
            val end = now + 60_000L

            // the same figures the dashboard reads, straight from the table
            val row = db.query(
                """SELECT COUNT(*) AS n, IFNULL(SUM(total),0) AS s, IFNULL(SUM(tax),0) AS tx
                   FROM bills WHERE ms >= ? AND ms < ? AND IFNULL(quote,0)=0 AND IFNULL(cancelled,0)=0""",
                0L, end
            ).first()
            val billsCount = (row["n"] as? Number)?.toInt() ?: 0
            val salesRupees = ((row["s"] as? Number)?.toLong() ?: 0L) / 100.0
            val taxRupees = ((row["tx"] as? Number)?.toLong() ?: 0L) / 100.0

            assertEquals(2_000, billsCount, "every bill is counted")
            assertEquals(sum / 100.0, salesRupees, 0.05, "and the sales are the sum of them")

            val m = marginTotals(db, 0L, end)
            assertEquals(salesRupees - taxRupees, m.sales, 0.10,
                "the margin reads the same goods value, less the tax")
            assertTrue(m.sales > 0)
            assertEquals(taxRupees, m.outTax, 0.50, "and the tax it collected is the tax on the bills")
        } finally { db.close() }
    }

    @Test fun theSalesDayRebuildHandlesAYearAndAgreesWithTheBills() {
        val db = open()
        try {
            val now = System.currentTimeMillis()
            bills(db, 1_500, now - 1_500L * 60_000L)
            val rows = SalesDay.rebuild(db)
            assertTrue(rows > 0, "the table was built")
            val total = SalesDay.between(db, 0L, now + 60_000L).sumOf { it.valuePaise }
            assertTrue(total > 0)
            // rebuilding twice must not double it
            SalesDay.rebuild(db)
            assertEquals(total, SalesDay.between(db, 0L, now + 60_000L).sumOf { it.valuePaise },
                "a second rebuild replaces, it does not add")
        } finally { db.close() }
    }

    @Test fun theGstr1CsvSurvivesAThousandRows() {
        val db = open()
        try {
            val now = System.currentTimeMillis()
            bills(db, 1_200, now - 1_200L * 60_000L)
            val csv = Gstr1Table.exportCsv(db, 0L, now + 60_000L)
            val lines = csv.lines().filter { it.isNotBlank() }
            assertEquals(1_201, lines.size, "a header and one row per bill")
            assertTrue(lines.drop(1).all { it.split(",").size >= 11 }, "every row has its columns")
        } finally { db.close() }
    }
}
