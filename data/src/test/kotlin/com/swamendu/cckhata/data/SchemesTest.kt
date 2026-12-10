package com.swamendu.cckhata.data

import java.io.File
import java.util.Calendar
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** PP-3.3: the claim is recorded when the bill is saved, not guessed afterwards. */
class SchemesTest {

    private val file: File = File.createTempFile("cckhata-scheme", ".db")

    @AfterTest fun cleanUp() {
        file.delete()
        File(file.absolutePath + "-wal").delete()
        File(file.absolutePath + "-shm").delete()
    }

    private fun seeded(): Db {
        val db = Db.open(file.absolutePath)
        Schema.create(db)
        Schema.migrateToPaise(db)
        db.update("INSERT INTO branches(code,name,state,series,nextSerial,gstin) VALUES('S01','Mobile Mania','21','S01',1,'21ABCDE1234F1Z5')")
        return db
    }

    private fun at(y: Int, m: Int, d: Int): Long =
        Calendar.getInstance().apply { clear(); set(y, m - 1, d, 12, 0, 0) }.timeInMillis

    private fun billWith(
        brand: String,
        serial: String,
        qty: Double = 1.0,
        rate: Double = 15000.0,
        cost: Double = 12000.0,
        model: String = "Model " + brand
    ): NewBill = NewBill(lines = listOf(NewBillLine(model = model, qty = qty, rate = rate,
        serial = serial, brand = brand, cost = cost)))

    @Test fun aPerUnitSchemePaysWhenTheBillIsSaved() {
        val db = seeded()
        try {
            val now = at(2026, 12, 8)
            Schemes.createPerUnit(db, "Diwali", "SAMSUNG", 700.0, 200.0, at(2026, 10, 1), at(2026, 12, 31))
            Stock.receive(db, "Model SAMSUNG", "350600000000310", 12000.0, 15000.0, "S01")

            val saved = Billing.saveBill(db, "S01", billWith("SAMSUNG", "350600000000310"), now)
            assertEquals("S01/2627/00001", saved.inv)

            val claims = Schemes.claims(db)
            assertEquals(1, claims.size, "the bill earned a claim")
            assertEquals(70000L, claims[0].amountPaise, "700 rupees per unit is 70,000 paise")
            assertEquals(saved.inv, claims[0].inv)
        } finally { db.close() }
    }

    @Test fun theClaimReachesTheMargin() {
        val db = seeded()
        try {
            val now = at(2026, 12, 8)
            Schemes.createPerUnit(db, "Diwali", "SAMSUNG", 700.0, 200.0, at(2026, 10, 1), at(2026, 12, 31))
            Stock.receive(db, "Model SAMSUNG", "350600000000310", 12000.0, 15000.0, "S01")
            Billing.saveBill(db, "S01", billWith("SAMSUNG", "350600000000310"), now)

            val m = marginTotals(db, now - 86_400_000L, now + 86_400_000L)
            assertEquals(700.0, m.scheme, 0.01, "the scheme shows as income")
            assertEquals(200.0, m.dealerShare, 0.01, "and the dealer share as a cost")
            // 15,000 inclusive is 12,711.86 of goods. The 2,288.14 of GST is not margin, so the true
            // margin is the goods margin plus the scheme less the dealer's share - not 3,500.
            // both sides before GST: 15,000 sold and 12,000 bought, each including 18%
            assertEquals(15000.0 / 1.18 - 12000.0 / 1.18 + 700.0 - 200.0, m.net, 0.05,
                "true margin is on the goods, and the GST is not the shop's")
        } finally { db.close() }
    }

    @Test fun aSchemeOutsideItsWindowPaysNothing() {
        val db = seeded()
        try {
            Schemes.createPerUnit(db, "Old scheme", "SAMSUNG", 700.0, 0.0, at(2026, 1, 1), at(2026, 3, 31))
            Stock.receive(db, "Model SAMSUNG", "350600000000310", 12000.0, 15000.0, "S01")
            Billing.saveBill(db, "S01", billWith("SAMSUNG", "350600000000310"), at(2026, 12, 8))
            assertEquals(0, Schemes.claims(db).size, "a December bill earns nothing from a closed scheme")
        } finally { db.close() }
    }

    @Test fun aSchemeWithNoBrandAppliesToEverything() {
        val db = seeded()
        try {
            Schemes.createPerUnit(db, "Store wide", "", 100.0, 0.0, at(2026, 4, 1), at(2027, 3, 31))
            Stock.receive(db, "Model VIVO", "350600000000310", 10000.0, 12000.0, "S01")
            Billing.saveBill(db, "S01", billWith("VIVO", "350600000000310"), at(2026, 12, 8))
            assertEquals(1, Schemes.claims(db).size, "a blank brand matches any line")
        } finally { db.close() }
    }

    @Test fun aSlabSchemePaysTheDifferenceNotTwice() {
        val db = seeded()
        try {
            val now = at(2026, 12, 8)
            db.update("""INSERT INTO schemes(name,brand,kind,fromMs,toMs,perUnit,dealerShare,status)
                         VALUES('Slab','SAMSUNG','SLAB',?,?,0,0,'OPEN')""", at(2026, 4, 1), at(2027, 3, 31))
            val id = (db.query("SELECT id FROM schemes").first()["id"] as Number).toLong()
            db.update("INSERT INTO scheme_slabs(schemeId,fromQty,toQty,perUnit) VALUES(?,1,3,10000)", id)
            db.update("INSERT INTO scheme_slabs(schemeId,fromQty,toQty,perUnit) VALUES(?,4,6,40000)", id)

            // three handsets, three serials, three lines: one serial per line is the rule
            val serials = listOf("350600000000301", "350600000000302", "350600000000303")
            for (s in serials) Stock.receive(db, "Model SAMSUNG", s, 10000.0, 12000.0, "S01")
            Billing.saveBill(db, "S01", NewBill(lines = serials.map {
                NewBillLine(model = "Model SAMSUNG", qty = 1.0, rate = 12000.0, cost = 10000.0,
                    serial = it, brand = "SAMSUNG")
            }), now)
            assertEquals(30000L, Schemes.claims(db).sumOf { it.amountPaise }, "three units at the first slab")

            Stock.receive(db, "Model SAMSUNG", "350600000000304", 10000.0, 12000.0, "S01")
            Billing.saveBill(db, "S01", billWith("SAMSUNG", "350600000000304"), now)
            val total = Schemes.claims(db).sumOf { it.amountPaise }
            assertEquals(160000L, total, "four units earn 1,600 in total, not 1,600 on top of 300")
        } finally { db.close() }
    }
}
