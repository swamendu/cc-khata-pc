package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MergeTest {

    private val src: File = File.createTempFile("cckhata-merge-src", ".db")
    private val dst: File = File.createTempFile("cckhata-merge-dst", ".db")

    @AfterTest fun cleanUp() {
        for (f in listOf(src, dst)) {
            f.delete()
            File(f.absolutePath + "-wal").delete()
            File(f.absolutePath + "-shm").delete()
        }
    }

    private fun open(f: File): Db {
        val db = Db.open(f.absolutePath)
        Schema.create(db)
        Schema.migrateToPaise(db)
        db.update("INSERT INTO branches(code,name,state,series,nextSerial,gstin) VALUES('S01','M','21','S01',1,'21X')")
        return db
    }

    @Test fun mergeBringsInWhatThisMachineDoesNotHave() {
        val a = open(src)
        val b = open(dst)
        try {
            a.update("INSERT INTO customers(phone,name,lastMs) VALUES('9000000001','Ramesh',1)")
            a.update("INSERT INTO customers(phone,name,lastMs) VALUES('9000000002','Sita',2)")
            b.update("INSERT INTO customers(phone,name,lastMs) VALUES('9000000001','Ramesh',1)")

            val r = Merge.fromJson(b, Backup.toJson(a))
            assertTrue(r.ok, r.error)
            assertEquals(1, r.customers, "only the customer this machine did not have")
            assertEquals(1, r.skipped, "and the one it did have is left alone")
            assertEquals(2, (b.query("SELECT COUNT(*) AS n FROM customers").first()["n"] as Number).toInt())
        } finally { a.close(); b.close() }
    }

    @Test fun mergeNeverOverwritesAPhoneItAlreadyHas() {
        val a = open(src)
        val b = open(dst)
        try {
            a.update("INSERT INTO customers(phone,name,lastMs) VALUES('9000000001','Name From The Other PC',1)")
            b.update("INSERT INTO customers(phone,name,lastMs) VALUES('9000000001','The Name Here',1)")
            Merge.fromJson(b, Backup.toJson(a))
            val name = b.query("SELECT name FROM customers WHERE phone='9000000001'").first()["name"]
            assertEquals("The Name Here", name, "the row already here wins")
        } finally { a.close(); b.close() }
    }

    @Test fun anImeiAlreadyOnTheShelfIsNotAddedTwice() {
        val a = open(src)
        val b = open(dst)
        try {
            a.update("INSERT INTO units(sku,serial1,cost,dateIn,status,billMs,branch,mrp,qty) VALUES('X','350600000000301',100,'01/12/2026','IN_STOCK',0,'S01',0,1)")
            a.update("INSERT INTO units(sku,serial1,cost,dateIn,status,billMs,branch,mrp,qty) VALUES('Y','350600000000302',100,'01/12/2026','IN_STOCK',0,'S01',0,1)")
            b.update("INSERT INTO units(sku,serial1,cost,dateIn,status,billMs,branch,mrp,qty) VALUES('X','350600000000301',100,'01/12/2026','IN_STOCK',0,'S01',0,1)")
            val r = Merge.fromJson(b, Backup.toJson(a))
            assertEquals(1, r.units)
            assertEquals(2, (b.query("SELECT COUNT(*) AS n FROM units").first()["n"] as Number).toInt())
        } finally { a.close(); b.close() }
    }

    @Test fun aBillNumberAlreadyHereIsNotDuplicated() {
        val a = open(src)
        val b = open(dst)
        try {
            a.update("""INSERT INTO bills(ms, quote, inv, date, total, taxable, cgst, sgst, igst, tax, paid, balance,
                cancelled) VALUES(1,0,'S01/2627/00001','01/12/2026',11800,10000,900,900,0,1800,11800,0,0)""")
            b.update("""INSERT INTO bills(ms, quote, inv, date, total, taxable, cgst, sgst, igst, tax, paid, balance,
                cancelled) VALUES(1,0,'S01/2627/00001','01/12/2026',11800,10000,900,900,0,1800,11800,0,0)""")
            val r = Merge.fromJson(b, Backup.toJson(a))
            assertEquals(0, r.bills, "the same invoice number is the same bill")
            assertEquals(1, (b.query("SELECT COUNT(*) AS n FROM bills").first()["n"] as Number).toInt())
        } finally { a.close(); b.close() }
    }

    @Test fun aFileThatIsNotABackupIsRefused() {
        val b = open(dst)
        try {
            val r = Merge.fromJson(b, "not a backup at all")
            assertTrue(!r.ok)
            assertTrue(r.error.contains("not a backup"))
        } finally { b.close() }
    }
}
