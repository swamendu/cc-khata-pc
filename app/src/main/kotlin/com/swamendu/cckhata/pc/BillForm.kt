package com.swamendu.cckhata.pc

import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.swamendu.cckhata.data.Billing
import com.swamendu.cckhata.data.Db
import com.swamendu.cckhata.data.NewBill
import com.swamendu.cckhata.data.NewBillLine
import com.swamendu.cckhata.data.Pincodes
import com.swamendu.cckhata.data.Stock
import com.swamendu.cckhata.domain.Paise
import com.swamendu.cckhata.domain.resolvePlaceOfSupply
import com.swamendu.cckhata.domain.stateName

class DraftLine {
    var model by mutableStateOf("")
    var brand by mutableStateOf("")
    var serial by mutableStateOf("")
    var qty by mutableStateOf("1")
    var rate by mutableStateOf("")
    var disc by mutableStateOf("0")
    var gst by mutableStateOf("18")
    var cost by mutableStateOf("")
    /** A phone taken in trade on this line: tax falls on the margin alone. */
    var tradeIn by mutableStateOf("")
}

private fun num(s: String): Double = s.trim().toDoubleOrNull() ?: 0.0

private val Muted = Color(0xFF6B7280)
private val Ink = Color(0xFF1A1A1A)
private val Warn = Color(0xFFB26A00)
private val Bad = Color(0xFFC62828)
private val Good = Color(0xFF2E7D32)

