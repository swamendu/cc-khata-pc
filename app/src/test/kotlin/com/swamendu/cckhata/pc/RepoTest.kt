package com.swamendu.cckhata.pc

import com.swamendu.cckhata.data.Db
import com.swamendu.cckhata.data.Schema
import com.swamendu.cckhata.data.marginTotals
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The screens read rupees; the database holds paise. This test exists because the dashboard once
 * showed a shop's sales a hundred times too large - a screenshot caught it, not a unit test.
 */
class RepoTest {

    private val file: File = File.createTempFile("cckhata-repo", ".db")

    @AfterTest fun cleanUp() {
        file.delete()
        File(file.absolutePath + "-wal").delete()
        File(file.absolutePath + "-shm").delete()
    }

    private fun seeded(): Db {
        val db = Db.open(file.absolutePath)
        Schema.create(db)
        Schema.migrateToPaise(db)
        Repo.seedSample(db)
        return db
    }

    @Test fun theDashboardReadsRupeesNotPaise() {
        val db = seeded()
        try {
            val t = Repo.totals(db, 0L, System.currentTimeMillis() + 86_400_000L)
            assertEquals(3, t.bills)
            // 79,999 + 24,999 + 15,499
            assertEquals(120497.0, t.sales, 0.01, "the dashboard must not show a hundred times the sales")
            assertEquals(106300.0, t.cogs, 0.01)
            assertEquals(14197.0, t.gross, 0.01)
        } finally { db.close() }
    }

    @Test fun theDashboardAndTheMarginScreenAgreeOnSales() {
        val db = seeded()
        try {
            val to = System.currentTimeMillis() + 86_400_000L
            val t = Repo.totals(db, 0L, to)
            val m = marginTotals(db, 0L, to)
            // the dashboard shows what was taken; the margin shows what the shop earned.
            // They differ by exactly the GST, which belongs to the government.
            assertEquals(t.sales - t.tax, m.sales, 0.05,
                "turnover less the tax collected is the shop's own sales")
        } finally { db.close() }
    }

    @Test fun aBillWithNoCostIsCountedAsSuch() {
        val db = seeded()
        try {
            val t = Repo.totals(db, 0L, System.currentTimeMillis() + 86_400_000L)
            assertEquals(0, t.noCost, "every sample bill carries a cost")
        } finally { db.close() }
    }
}
