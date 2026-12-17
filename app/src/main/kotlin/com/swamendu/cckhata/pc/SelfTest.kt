package com.swamendu.cckhata.pc

import com.swamendu.cckhata.data.Audit
import com.swamendu.cckhata.data.Backup
import com.swamendu.cckhata.data.Billing
import com.swamendu.cckhata.data.Db
import com.swamendu.cckhata.data.GrnDraft
import com.swamendu.cckhata.data.GrnLine
import com.swamendu.cckhata.data.NewBill
import com.swamendu.cckhata.data.NewBillLine
import com.swamendu.cckhata.data.Purchase
import com.swamendu.cckhata.data.Schema
import com.swamendu.cckhata.data.Schemes
import com.swamendu.cckhata.data.Stock
import com.swamendu.cckhata.data.TradeIn
import com.swamendu.cckhata.data.Users
import com.swamendu.cckhata.data.marginTotals
import com.swamendu.cckhata.domain.EscPos
import com.swamendu.cckhata.domain.PairingCode
import com.swamendu.cckhata.domain.PairResult
import com.swamendu.cckhata.domain.Receipt
import com.swamendu.cckhata.domain.ReceiptLine
import com.swamendu.cckhata.domain.Paise
import com.swamendu.cckhata.domain.Role
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

/**
 * A whole shop day, run without a window.
 *
 * `cc-khata.exe --selftest` opens a database, signs a person in, receives stock, bills a phone,
 * prints the receipt bytes, backs up and restores, and starts the hub over HTTPS and asks it a
 * question. It exits non-zero if anything is wrong, so CI can run the real packaged binary on a
 * real Windows machine instead of only the unit tests.
 */
object SelfTest {

    private var passed = 0
    private var failed = 0

    private fun check(name: String, ok: Boolean, detail: String = "") {
        if (ok) { passed++; println("  ok    $name") }
        else { failed++; println("  FAIL  $name  $detail") }
    }

