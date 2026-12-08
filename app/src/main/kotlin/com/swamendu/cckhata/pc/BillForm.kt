package com.swamendu.cckhata.pc

import androidx.compose.foundation.background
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
import com.swamendu.cckhata.domain.Paise

class DraftLine {
    var model by mutableStateOf("")
    var brand by mutableStateOf("")
    var serial by mutableStateOf("")
    var qty by mutableStateOf("1")
    var rate by mutableStateOf("")
    var disc by mutableStateOf("0")
    var gst by mutableStateOf("18")
    var cost by mutableStateOf("")
}

private fun num(s: String): Double = s.trim().toDoubleOrNull() ?: 0.0

@Composable
fun BillScreen(db: Db, userName: String, onSaved: () -> Unit) {
    val outlet = remember { db.query("SELECT code, name, gstin, state FROM branches ORDER BY code").firstOrNull() }
    val outletCode = outlet?.get("code") as? String ?: "S01"
    val outletName = outlet?.get("name") as? String ?: "cc khata"
    val outletGstin = outlet?.get("gstin") as? String ?: ""
    val sellerState = outlet?.get("state") as? String ?: "21"

    val drafts = remember { mutableStateListOf(DraftLine()) }
    var buyer by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var bgst by remember { mutableStateOf("") }
    var bstate by remember { mutableStateOf("") }
    var billDisc by remember { mutableStateOf("0") }
    var exchange by remember { mutableStateOf("0") }
    var cash by remember { mutableStateOf("") }
    var upi by remember { mutableStateOf("") }
    var card by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var printedPath by remember { mutableStateOf("") }

    fun buildBill(): NewBill = NewBill(
        salesman = userName,
        buyerName = buyer, buyerPhone = phone, buyerGst = bgst, buyerState = bstate,
        lines = drafts.map {
            NewBillLine(
                model = it.model, qty = num(it.qty), rate = num(it.rate),
                discount = num(it.disc), gstRate = num(it.gst), cost = num(it.cost),
                serial = it.serial, brand = it.brand
            )
        },
        billDiscount = num(billDisc), exchange = num(exchange),
        cash = num(cash), upi = num(upi), card = num(card)
    )

    val bill = buildBill()
    val t = Billing.totalsFor(bill, sellerState)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Text("New bill", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color(0xFF1A1A1A))
        Text("$outletName  ·  $outletGstin", fontSize = 11.sp, color = Color(0xFF6B7280))
        Spacer(Modifier.height(12.dp))

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("Buyer", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(buyer, { buyer = it }, label = { Text("Name") },
                        singleLine = true, modifier = Modifier.weight(2f))
                    OutlinedTextField(phone, { phone = it }, label = { Text("Phone") },
                        singleLine = true, modifier = Modifier.weight(1.2f))
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(bgst, { bgst = it }, label = { Text("GSTIN") },
                        singleLine = true, modifier = Modifier.weight(1.6f))
                    OutlinedTextField(bstate, { bstate = it }, label = { Text("Delivery state code") },
                        singleLine = true, modifier = Modifier.weight(1f))
                }
                Text("Delivery state decides IGST: leave it blank for a sale inside the shop's own state.",
                    fontSize = 10.sp, color = Color(0xFF6B7280))
                Text("A serialised item must carry the IMEI that was received into stock, or the bill is refused.",
                    fontSize = 10.sp, color = Color(0xFFB26A00))
            }
        }

        Spacer(Modifier.height(12.dp))
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("Items", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth()) {
                    Text("Model", fontSize = 10.sp, color = Color(0xFF6B7280), modifier = Modifier.weight(1.4f))
                    Text("Brand", fontSize = 10.sp, color = Color(0xFF6B7280), modifier = Modifier.width(90.dp))
                    Text("Serial / IMEI", fontSize = 10.sp, color = Color(0xFF6B7280), modifier = Modifier.weight(1.4f))
                    Text("Qty", fontSize = 10.sp, color = Color(0xFF6B7280), modifier = Modifier.width(60.dp))
                    Text("Rate", fontSize = 10.sp, color = Color(0xFF6B7280), modifier = Modifier.width(100.dp))
                    Text("Disc %", fontSize = 10.sp, color = Color(0xFF6B7280), modifier = Modifier.width(70.dp))
                    Text("GST %", fontSize = 10.sp, color = Color(0xFF6B7280), modifier = Modifier.width(70.dp))
                    Text("Cost", fontSize = 10.sp, color = Color(0xFF6B7280), modifier = Modifier.width(100.dp))
                }
                drafts.forEachIndexed { i, d ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        OutlinedTextField(d.model, { d.model = it }, singleLine = true, modifier = Modifier.weight(1.4f))
                        OutlinedTextField(d.brand, { d.brand = it }, singleLine = true, modifier = Modifier.width(90.dp))
                        OutlinedTextField(d.serial, { d.serial = it }, singleLine = true, modifier = Modifier.weight(1.4f))
                        OutlinedTextField(d.qty, { d.qty = it }, singleLine = true, modifier = Modifier.width(60.dp))
                        OutlinedTextField(d.rate, { d.rate = it }, singleLine = true, modifier = Modifier.width(90.dp))
                        OutlinedTextField(d.disc, { d.disc = it }, singleLine = true, modifier = Modifier.width(60.dp))
                        OutlinedTextField(d.gst, { d.gst = it }, singleLine = true, modifier = Modifier.width(60.dp))
                        OutlinedTextField(d.cost, { d.cost = it }, singleLine = true, modifier = Modifier.width(90.dp))
                        OutlinedButton(onClick = { if (drafts.size > 1) drafts.removeAt(i) }) { Text("x") }
                    }
                }
                Spacer(Modifier.height(6.dp))
                OutlinedButton(onClick = { drafts.add(DraftLine()) }) { Text("Add item") }
            }
        }

        Spacer(Modifier.height(12.dp))
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("Discounts and payment", fontSize = 11.sp, fontWeight = FontWeight.Bold)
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
            }
        }

        Spacer(Modifier.height(12.dp))
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Tot("Taxable", t.taxable)
                if (t.interState) Tot("IGST", t.igst) else { Tot("CGST", t.cgst); Tot("SGST", t.sgst) }
                if (t.roundOff.value != 0L) Tot("Round off", t.roundOff)
                Tot("Total", t.grand, bold = true)
                Tot("Paid", t.paid)
                Tot("Balance", t.balance, bold = true)
                val guard = com.swamendu.cckhata.domain.cashGuardPaise(Paise.ZERO, Paise.of(num(cash)))
                if (guard.second > 0) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (guard.second == 2) "Section 186: this bill takes cash to or past \u20B92,00,000"
                        else "Section 186: cash is close to the \u20B92,00,000 limit",
                        fontSize = 11.sp,
                        color = if (guard.second == 2) Color(0xFFC62828) else Color(0xFFB26A00)
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = {
                try {
                    val cfg = Printer.load(db)
                    val saved = Billing.saveBill(db, outletCode, bill)
                    val receipt = Receipts.of(saved.inv, Billing.today(), outletName, outletGstin, bill, saved.totals)
                    if (cfg.mode == PrinterMode.HTML) {
                        val html = Printing.billHtml(saved.inv, Billing.today(), outletName, outletGstin, bill, saved.totals)
                        val f = Printing.open(html, saved.inv)
                        printedPath = f.absolutePath
                        message = "Saved " + saved.inv + "  ·  \u20B9" + saved.totals.grand.format() + "  ·  print dialog opened"
                    } else {
                        val bytes = com.swamendu.cckhata.domain.EscPos.receipt(receipt, cfg.width)
                        message = "Saved " + saved.inv + "  ·  " + Printer.send(bytes, cfg, saved.inv)
                        printedPath = ""
                    }
                    drafts.clear(); drafts.add(DraftLine())
                    buyer = ""; phone = ""; bgst = ""; bstate = ""
                    billDisc = "0"; exchange = "0"; cash = ""; upi = ""; card = ""
                    onSaved()
                } catch (e: Exception) {
                    message = "Could not save: " + (e.message ?: e.toString())
                }
            }) { Text("Save and print") }

        }
        if (message.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(message, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                color = if (message.startsWith("Could not")) Color(0xFFC62828) else Color(0xFF2E7D32))
        }
        if (printedPath.isNotBlank()) {
            Text("Printed file: " + printedPath, fontSize = 10.sp, color = Color(0xFF6B7280))
        }
    }
}

@Composable
private fun Tot(label: String, value: Paise, bold: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, fontSize = if (bold) 13.sp else 11.sp,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)
        Text(value.format(), fontSize = if (bold) 14.sp else 11.sp,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)
    }
}
