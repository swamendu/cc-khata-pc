package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HealthCheckTest {

    private val file: File = File.createTempFile("cckhata-health", ".db")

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

    @Test fun aFreshInstallIsHealthy() {
        val db = open()
        try {
            val r = HealthCheck.run(db, file.absolutePath, "1.0.0", "PP7.10")
            assertTrue(r.healthy, "failures: " + r.checks.filter { !it.ok }.joinToString { it.name + " - " + it.detail })
            assertTrue(r.passed >= 14, "it ran " + r.checks.size + " checks")
        } finally { db.close() }
    }

    @Test fun everyCheckCarriesAPlainLanguageFixWhenItFails() {
        val db = open()
        try {
            val r = HealthCheck.run(db, file.absolutePath, "1.0.0", "PP7.10")
            r.checks.filter { !it.ok && !it.warnOnly }.forEach {
                assertTrue(it.fix.isNotBlank(), it.name + " failed without telling the user what to do")
            }
        } finally { db.close() }
    }

    @Test fun aRolledBackClockIsCaught() {
        val db = open()
        try {
            db.update("INSERT INTO bills(ms, quote, inv, date, total) VALUES(?,0,'S01/2627/00001','09/12/2026',100)",
                System.currentTimeMillis() + 30L * 86_400_000L)
            val r = HealthCheck.run(db, file.absolutePath, "1.0.0", "PP7.10")
            val clock = r.checks.first { it.name.contains("clock") }
            assertTrue(!clock.ok, "a bill dated in the future means the clock is wrong")
            assertTrue(clock.fix.contains("financial year"), "and the fix says why it matters")
        } finally { db.close() }
    }

    @Test fun aDisturbedSeriesIsCaught() {
        val db = open()
        try {
            db.update("INSERT INTO branches(code,name,state,series,nextSerial,gstin) VALUES('S01','M','21','S01',1,'21X')")
            db.update("INSERT INTO bills(ms, quote, inv, date, total) VALUES(1,0,'S01/2627/00050','09/12/2026',100)")
            val r = HealthCheck.run(db, file.absolutePath, "1.0.0", "PP7.10")
            val series = r.checks.first { it.name.contains("next number") }
            assertTrue(!series.ok, "next serial 1 is behind the number already used")
        } finally { db.close() }
    }

    @Test fun anUnsetShopIsAWarningNotAFailure() {
        val db = open()
        try {
            val r = HealthCheck.run(db, file.absolutePath, "1.0.0", "PP7.10")
            val setup = r.checks.first { it.name.contains("shop has been set up") }
            assertTrue(!setup.ok, "no shop yet")
            assertTrue(setup.warnOnly, "but a fresh install is not broken")
            assertTrue(r.healthy, "so the install is still healthy")
        } finally { db.close() }
    }

    @Test fun theRulesRunWithoutADatabase() {
        val r = HealthCheck.runRulesOnly()
        assertTrue(r.healthy, "failures: " + r.checks.filter { !it.ok }.joinToString { it.name })
        assertEquals(5, r.checks.size)
    }
}
