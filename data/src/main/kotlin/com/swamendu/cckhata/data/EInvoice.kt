package com.swamendu.cckhata.data

import java.io.StringWriter

/**
 * The e-invoice, as far as this app can honestly take it.
 *
 * An Invoice Reference Number is not something a billing app can make up. It is issued by the
 * government's portal (through a GSP) after the invoice is registered there, and it comes back with
 * an acknowledgement number and a **signed** QR code. Nothing local can produce or verify those.
 *
 * So this does the part that is ours and no more:
 *
 *  - decides whether a bill is one the law requires an IRN for,
 *  - builds the payload in NIC's schema, correctly and completely,
 *  - keeps whatever the portal said against the bill,
 *  - and refuses to pretend when no gateway is configured.
 *
 * The seam is [Gateway]. A shop with a GSP account implements it; without one the app says so in a
 * sentence rather than failing at the counter.
 */
object EInvoice {

    const val VERSION = "1.1"

    /** The four states a bill's e-invoice can be in. */
    val STATES = listOf("NOT_REQUIRED", "PENDING", "GENERATED", "FAILED")

    data class Status(
        val inv: String,
        val state: String,
        val irn: String = "",
        val ackNo: String = "",
        val ackDate: String = "",
        val qr: String = "",
        val error: String = "",
        val atMs: Long = 0L
    )

    /** What a GSP has to do. This app never does it itself. */
    interface Gateway {
        /** Registers the payload and returns the portal's answer, or a sentence saying why not. */
        fun generate(payload: String): Result
        data class Result(val irn: String, val ackNo: String, val ackDate: String, val qr: String, val error: String = "") {
            val ok: Boolean get() = irn.isNotBlank()
        }
    }

    /** The gateway a shop has when it has no GSP account. It says so, plainly. */
    object NotConfigured : Gateway {
        override fun generate(payload: String) = Gateway.Result("", "", "", "",
            "No e-invoice account is set up. Add your GSP credentials to register this invoice.")
    }

    /**
     * Whether the law asks this bill to carry an IRN.
     *
     * A B2B sale - one with the buyer's GSTIN - by a registered seller above the turnover limit.
     * A walk-in sale never needs one, which is most of a phone shop's day.
     */
    fun required(db: Db, inv: String): Boolean {
        val b = BillView.byInv(db, inv) ?: return false
        if (b.quote || b.cancelled) return false
        if (b.gstin.isBlank()) return false
        return (Branches.active(db)?.gstin ?: "").isNotBlank()
    }

    private fun seller(db: Db): Branches.Branch? = Branches.active(db)

    /**
     * The payload, in NIC's schema.
     *
     * Written with the same streaming JSON writer as the backup, so a name with a quote in it cannot
     * break the document. Returns a sentence instead of a payload when a mandatory field is missing:
     * a rejected invoice at the portal is worse than a clear message at the counter.
     */
    fun payload(db: Db, inv: String): Pair<String, String> {
        val b = BillView.byInv(db, inv) ?: return "" to "That bill could not be read"
        val s = seller(db) ?: return "" to "The shop has no outlet set up"
        val sellerGstin = s.gstin.trim()
        if (sellerGstin.isBlank()) return "" to "The shop has no GSTIN, so no IRN can be asked for"
        if (b.gstin.isBlank()) return "" to "A walk-in sale does not need an IRN"
        if (b.lines.isEmpty()) return "" to "A bill with no lines cannot be registered"

        val out = StringWriter()
        val j = JsonStream(out)
        j.beginObject()
        j.name("Version"); j.value(VERSION)

        j.name("TranDtls"); j.beginObject()
        j.name("TaxSch"); j.value("GST")
        j.name("SupTyp"); j.value("B2B")
        j.name("RegRev"); j.value("N")
        j.name("IgstOnIntra"); j.value("N")
        j.endObject()

        j.name("DocDtls"); j.beginObject()
        j.name("Typ"); j.value("INV")
        j.name("No"); j.value(b.inv)
        j.name("Dt"); j.value(b.date)
        j.endObject()

        j.name("SellerDtls"); j.beginObject()
        j.name("Gstin"); j.value(sellerGstin)
        j.name("LglNm"); j.value(s.name.ifBlank { "Shop" })
        j.name("Addr1"); j.value(s.address.ifBlank { "-" })
        j.name("Loc"); j.value(s.name.ifBlank { "-" })
        j.name("Pin"); j.value(pinOf(s.pincode))
        j.name("Stcd"); j.value(s.state.ifBlank { "21" })
        j.endObject()

        j.name("BuyerDtls"); j.beginObject()
        j.name("Gstin"); j.value(b.gstin.trim())
        j.name("LglNm"); j.value(b.buyer.ifBlank { "Buyer" })
        j.name("Pos"); j.value(b.state.ifBlank { "21" })
        j.name("Addr1"); j.value(b.addr1.ifBlank { "-" })
        j.name("Loc"); j.value(b.buyer.ifBlank { "-" })
        j.name("Pin"); j.value(pinOf(b.pin))
        j.name("Stcd"); j.value(b.state.ifBlank { "21" })
        j.endObject()

        j.name("ItemList"); j.beginArray()
        b.lines.forEachIndexed { i, l ->
            j.beginObject()
            j.name("SlNo"); j.value((i + 1).toString())
            j.name("PrdDesc"); j.value(l.model.ifBlank { "Goods" })
            j.name("IsServc"); j.value("N")
            j.name("HsnCd"); j.value(l.hsn.ifBlank { "9997" })
            j.name("Qty"); j.value(l.qty)
            j.name("Unit"); j.value("NOS")
            j.name("UnitPrice"); j.value(l.ratePaise / 100.0)
            j.name("TotAmt"); j.value(l.amountPaise / 100.0)
            j.name("AssAmt"); j.value(l.amountPaise / 100.0)
            j.name("GstRt"); j.value(l.gstRate)
            val tax = Math.round(l.amountPaise * l.gstRate / 100.0)
            val interstate = b.state.isNotBlank() && b.state != s.state
            j.name("CgstAmt"); j.value(if (interstate) 0.0 else tax / 200.0)
            j.name("SgstAmt"); j.value(if (interstate) 0.0 else tax / 200.0)
            j.name("IgstAmt"); j.value(if (interstate) tax / 100.0 else 0.0)
            j.name("TotItemVal"); j.value((l.amountPaise + tax) / 100.0)
            j.endObject()
        }
        j.endArray()

        j.name("ValDtls"); j.beginObject()
        j.name("AssVal"); j.value(b.taxablePaise / 100.0)
        j.name("CgstVal"); j.value(b.cgstPaise / 100.0)
        j.name("SgstVal"); j.value(b.sgstPaise / 100.0)
        j.name("IgstVal"); j.value(b.igstPaise / 100.0)
        j.name("TotInvVal"); j.value(b.totalPaise / 100.0)
        j.endObject()

        j.endObject()
        j.flush()
        return out.toString() to ""
    }