@Composable
fun BillScreen(db: Db, userName: String, onSaved: () -> Unit) {
    // the outlet the counter is billing from, not simply the first row in the table
    val outlet = remember { com.swamendu.cckhata.data.Branches.active(db) }
    val outletCode = outlet?.code ?: "S01"
    val outletName = outlet?.name ?: "cc khata"
    val outletGstin = outlet?.gstin ?: ""
    val sellerState = outlet?.state?.takeIf { it.isNotBlank() } ?: "21"

    val drafts = remember { mutableStateListOf(DraftLine()) }
    var buyer by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var bgst by remember { mutableStateOf("") }
    var bpan by remember { mutableStateOf("") }
    var form97 by remember { mutableStateOf(false) }
    var addr1 by remember { mutableStateOf("") }
    var addr2 by remember { mutableStateOf("") }
    var landmark by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var typedState by remember { mutableStateOf("") }
    var billDisc by remember { mutableStateOf("0") }
    var exchange by remember { mutableStateOf("0") }
    var cash by remember { mutableStateOf("") }
    var upi by remember { mutableStateOf("") }
    var card by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var scanPath by remember { mutableStateOf("") }
    var printedPath by remember { mutableStateOf("") }
    var quotation by remember { mutableStateOf(false) }
    var finOn by remember { mutableStateOf(false) }
    var finLender by remember { mutableStateOf("") }
    var finMonths by remember { mutableStateOf("") }
    var finEmi by remember { mutableStateOf("") }
    var finDisb by remember { mutableStateOf("") }
    var finLoanId by remember { mutableStateOf("") }

    // the pincode proposes the State; the GSTIN outranks it, and two States under one prefix
    // propose nothing rather than a guess
    val pos = remember(pin, bgst, typedState, sellerState) {
        resolvePlaceOfSupply(pin, bgst, typedState, sellerState, Pincodes)
    }

    fun buildBill(): NewBill = NewBill(
        quote = quotation,
        salesman = userName,
        buyerName = buyer, buyerPhone = phone, buyerGst = bgst,
        buyerPan = bpan, form97 = form97,
        buyerState = pos.state,
        buyerAddr1 = addr1, buyerAddr2 = addr2, buyerLandmark = landmark, buyerPin = pin,
        lines = drafts.map {
            NewBillLine(
                model = it.model, qty = num(it.qty), rate = num(it.rate),
                discount = num(it.disc), gstRate = num(it.gst), cost = num(it.cost),
                serial = it.serial, brand = it.brand, marginCost = num(it.tradeIn)
            )
        },
        finance = if (finOn) listOf("FINANCE", finLender.trim(), finMonths.trim(),
            (finEmi.toDoubleOrNull() ?: 0.0).toString(), finDisb.trim(), finLoanId.trim()).joinToString("|") else "",
        billDiscount = num(billDisc), exchange = num(exchange),
        cash = num(cash), upi = num(upi), card = num(card)
    )

    val bill = buildBill()
    val t = Billing.totalsFor(bill, sellerState)

    Column(Modifier.fillMaxSize()) {

        // ---- the part that scrolls
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(20.dp)) {
            Text(if (quotation) "New quotation" else "New bill",
                fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Ink)
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                androidx.compose.material3.Switch(checked = quotation, onCheckedChange = { quotation = it },
                    modifier = Modifier.semantics { contentDescription = "This bill is a quotation, not a sale" })
                Spacer(Modifier.width(8.dp))
                Text(if (quotation) "Quotation - not a sale. It is numbered and printed, but never counted, and the goods stay on the shelf."
                     else "Quotation",
                    fontSize = 14.sp, color = if (quotation) Warn else Muted)
            }
            Text("$outletName  ·  $outletGstin", fontSize = 14.sp, color = Muted)
            Spacer(Modifier.height(12.dp))

            // "the gun is listening" - the one thing a scanner never tells you by itself
            Box(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                Box(Modifier.background(ScanTint, androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
                    .border(1.5.dp, ScanTeal, androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
                    .padding(horizontal = 12.dp, vertical = 5.dp)) {
                    Text("SCAN READY  ·  type or scan the IMEI in a line, then Enter",
                        fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = ScanTeal)
                }
            }
            ShopCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text("Buyer", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(scanPath, { scanPath = it }, label = { Text("Picture of the label") },
                            singleLine = true, modifier = Modifier.weight(1.4f).testTag("scanPath"))
                        OutlinedButton(onClick = {
                            try {
                                val f = java.io.File(scanPath.trim())
                                if (!f.isFile) message = "There is no picture at " + f.absolutePath
                                else {
                                    val code = Barcode.decodeFile(f)
                                    if (code.isNullOrBlank()) message = "No code could be read in that picture"
                                    else {
                                        val c = Barcode.clean(code)
                                        drafts[0].serial = c
                                        val unit = com.swamendu.cckhata.data.Stock.units(db)
                                            .firstOrNull { u -> u.serial.equals(c, true) }
                                        if (unit != null) {
                                            drafts[0].model = unit.model
                                            drafts[0].cost = (unit.costPaise / 100.0).toString()
                                        }
                                        message = "Read " + c
                                    }
                                }
                            } catch (e: Exception) { message = "Could not read it: " + (e.message ?: e.toString()) }
                        }, modifier = Modifier.testTag("scanRead")) { Text("Scan", fontSize = 14.sp) }
                        OutlinedTextField(buyer, { buyer = it }, label = { Text("Name") },
                            singleLine = true, modifier = Modifier.weight(2f).testTag("billBuyer"))
                        OutlinedTextField(phone, { phone = it }, label = { Text("Phone") },
                            singleLine = true, modifier = Modifier.weight(1.2f).testTag("billPhone"))
                        OutlinedTextField(bgst, { bgst = it }, label = { Text("GSTIN") },
                            singleLine = true, modifier = Modifier.weight(1.6f))
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        OutlinedTextField(bpan, { bpan = it.uppercase() },
                            label = { Text("Buyer PAN (over \u20B92,00,000)") },
                            singleLine = true, modifier = Modifier.width(280.dp))
                        Spacer(Modifier.width(12.dp))
                        androidx.compose.material3.Checkbox(checked = form97, onCheckedChange = { form97 = it },
                            modifier = Modifier.semantics { contentDescription = "Print on Form 97" })
                        Text("Form 97 - buyer has no PAN", fontSize = 14.sp, color = Muted)
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            ShopCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text("Delivery address", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(addr1, { addr1 = it }, label = { Text("Address line 1") },
                            singleLine = true, modifier = Modifier.weight(2f))
                        OutlinedTextField(addr2, { addr2 = it }, label = { Text("Address line 2") },
                            singleLine = true, modifier = Modifier.weight(2f))
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(landmark, { landmark = it }, label = { Text("Landmark") },
                            singleLine = true, modifier = Modifier.weight(2f))
                        OutlinedTextField(pin, { pin = it.filter { c -> c.isDigit() }.take(6) },
                            label = { Text("Pincode") }, singleLine = true, modifier = Modifier.width(140.dp))
                        OutlinedTextField(typedState, { typedState = it },
                            label = { Text("State (if pincode unknown)") },
                            singleLine = true, modifier = Modifier.weight(1.2f))
                    }
                    Spacer(Modifier.height(6.dp))
                    val resolved = if (pos.state.isBlank()) "two States share this pincode - type the State"
                    else stateName(pos.state) + (if (pos.district.isBlank()) "" else "  ·  " + pos.district)
                    Text(
                        resolved + "   (" + pos.source + ")",
                        fontSize = 14.sp,
                        color = when (pos.source) {
                            "ambiguous" -> Bad
                            "assumed" -> Warn
                            else -> Good
                        }
                    )
                    Text("The delivery State decides the tax: the same State is CGST+SGST, another is IGST.",
                        fontSize = 14.sp, color = Muted)
                }
            }

            Spacer(Modifier.height(10.dp))
            ShopCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text("Items", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    drafts.forEachIndexed { i, d ->
                        // the labels repeat on every row: a second item used to be unlabelled boxes
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Model", fontSize = 14.sp, color = Muted, modifier = Modifier.weight(1.4f))
                            Text("Brand", fontSize = 14.sp, color = Muted, modifier = Modifier.width(90.dp))
                            Text("Serial / IMEI", fontSize = 14.sp, color = Muted, modifier = Modifier.weight(1.4f))
                            Text("Qty", fontSize = 14.sp, color = Muted, modifier = Modifier.width(60.dp))
                            Text("Rate", fontSize = 14.sp, color = Muted, modifier = Modifier.width(90.dp))
                            Text("Disc", fontSize = 14.sp, color = Muted, modifier = Modifier.width(60.dp))
                            Text("GST", fontSize = 14.sp, color = Muted, modifier = Modifier.width(60.dp))
                            Text("Cost", fontSize = 14.sp, color = Muted, modifier = Modifier.width(90.dp))
                            Spacer(Modifier.width(48.dp))
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            OutlinedTextField(d.model, {
                                d.model = it
                                // a model with a price list entry prices itself
                                if (d.rate.isBlank()) {
                                    com.swamendu.cckhata.data.PriceList.sellingPrice(db, it)
                                        ?.let { p -> d.rate = (p.value / 100.0).toString() }
                                }
                            }, singleLine = true, modifier = Modifier.weight(1.4f).testTag("model" + i))
                            OutlinedTextField(d.brand, { d.brand = it }, singleLine = true,
                                modifier = Modifier.width(90.dp).testTag("brand" + i))
                            OutlinedTextField(d.serial, {
                                d.serial = it
                                // fill model and cost from the unit that was actually received
                                val unit = Stock.units(db).firstOrNull { u -> u.serial.equals(it.trim(), true) }
                                if (unit != null) {
                                    if (d.model.isBlank()) d.model = unit.model
                                    if (d.cost.isBlank()) d.cost = (unit.costPaise / 100.0).toString()
                                    if (d.rate.isBlank()) {
                                        com.swamendu.cckhata.data.PriceList.sellingPrice(db, unit.model)
                                            ?.let { p -> d.rate = (p.value / 100.0).toString() }
                                    }
                                }
                            }, singleLine = true,
                                // the armed field is teal, never green: green is the brand and a
                                // confirmation, and "the gun lands here" must be neither
                                colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = ScanTeal,
                                    focusedLabelColor = ScanTeal,
                                    cursorColor = ScanTeal
                                ),
                                modifier = Modifier.weight(1.4f).testTag("serial" + i)
                                    .onFocusChanged { f -> ScanGuard.fieldHasFocus = f.isFocused }
                                    .onPreviewKeyEvent { e ->
                                        // a USB scanner is a keyboard: it types the code, then Enter
                                        if (e.key == androidx.compose.ui.input.key.Key.Enter &&
                                            e.type == androidx.compose.ui.input.key.KeyEventType.KeyDown) {
                                            val others = drafts.filterIndexed { j, _ -> j != i }.map { it.serial }
                                            when (val scan = Barcode.resolve(db, d.serial, others)) {
                                                is Barcode.Scan.Found -> {
                                                    d.serial = scan.serial
                                                    d.model = scan.model
                                                    d.cost = (scan.costPaise / 100.0).toString()
                                                    message = Barcode.say(scan)
                                                }
                                                else -> message = Barcode.say(scan)
                                            }
                                            true
                                        } else false
                                    })
                            OutlinedTextField(d.qty, { d.qty = it }, singleLine = true,
                                modifier = Modifier.width(60.dp).testTag("qty" + i))
                            OutlinedTextField(d.rate, { d.rate = it }, singleLine = true,
                                modifier = Modifier.width(90.dp).testTag("rate" + i))
                            OutlinedTextField(d.disc, { d.disc = it }, singleLine = true, modifier = Modifier.width(60.dp))
                            OutlinedTextField(d.gst, { d.gst = it }, singleLine = true, modifier = Modifier.width(60.dp))
                            OutlinedTextField(d.cost, { d.cost = it }, singleLine = true, modifier = Modifier.width(90.dp))
                            // a phone taken in trade: the tax falls on the margin alone
                            OutlinedTextField(d.tradeIn, { d.tradeIn = it },
                                placeholder = { Text("Trade-in", fontSize = 14.sp) },
                                singleLine = true, modifier = Modifier.width(95.dp))
                            OutlinedButton(onClick = { if (drafts.size > 1) drafts.removeAt(i) },
                                modifier = Modifier.width(48.dp).height(56.dp)) { Text("x") }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(onClick = { drafts.add(DraftLine()) }) { Text("Add item") }
                }
            }

            // Rule 32(5) shows itself here rather than silently changing the bill. A used handset
            // bought for 6,000 and sold for 8,000 carries GST on the 2,000 margin, not on the 8,000.
            // The shop sees both figures before it saves; nothing is posted differently yet.
            run {
                val shelf = com.swamendu.cckhata.data.Stock.units(db)
                val used = drafts.filter { it.serial.isNotBlank() }.mapNotNull { d ->
                    val u = shelf.firstOrNull { it.serial.equals(d.serial.trim(), true) }
                    if (u != null && com.swamendu.cckhata.domain.Rule32.isSecondHand(u.cls)) u to d else null
                }
                if (used.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    ShopCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Text("Second-hand: GST on the margin (Rule 32(5))",
                                fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            used.forEach { (u, d) ->
                                val sale = Math.round((d.rate.toDoubleOrNull() ?: 0.0) * 100)
                                val cost = u.costPaise
                                val marginTax = com.swamendu.cckhata.domain.Rule32.taxPaise(sale, cost)
                                val fullTax = com.swamendu.cckhata.domain.Rule32.taxPaise(sale, 0L)
                                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                                    Text(u.model + "  " + u.serial, fontSize = 14.sp, modifier = Modifier.weight(1f))
                                    Text("margin " + inr((sale - cost).coerceAtLeast(0L) / 100.0) + "  ·  " +
                                         "GST " + inr(marginTax / 100.0) + " instead of " + inr(fullTax / 100.0),
                                        fontSize = 14.sp, color = Muted)
                                }
                            }
                            Text("A handset sold at or below what you paid carries no GST at all.",
                                fontSize = 14.sp, color = Muted)
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            ShopCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text("Discounts and payment", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(billDisc, { billDisc = it }, label = { Text("Bill discount") },
                            singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(exchange, { exchange = it }, label = { Text("Exchange") },
                            singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(cash, { cash = it }, label = { Text("Cash") },
                            singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(upi, { upi = it }, label = { Text("UPI") },
                            singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(card, { card = it }, label = { Text("Card") },
                            singleLine = true, modifier = Modifier.weight(1f))
                    }
                    if (message.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(message, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                            color = if (message.startsWith("Could not")) Bad else Good)
                    }
                    if (printedPath.isNotBlank()) {
                        Text("Printed file: " + printedPath, fontSize = 14.sp, color = Muted)
                    }
                }
            }
        }

        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    androidx.compose.material3.Switch(checked = finOn, onCheckedChange = { finOn = it },
                        modifier = Modifier.semantics { contentDescription = "This bill is financed by a lender" })
                    Spacer(Modifier.width(8.dp))
                    Text("Finance - a lender pays part of this bill", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
                if (finOn) {
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(finLender, { finLender = it }, label = { Text("Lender") },
                            singleLine = true, modifier = Modifier.weight(1.4f))
                        OutlinedTextField(finMonths, { finMonths = it }, label = { Text("Months") },
                            singleLine = true, modifier = Modifier.width(110.dp))
                        OutlinedTextField(finEmi, { finEmi = it }, label = { Text("EMI") },
                            singleLine = true, modifier = Modifier.width(120.dp))
                        OutlinedTextField(finDisb, { finDisb = it }, label = { Text("Disbursed") },
                            singleLine = true, modifier = Modifier.width(130.dp))
                        OutlinedTextField(finLoanId, { finLoanId = it }, label = { Text("Loan / App ID") },
                            singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Text("The lender, the tenure, the EMI and the disbursement are printed on the invoice.",
                        fontSize = 14.sp, color = Muted)
                }
            }
        }

        // ---- the part that never scrolls away
        Box(Modifier.fillMaxWidth().background(Color(0xFFEFF3EF))) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("Taxable  " + t.taxable.format(), fontSize = 14.sp, color = Muted)
                    Text(
                        if (t.interState) "IGST  " + t.igst.format()
                        else "CGST  " + t.cgst.format() + "    SGST  " + t.sgst.format(),
                        fontSize = 14.sp, color = Muted
                    )
                }
                Column {
                    Text("TOTAL", fontSize = 14.sp, color = Muted)
                    Text(t.grand.format(), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Ink)
                }
                Column {
                    Text("BALANCE", fontSize = 14.sp, color = Muted)
                    Text(t.balance.format(), fontSize = 16.sp, fontWeight = FontWeight.Bold,
                        color = if (t.balance.value != 0L) Warn else Good)
                }
                Button(
                    onClick = {
                        try {
                            val cfg = Printer.load(db)
                            val saved = Billing.saveBill(db, outletCode, bill)
                            val receipt = Receipts.of(saved.inv, Billing.today(), outletName, outletGstin, bill, saved.totals)
                            if (cfg.mode == PrinterMode.HTML) {
                                val html = Printing.billHtml(saved.inv, Billing.today(), outletName,
                                    outletGstin, bill, saved.totals)
                                printedPath = Printing.open(html, saved.inv).absolutePath
                                message = "Saved " + saved.inv + "  ·  print dialog opened"
                            } else {
                                message = "Saved " + saved.inv + "  ·  " +
                                    Printer.send(com.swamendu.cckhata.domain.EscPos.receipt(receipt, cfg.width), cfg, saved.inv)
                                printedPath = ""
                            }
                            drafts.clear(); drafts.add(DraftLine())
                            buyer = ""; phone = ""; bgst = ""; addr1 = ""; addr2 = ""
                            landmark = ""; pin = ""; typedState = ""
                            billDisc = "0"; exchange = "0"; cash = ""; upi = ""; card = ""
                            onSaved()
                        } catch (e: Exception) {
                            message = "Could not save: " + (e.message ?: e.toString())
                            // the shop sees a sentence; the trail keeps the detail for whoever reads it later
                            com.swamendu.cckhata.data.Diag.note("bill",
                                "save failed for " + buyer.ifBlank { "(no name)" } + ": " + (e.message ?: e.toString()))
                        }
                    },
                    modifier = Modifier.height(52.dp).testTag("saveBill")
                ) { Text("Save and print") }
            }
        }
    }
}
