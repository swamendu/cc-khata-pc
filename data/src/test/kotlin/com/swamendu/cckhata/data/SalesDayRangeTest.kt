package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class SalesDayRangeTest {

    private val file: File = File.createTempFile("cckhata-range", ".db")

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

    /** Writes one sales_day row as if a bill had been made on that date. */
    private fun day(db: Db, ms: Long, brand: String = "SAMSUNG", value: Long = 100_000L) {
        db.update("INSERT OR REPLACE INTO sales_day(day, brand, units, value, cogs, bills, ms) VALUES(?,?,?,?,?,?,?)",
            SalesDay.dayOf(ms), brand, 1.0, value, 0L, 1, ms)
    }

    private fun at(year: Int, month: Int, dayOfMonth: Int): Long =
        java.util.Calendar.getInstance().apply { clear(); set(year, month - 1, dayOfMonth, 12, 0, 0) }.timeInMillis

    @Test fun aMonthRangeReadsOnlyThatMonth() {
        val db = open()
        try {
            day(db, at(2026, 10, 15), value = 111_100L)
            day(db, at(2026, 11, 5), value = 222_200L)
            day(db, at(2026, 12, 20), value = 333_300L)

            val nov = SalesDay.between(db, at(2026, 11, 1), at(2026, 12, 1))
            assertEquals(1, nov.size, "only November")
            assertEquals(222_200L, nov.first().valuePaise)
        } finally { db.close() }
    }

    @Test fun anOctoberDayIsNotDraggedIntoANovemberDecemberRange() {
        val db = open()
        try {
            day(db, at(2026, 10, 15), value = 111_100L)
            day(db, at(2026, 11, 5), value = 222_200L)
            day(db, at(2026, 12, 20), value = 333_300L)

            val rows = SalesDay.between(db, at(2026, 11, 1), at(2027, 1, 1))
            assertEquals(2, rows.size, "November and December, and no October")
            assertEquals(555_500L, rows.sumOf { it.valuePaise })
        } finally { db.close() }
    }

    @Test fun aJanuaryDayIsNotDraggedInEither() {
        val db = open()
        try {
            day(db, at(2026, 11, 5), value = 222_200L)
            day(db, at(2027, 1, 2), value = 444_400L)
            val rows = SalesDay.between(db, at(2026, 11, 1), at(2027, 1, 1))
            assertEquals(1, rows.size, "January 2027 is outside a 2026 range")
        } finally { db.close() }
    }

    @Test fun theDayIsStillStoredForDisplay() {
        val db = open()
        try {
            day(db, at(2026, 11, 5))
            val r = SalesDay.between(db, 0L, 2_000_000_000_000L).first()
            assertEquals("05/11/2026", r.day, "the readable date is kept beside the number")
        } finally { db.close() }
    }
}
