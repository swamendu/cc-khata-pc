package com.swamendu.cckhata.data

import com.swamendu.cckhata.domain.Role
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test

/**
 * A brand decides which shelf a person may certify, so moving someone between brands is a change to
 * what he is allowed to do. It must be recorded, with the old value.
 */
class BrandChangeTest {

    private val root: File = File.createTempFile("cckhata-brand", "").also { it.delete(); it.mkdirs() }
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
        db.update("INSERT INTO branches(code,name,state,series,nextSerial,gstin) VALUES('S01','Mobile Mania','21','S01',1,'21ATOHY8756F1ZI')")
        return db
    }

    @Test fun movingARepBetweenBrandsIsRecorded() {
        val db = open()
        try {
            val id = Users.create(db, "Rehan", "1234", Role.CASHIER, brand = "SAMSUNG")
            Users.setBrand(db, id, "VIVO", "Ramesh")
            val entry = ShopSettings.changes(db, 10).firstOrNull { it.action == "person.brand" }
            if (entry == null) { fail("a brand change was not recorded", ""); return }
            if (!entry.detail.contains("SAMSUNG")) fail("the old brand is not in the record", entry.detail)
            if (!entry.detail.contains("VIVO")) fail("the new brand is not in the record", entry.detail)
            if (entry.who != "Ramesh") fail("the record does not say who did it", entry.who)
        } finally { db.close() }
    }

    @Test fun settingTheSameBrandWritesNothing() {
        val db = open()
        try {
            val id = Users.create(db, "Rehan", "1234", Role.CASHIER, brand = "SAMSUNG")
            Users.setBrand(db, id, "samsung", "Ramesh")
            val entries = ShopSettings.changes(db, 10).filter { it.action == "person.brand" }
            if (entries.isNotEmpty()) fail("an unchanged brand was written to the log", entries.toString())
        } finally { db.close() }
    }

    @Test fun theAuditUsesTheNewBrandAtOnce() {
        val db = open()
        try {
            val id = Users.create(db, "Rehan", "1234", Role.CASHIER, brand = "SAMSUNG")
            Users.setBrand(db, id, "VIVO", "Ramesh")
            val b = BrandAudit.brandOf(db, "Rehan")
            if (b != "VIVO") fail("the audit still sees the old brand", b)
        } finally { db.close() }
    }

    @Test fun takingSomeoneOnIsRecorded() {
        val db = open()
        try {
            Users.create(db, "Sunita", "1234", Role.CASHIER, brand = "VIVO", who = "Ramesh")
            val e = ShopSettings.changes(db, 10).firstOrNull { it.action == "person.add" }
            if (e == null) { fail("adding a person was not recorded", ""); return }
            if (!e.detail.contains("Sunita")) fail("the name is not in the record", e.detail)
            if (!e.detail.contains("VIVO")) fail("the brand is not in the record", e.detail)
            if (e.who != "Ramesh") fail("the record does not say who did it", e.who)
        } finally { db.close() }
    }

    @Test fun someoneLeavingIsRecorded() {
        val db = open()
        try {
            val id = Users.create(db, "Sunita", "1234", Role.CASHIER, brand = "VIVO", who = "Ramesh")
            Users.deactivate(db, id, "Ramesh")
            val e = ShopSettings.changes(db, 10).firstOrNull { it.action == "person.left" }
            if (e == null) { fail("a person leaving was not recorded", ""); return }
            if (!e.detail.contains("Sunita")) fail("the name is not in the record", e.detail)
        } finally { db.close() }
    }

    @Test fun aPromotionIsRecorded() {
        val db = open()
        try {
            val id = Users.create(db, "Sunita", "1234", Role.CASHIER, brand = "VIVO", who = "Ramesh")
            val why = Users.setRole(db, id, Role.MANAGER, "Ramesh")
            if (why != null) fail("a role could not be changed", why)
            val e = ShopSettings.changes(db, 10).firstOrNull { it.action == "person.role" }
            if (e == null) { fail("a promotion was not recorded", ""); return }
            if (!e.detail.contains("Cashier")) fail("the old role is not in the record", e.detail)
            if (!e.detail.contains("Manager")) fail("the new role is not in the record", e.detail)
        } finally { db.close() }
    }

    @Test fun theSameRoleWritesNothing() {
        val db = open()
        try {
            val id = Users.create(db, "Sunita", "1234", Role.CASHIER, who = "Ramesh")
            Users.setRole(db, id, Role.CASHIER, "Ramesh")
            val entries = ShopSettings.changes(db, 10).filter { it.action == "person.role" }
            if (entries.isNotEmpty()) fail("an unchanged role was written to the log", entries.toString())
        } finally { db.close() }
    }
}
