package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Every column of every carried table, not just every table.
 *
 * `BackupCoverageTest` checks that a table is carried at all. That test passed while three columns
 * of `units` were being silently dropped - the outlet that holds the phone, the MRP, and the count
 * in a non-serialised row. A backup that restores every table but loses a column is a backup that
 * loses the shop's stock quietly, which is the worst kind.
 *
 * So this asks the database what columns each table has, and requires the backup to carry all of
 * them - with the exceptions written down and reasoned, never assumed.
 */
class BackupColumnCoverageTest {

    private val file: File = File.createTempFile("cckhata-cols", ".db")

    @AfterTest fun cleanUp() {
        file.delete()
        File(file.absolutePath + "-wal").delete()
        File(file.absolutePath + "-shm").delete()
    }

    /** Columns deliberately left out of a table that is otherwise carried, and why. */
    private val allowedGaps: Map<String, List<String>> = mapOf(
        // nothing yet: every column of every carried table must be carried
    )

    @Test fun everyColumnOfEveryCarriedTableIsCarried() {
        val db = Db.open(file.absolutePath)
        try {
            Schema.create(db)
            Schema.migrateToPaise(db)

            val carried = Backup.TABLES
            val problems = mutableListOf<String>()

            for ((table, columns) in carried) {
                val actual = db.query("PRAGMA table_info(" + table + ")")
                    .mapNotNull { it["name"] as? String }
                if (actual.isEmpty()) continue

                val gaps = actual.filter { it !in columns && it !in (allowedGaps[table] ?: emptyList()) }
                if (gaps.isNotEmpty()) problems.add(table + " drops " + gaps)
            }

            if (problems.isNotEmpty()) {
                java.io.File("build/data-failures.txt").appendText(
                    "column gaps:\n  " + problems.joinToString("\n  ") + "\n")
            }
            assertTrue(problems.isEmpty(),
                "a backup must carry every column of every table it carries:\n  " + problems.joinToString("\n  "))
        } finally { db.close() }
    }

    @Test fun aUnitKeepsItsOutletItsPriceAndItsCount() {
        val db = Db.open(file.absolutePath)
        val out = File(file.absolutePath + ".pkh")
        try {
            Schema.create(db)
            Schema.migrateToPaise(db)
            db.update("INSERT INTO branches(code,name,state,series,nextSerial,gstin) VALUES('S02','M','21','S02',1,'21X')")
            Master.addModel(db, "SAMSUNG", "accessories", "SCREEN GUARD", hsn = "3926")
            Purchase.receive(db, GrnDraft(distributor = "D", invoiceNo = "1", branch = "S02",
                lines = listOf(GrnLine(model = "SCREEN GUARD", qty = 7.0, costRupees = 50.0,
                    hsn = "3926", category = "accessories"))))
            db.update("UPDATE units SET mrp = 19900 WHERE sku = 'SCREEN GUARD'")

            Backup.writeFile(db, out, null)
            db.update("DELETE FROM units")
            Backup.readFile(db, out, null)

            val row = db.query("SELECT branch, qty, mrp FROM units WHERE sku = 'SCREEN GUARD'").first()
            assertTrue(row != null, "the unit came back at all")
            assertTrue(row!!["branch"] == "S02", "the outlet that holds it: " + row["branch"])
            assertTrue((row["qty"] as Number).toInt() == 7, "how many there are: " + row["qty"])
            assertTrue((row["mrp"] as Number).toLong() == 19900L, "what it is priced at: " + row["mrp"])
        } finally {
            db.close()
            out.delete()
        }
    }
}
