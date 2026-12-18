package com.swamendu.cckhata.data

import com.swamendu.cckhata.domain.Role
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test

/**
 * A phone that does not know who it is guesses, and a guess on a phone becomes a wrong bill.
 */
class WhoAmITest {

    private val root: File = File.createTempFile("cckhata-me", "").also { it.delete(); it.mkdirs() }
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
        db.update("INSERT INTO branches(code,name,state,series,nextSerial,gstin) VALUES('S01','Mobile Mania','21','S01',1,'21ABCDE1234F1ZC')")
        return db
    }

    @Test fun thePhoneIsToldItsOutletAndShop() {
        val db = open()
        try {
            val me = WhoAmI.of(db, "Counter Phone", Role.CASHIER)
            if (me.outlet != "S01") fail("the outlet was not sent", me.outlet)
            if (me.shop != "Mobile Mania") fail("the shop name was not sent", me.shop)
            if (me.name != "Counter Phone") fail("the device name was not sent", me.name)
        } finally { db.close() }
    }

    @Test fun theShellFollowsTheRole() {
        if (WhoAmI.shellFor(Role.OWNER) != "owner") fail("the owner does not get the owner shell", WhoAmI.shellFor(Role.OWNER))
        if (WhoAmI.shellFor(Role.CLUSTER_MANAGER) != "owner") fail("a cluster manager cannot decide discounts from the phone", WhoAmI.shellFor(Role.CLUSTER_MANAGER))
        if (WhoAmI.shellFor(Role.MANAGER) != "floor") fail("a manager cannot prepare a quote", WhoAmI.shellFor(Role.MANAGER))
        if (WhoAmI.shellFor(Role.CASHIER) != "floor") fail("a cashier cannot prepare a quote", WhoAmI.shellFor(Role.CASHIER))
        if (WhoAmI.shellFor(Role.AUDITOR) != "viewer") fail("an auditor was given more than a view", WhoAmI.shellFor(Role.AUDITOR))
    }

    @Test fun theThreePermissionsMatchTheGate() {
        val db = open()
        try {
            for (role in Role.entries) {
                val me = WhoAmI.of(db, "P", role)
                if (me.canWriteQuote != HubAccess.allowed(role, HubAccess.Call.WRITE_QUOTE)) {
                    fail(role.label + " was told the wrong quote permission", me.canWriteQuote.toString())
                }
                if (me.canDecideDiscount != HubAccess.allowed(role, HubAccess.Call.DECIDE_DISCOUNT)) {
                    fail(role.label + " was told the wrong discount permission", me.canDecideDiscount.toString())
                }
            }
        } finally { db.close() }
    }
}
