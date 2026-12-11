package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The period every figure is read through, the way Tally's F2 works: a From and a To date, with
 * the presets a shop actually asks for.
 */
class PeriodTest {

    private val file: File = File.createTempFile("cckhata-period", ".db")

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

    private fun ms(y: Int, m: Int, d: Int): Long = java.util.Calendar.getInstance().apply {
        clear(); set(y, m - 1, d, 12, 0, 0)
    }.timeInMillis

    @Test fun withNothingSetItReadsTheWholeYear() {
        val db = open()
        try {
            val p = Period.current(db, ms(2026, 12, 11))
            assertEquals(FiscalYear.start("2627"), p.from)
            assertEquals(FiscalYear.end("2627"), p.to)
            assertEquals("2627", p.fy)
        } finally { db.close() }
    }

    @Test fun aPeriodCanBeSetAndReadBack() {
        val db = open()
        try {
            Period.set(db, ms(2026, 12, 1), ms(2027, 1, 1))
            val p = Period.current(db)
            assertTrue(p.contains(ms(2026, 12, 15)), "a day inside")
            assertTrue(!p.contains(ms(2027, 1, 2)), "a day after")
            assertTrue(p.label.contains("1 Dec 2026"), p.label)
            assertTrue(p.label.contains("31 Dec 2026"), "the label names the last day, not the moment after it: " + p.label)
        } finally { db.close() }
    }

    @Test fun aBackwardsPeriodIsRefused() {
        val db = open()
        try {
            var threw = false
            try { Period.set(db, ms(2027, 1, 1), ms(2026, 12, 1)) } catch (e: Exception) { threw = true }
            assertTrue(threw, "the period must end after it starts")
        } finally { db.close() }
    }

    @Test fun thisMonthRunsFirstToLast() {
        val (f, t) = Period.thisMonth(ms(2026, 12, 11))
        assertEquals(Period.startOfDay(ms(2026, 12, 1)), f)
        assertEquals(Period.startOfDay(ms(2027, 1, 1)), t)
    }

    @Test fun lastMonthIsTheOneBefore() {
        val (f, t) = Period.lastMonth(ms(2026, 12, 11))
        assertEquals(Period.startOfDay(ms(2026, 11, 1)), f)
        assertEquals(Period.startOfDay(ms(2026, 12, 1)), t)
    }

    @Test fun last30DaysEndsTomorrow() {
        val (f, t) = Period.last30(ms(2026, 12, 11))
        assertEquals(30, ((t - f) / 86_400_000L).toInt())
        assertTrue(t > f)
    }

    @Test fun theFinancialYearPresetsRunAprilToMarch() {
        val (f, t) = Period.thisFy(ms(2026, 12, 11))
        assertEquals(FiscalYear.start("2627"), f)
        assertEquals(FiscalYear.end("2627"), t)

        val (pf, pt) = Period.lastFy(ms(2026, 12, 11))
        assertEquals(FiscalYear.start("2526"), pf, "the year before this one")
        assertEquals(FiscalYear.end("2526"), pt)
    }

    @Test fun resetGoesBackToTheYear() {
        val db = open()
        try {
            Period.set(db, ms(2026, 12, 1), ms(2026, 12, 5))
            Period.reset(db, ms(2026, 12, 11))
            assertEquals(FiscalYear.start("2627"), Period.current(db).from)
        } finally { db.close() }
    }

    @Test fun aDateCanBeTypedTheWayAShopTypesIt() {
        assertTrue(Period.parseDate("2026-12-11") != null)
        assertTrue(Period.parseDate("11-12-2026") != null)
        assertTrue(Period.parseDate("11/12/2026") != null)
        assertTrue(Period.parseDate("11 Dec 2026") != null)
        assertTrue(Period.parseDate("not a date") == null)
        assertTrue(Period.parseDate("") == null)
    }

    @Test fun theTwoWaysOfWritingTheSameDayAgree() {
        val a = Period.parseDate("2026-12-11")!!
        val b = Period.parseDate("11-12-2026")!!
        assertEquals(a, b, "one day, however it is typed")
    }
}
