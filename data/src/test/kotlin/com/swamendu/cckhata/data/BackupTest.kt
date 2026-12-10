package com.swamendu.cckhata.data

import java.io.File
import java.util.Calendar
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** PP-2.4: the file a shop's ledger survives on. */
class BackupTest {

    private val file: File = File.createTempFile("cckhata-backup-test", ".db")
    private val pkh: File = File.createTempFile("cckhata", ".pkh")

    @AfterTest fun cleanUp() {
        file.delete(); pkh.delete()
        File(file.absolutePath + "-wal").delete()
        File(file.absolutePath + "-shm").delete()
    }

    private fun seeded(): Db {
        val db = Db.open(file.absolutePath)
        Schema.create(db)
        Schema.migrateToPaise(db)
        db.update("INSERT INTO branches(code,name,state,series,nextSerial,gstin) VALUES('S01','Mobile Mania','21','S01',2,'21ABCDE1234F1Z5')")
        val now = Calendar.getInstance().apply { clear(); set(2026, 11, 8, 12, 0, 0) }.timeInMillis
        Stock.receive(db, "Samsung A57", "350600000000310", 71000.0, 79999.0, "S01")
        val b = Billing.saveBill(db, "S01", NewBill(
            // a Rs 79,999 sale to an unregistered buyer now has to be named and addressed,
            // because Rule 46(e) applies above Rs 50,000 of taxable value
            buyerName = "Ramesh", buyerAddr1 = "College Square", buyerState = "21",
            lines = listOf(NewBillLine(model = "Samsung A57", qty = 1.0, rate = 79999.0, gstRate = 18.0,
                cost = 71000.0, serial = "350600000000310")),
            cash = 79999.0
        ), now)
        assertEquals(7999900L, b.totals.grand.value)
        return db
    }

    private fun blank(): Db {
        val f = File.createTempFile("cckhata-restore", ".db")
        val db = Db.open(f.absolutePath)
        Schema.create(db)
        Schema.migrateToPaise(db)
        return db
    }

    @Test fun aRoundTripKeepsTheMoneyExactly() {
        val src = seeded()
        val json = Backup.toJson(src)
        src.close()

        val dst = blank()
        try {
            val r = Backup.fromJson(dst, json)
            assertEquals(1, r.bills)
            assertEquals(7999900L, r.totalPaise, "the restored total is the same paise")
            val row = dst.query("SELECT total, cgst, sgst, tax FROM bills").first()
            val tax = (row["tax"] as Number).toLong()
            assertEquals(tax, (row["cgst"] as Number).toLong() + (row["sgst"] as Number).toLong(),
                "the tax halves still add up after a restore")
        } finally { dst.close() }
    }

    @Test fun theFileCarriesRupeesNotPaise() {
        val src = seeded()
        val json = Backup.toJson(src)
        src.close()
        assertTrue(json.contains("79999.0") || json.contains("79999"),
            "the file holds rupees, which is what the Android app writes")
        assertTrue(!json.contains("7999900"), "it must not hold paise")
    }

    @Test fun anEncryptedFileNeedsItsPassword() {
        val src = seeded()
        Backup.writeFile(src, pkh, "shop secret")
        src.close()

        val raw = pkh.readBytes()
        assertTrue(Backup.isEncrypted(raw), "the file is marked PKH1")

        val dst = blank()
        try {
            val r = Backup.readFile(dst, pkh, "shop secret")
            assertEquals(7999900L, r.totalPaise)
        } finally { dst.close() }

        val wrong = blank()
        try {
            var threw = false
            try { Backup.readFile(wrong, pkh, "not the password") } catch (e: Exception) { threw = true }
            assertTrue(threw, "a wrong password must not silently produce an empty shop")
        } finally { wrong.close() }
    }

    @Test fun anUnencryptedFileRoundTripsToo() {
        val src = seeded()
        Backup.writeFile(src, pkh, null)
        src.close()
        assertTrue(!Backup.isEncrypted(pkh.readBytes()), "no password means a plain zip")

        val dst = blank()
        try {
            assertEquals(7999900L, Backup.readFile(dst, pkh, null).totalPaise)
        } finally { dst.close() }
    }

    @Test fun aRupeeBackupFromTheAndroidAppBecomesPaise() {
        val json = """
        {"type":"penkhata-backup","format":1,
         "invoices":[{"ms":1000,"quote":0,"inv":"MM/2627/0612/001","date":"08/12/2026",
                      "total":79999.0,"taxable":67795.76,"cgst":6101.62,"sgst":6101.62,"igst":0,"tax":12203.24,
                      "cogs":71000.0,"paid":79999.0,"balance":0,"lines":"[]","cancelled":0}],
         "branches":[{"code":"MM","name":"Mobile Mania","state":"21","series":"MM","nextSerial":2,"gstin":"21ABCDE1234F1Z5"}]}
        """.trimIndent()
        val dst = blank()
        try {
            val r = Backup.fromJson(dst, json)
            assertEquals(7999900L, r.totalPaise, "79,999 rupees arrives as 7,999,900 paise")
            val row = dst.query("SELECT total, cogs FROM bills").first()
            assertEquals(7999900L, (row["total"] as Number).toLong())
            assertEquals(7100000L, (row["cogs"] as Number).toLong(), "cost converts too")
        } finally { dst.close() }
    }

    @Test fun somethingThatIsNotABackupIsRefused() {
        val dst = blank()
        try {
            var threw = false
            try { Backup.fromJson(dst, "{\"type\":\"something-else\"}") } catch (e: Exception) { threw = true }
            assertTrue(threw, "a file that is not a backup must be refused, not half-imported")
        } finally { dst.close() }
    }
}
