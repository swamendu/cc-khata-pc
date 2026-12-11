package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * The backup must know about every table the schema creates.
 *
 * This is the test that was missing: a table added to `Schema.kt` and forgotten in `Backup.kt`
 * loses its rows on restore, silently, and the shop only finds out when the data is needed.
 */
class BackupCoverageTest {

    private val file: File = File.createTempFile("cckhata-cov", ".db")

    @AfterTest fun cleanUp() {
        file.delete()
        File(file.absolutePath + "-wal").delete()
        File(file.absolutePath + "-shm").delete()
    }

    /** Tables that are deliberately not carried, and why. */
    private val excluded = mapOf(
        "meta" to "machine-local: the last auto-backup time and similar",
        "users" to "logins and PIN hashes stay on the machine that owns them",
        "devices" to "a pairing record for this machine only",
        "will" to "a placeholder table",
        "bill_pdfs" to "a convenience copy of the issued PDF; a bill can always be rebuilt from " +
            "the bill itself, and carrying thousands of PDFs would make the backup enormous",
        "sqlite_sequence" to "sqlite's own bookkeeping"
    )

    @Test fun everySchemaTableIsCarried() {
        val db = Db.open(file.absolutePath)
        try {
            Schema.create(db)
            val inSchema = db.query(
                "SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%'"
            ).map { it["name"] as String }.toSet()

            val carried = Backup.tablesCarried()
            val missing = inSchema.filter { it !in carried && it !in excluded.keys }.sorted()
            assertTrue(missing.isEmpty(),
                "these tables are in the schema but not in the backup, so a restore would lose them: $missing")
        } finally { db.close() }
    }

    @Test fun everyColumnItNamesActuallyExists() {
        val db = Db.open(file.absolutePath)
        try {
            Schema.create(db)
            val problems = mutableListOf<String>()
            for ((table, cols) in Backup.tableColumns()) {
                val real = db.query("PRAGMA table_info($table)").map { it["name"] as String }.toSet()
                if (real.isEmpty()) { problems.add("$table does not exist"); continue }
                val ghosts = cols.filter { it !in real }
                if (ghosts.isNotEmpty()) problems.add("$table has no column(s) $ghosts")
            }
            assertTrue(problems.isEmpty(), "the backup names columns that are not there: $problems")
        } finally { db.close() }
    }
}