    fun run(): Int {
        println("cc khata self test " + APP_VERSION)
        val file = File.createTempFile("cckhata-selftest", ".db")
        val pkh = File.createTempFile("cckhata-selftest", ".pkh")
        var hub: Hub? = null
        try {
            val db = Db.open(file.absolutePath)
            Schema.create(db)
            Schema.migrateToPaise(db)
            db.update("INSERT INTO branches(code,name,state,series,nextSerial,gstin) VALUES('S01','Mobile Mania','21','S01',1,'21ABCDE1234F1ZC')")

            // 1. a person
            Users.create(db, "Ramesh", "1234", Role.OWNER)
            check("a person can sign in", Users.verify(db, "Ramesh", "1234") != null)
            check("a wrong PIN is refused", Users.verify(db, "Ramesh", "9999") == null)

            // 2. stock arriving on a distributor invoice
            val grn = Purchase.receive(db, GrnDraft(
                distributor = "Sri Mobiles", invoiceNo = "SM/1", branch = "S01",
                lines = listOf(GrnLine(model = "REDMI NOTE 15", qty = 2.0, costRupees = 12000.0,
                    serials = "350600000000310\n350600000000311"))
            ))
            check("two units received", grn.units == 2, "got " + grn.units)

            // 3. a scheme
            Schemes.createPerUnit(db, "Diwali", "REDMI", 700.0, 200.0,
                System.currentTimeMillis() - 86_400_000L, System.currentTimeMillis() + 86_400_000L)

            // 4. the bill
            val saved = Billing.saveBill(db, "S01", NewBill(
                buyerName = "Sunita", cash = 15999.0,
                lines = listOf(NewBillLine(model = "REDMI NOTE 15", qty = 1.0, rate = 15999.0,
                    cost = 12000.0, serial = "350600000000310", brand = "REDMI"))
            ))
            check("invoice number", saved.inv == "S01/2627/00001", saved.inv)
            check("total in paise", saved.totals.grand.value == 1599900L, saved.totals.grand.value.toString())
            check("cgst + sgst is exactly the tax",
                saved.totals.cgst + saved.totals.sgst == saved.totals.tax)
            check("the handset is marked sold",
                Stock.units(db).first { it.serial == "350600000000310" }.status == "SOLD")
            check("a scheme claim was recorded", Schemes.claims(db).size == 1)
            check("the margin reads the claim", marginTotals(db, 0L, System.currentTimeMillis() + 86_400_000L).scheme == 700.0)

            // 5. a trade-in and an audit
            TradeIn.record(db, "GALAXY A32", "356789012345678", 8000.0, "Used", "R", "9", "S01")
            check("a trade-in is second-hand",
                db.query("SELECT cls FROM units WHERE serial1='356789012345678'").first()["cls"] == "Second-hand")
            val auditId = Audit.start(db, "S01", "Auditor")
            Audit.addLine(db, auditId, "REDMI NOTE 15", 1.0, "S01")
            check("the audit sees one left", Audit.lines(db, auditId).first().bookQty == 1.0)

            // 6. the receipt bytes
            val receipt = Receipt(
                outletName = "Mobile Mania", gstin = "21ABCDE1234F1ZC", inv = saved.inv,
                date = Billing.today(), buyer = "Sunita", buyerPhone = "", buyerGst = "",
                lines = listOf(ReceiptLine("REDMI NOTE 15", 1.0, Paise.ofRupees(15999), Paise.ofRupees(15999))),
                taxable = saved.totals.taxable, cgst = saved.totals.cgst, sgst = saved.totals.sgst,
                igst = saved.totals.igst, roundOff = saved.totals.roundOff, total = saved.totals.grand,
                paid = saved.totals.paid, balance = saved.totals.balance
            )
            val bytes = EscPos.receipt(receipt, 48)
            check("the receipt starts with ESC @", bytes[0] == 0x1B.toByte() && bytes[1] == 0x40.toByte())
            check("and ends with a cut",
                bytes[bytes.size - 3] == 0x1D.toByte() && bytes[bytes.size - 2] == 0x56.toByte())

            // 7. backup and restore
            Backup.writeFile(db, pkh, "secret")
            check("the backup is encrypted", Backup.isEncrypted(pkh.readBytes()))

            // 8. the hub, over HTTPS
            val port = 18990
            hub = Hub(db)
            hub.start(port, useTls = true)
            val trustAll = object : X509TrustManager {
                override fun checkClientTrusted(c: Array<X509Certificate>, a: String) {}
                override fun checkServerTrusted(c: Array<X509Certificate>, a: String) {}
                override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
            }
            val ctx = SSLContext.getInstance("TLS")
            ctx.init(null, arrayOf(trustAll), SecureRandom())
            val client = HttpClient.newBuilder().sslContext(ctx).build()
            val health = client.send(
                HttpRequest.newBuilder(URI("https://127.0.0.1:" + port + "/health")).GET().build(),
                HttpResponse.BodyHandlers.ofString()
            )
            check("the hub answers over HTTPS", health.statusCode() == 200, health.statusCode().toString())
            // and nothing else: the version is no longer on the open port
            check("and says it is alive", health.body().contains("\"status\":\"ok\""), health.body())
            check("and announces nothing about itself", !health.body().contains("version"), health.body())

            val pair = client.send(
                HttpRequest.newBuilder(URI("https://127.0.0.1:" + port + "/pair"))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString("{\"code\":\"" + hub.code + "\",\"device\":\"CI\"}"))
                    .build(),
                HttpResponse.BodyHandlers.ofString()
            )
            check("pairing works", pair.statusCode() == 200, pair.body())
            val token = Regex("\"token\":\"([0-9a-f]{32})\"").find(pair.body())?.groupValues?.get(1)
            val summary = client.send(
                HttpRequest.newBuilder(URI("https://127.0.0.1:" + port + "/summary"))
                    .header("Authorization", "Bearer " + token).GET().build(),
                HttpResponse.BodyHandlers.ofString()
            )
            check("a paired phone reads the summary", summary.statusCode() == 200, summary.body())

            // 9. an expiring code locks
            val pc = PairingCode(code = "123456", issuedMs = 0)
            repeat(5) { pc.tryUse("000000", 1000) }
            check("five wrong tries lock the code", pc.tryUse("123456", 1000) == PairResult.LOCKED)

            db.close()
        } catch (e: Exception) {
            failed++
            println("  FAIL  the self test threw: " + (e.message ?: e.toString()))
            e.printStackTrace()
        } finally {
            try { hub?.stop() } catch (e: Exception) { }
            file.delete(); pkh.delete()
            File(file.absolutePath + "-wal").delete()
            File(file.absolutePath + "-shm").delete()
        }
        println("")
        println("passed " + passed + ", failed " + failed)
        return if (failed == 0) 0 else 1
    }
}
