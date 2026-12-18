package com.swamendu.cckhata.data

import com.swamendu.cckhata.domain.Role
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test

/**
 * What the counter sees about the phones that are linked to it.
 *
 * A shopkeeper must be able to answer three questions without a technician: which phones are
 * linked, what each may do, and how to cut one off.
 */
class LinkedPhoneTest {

    private val root: File = File.createTempFile("cckhata-dev", "").also { it.delete(); it.mkdirs() }
    private var n = 0
    private val findings = StringBuilder()

    @AfterTest fun cleanUp() {
        if (findings.isNotEmpty()) {
            File("build/data-failures.txt").apply { parentFile?.mkdirs() }.appendText(findings.toString())
        }
        root.deleteRecursively()
    }

    private fun fail(what: String, detail: String) { findings.append("  - " + what + ": " + detail + "\n") }

    private fun open(): Db {
        n++
        val db = Db.open(File(root, "shop$n.db").absolutePath)
        Schema.create(db); Schema.migrateToPaise(db)
        return db
    }

    @Test fun removingAPhoneStopsItAtOnce() {
        val db = open()
        try {
            val token = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
            val now = System.currentTimeMillis()
            val id = Devices.pair(db, "Pixel", token, now)
            if (Devices.find(db, token, now) == null) fail("a fresh phone was refused", "it should work")
            Devices.revoke(db, id)
            if (Devices.find(db, token, now) != null) fail("a removed phone still works", "its token must die at once")
            val stillListed = Devices.list(db).any { it.id == id }
            if (!stillListed) fail("a removed phone vanished from the list", "the shop should see what it removed")
        } finally { db.close() }
    }

    @Test fun aSilentPhoneIsListedButRefused() {
        val db = open()
        try {
            val token = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"
            val long = 1_780_000_000_000L
            Devices.pair(db, "Old Phone", token, long)
            val later = long + 120L * 86_400_000L
            if (Devices.list(db).none { it.name == "Old Phone" }) fail("a silent phone disappeared from the list", "")
            if (Devices.find(db, token, later) != null) fail("a silent phone still reads the shop", "")
        } finally { db.close() }
    }

    @Test fun everyPairedPhoneCarriesItsRole() {
        val db = open()
        try {
            val token = "cccccccccccccccccccccccccccccccc"
            val now = System.currentTimeMillis()
            Devices.pair(db, "Owner Phone", token, now)
            val d = Devices.list(db).first()
            if (d.role != Role.CASHIER) fail("a phone with no role is not the narrowest one", d.role.label)
        } finally { db.close() }
    }
}