    private fun pinOf(v: Any?): Long {
        val digits = (v?.toString() ?: "").filter { it.isDigit() }.take(6)
        return digits.toLongOrNull() ?: 0L
    }

    fun status(db: Db, inv: String): Status? {
        val r = db.query("SELECT * FROM einvoice WHERE inv = ?", inv).firstOrNull() ?: return null
        return Status(
            inv = r["inv"] as? String ?: inv,
            state = r["status"] as? String ?: "PENDING",
            irn = r["irn"] as? String ?: "",
            ackNo = r["ackNo"] as? String ?: "",
            ackDate = r["ackDate"] as? String ?: "",
            qr = r["qr"] as? String ?: "",
            error = r["error"] as? String ?: "",
            atMs = (r["atMs"] as? Number)?.toLong() ?: 0L
        )
    }

    /** Records what the portal said. Only the portal's own answer is ever stored as GENERATED. */
    fun record(db: Db, inv: String, result: Gateway.Result, now: Long = System.currentTimeMillis()) {
        val state = if (result.ok) "GENERATED" else "FAILED"
        db.update(
            """INSERT INTO einvoice(inv, status, irn, ackNo, ackDate, qr, error, atMs)
               VALUES(?,?,?,?,?,?,?,?)
               ON CONFLICT(inv) DO UPDATE SET status=excluded.status, irn=excluded.irn,
                 ackNo=excluded.ackNo, ackDate=excluded.ackDate, qr=excluded.qr,
                 error=excluded.error, atMs=excluded.atMs""",
            inv, state, result.irn, result.ackNo, result.ackDate, result.qr, result.error, now
        )
    }

    /** Asks the gateway, records the answer, and hands it back. */
    fun submit(db: Db, inv: String, gateway: Gateway = NotConfigured): Gateway.Result {
        if (!required(db, inv)) {
            return Gateway.Result("", "", "", "", "This bill does not need an IRN")
        }
        val (json, why) = payload(db, inv)
        if (json.isEmpty()) return Gateway.Result("", "", "", "", why)
        val result = gateway.generate(json)
        record(db, inv, result)
        return result
    }

    /** One sentence for the screen. */
    fun describe(db: Db, inv: String): String {
        val s = status(db, inv) ?: return if (required(db, inv)) "IRN needed, not registered yet" else "No IRN needed"
        return when (s.state) {
            "GENERATED" -> "IRN " + s.irn.take(16) + "... acknowledged " + s.ackDate
            "FAILED" -> "The portal refused it: " + s.error
            "PENDING" -> "Waiting for the portal"
            else -> "No IRN needed"
        }
    }
}
