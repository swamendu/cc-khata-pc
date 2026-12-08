package com.swamendu.cckhata.pc

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.swamendu.cckhata.data.Db
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val ShopGreen = Color(0xFF2E7D32)
private val Ink = Color(0xFF1A1A1A)
private val Muted = Color(0xFF6B7280)
private val Rail = Color(0xFF101B14)
private val Page = Color(0xFFF6F8F6)

enum class Screen(val label: String) {
    Dashboard("Dashboard"), Bills("Bills"), Margin("Margin"), About("About")
}

fun inr(v: Double): String {
    val s = String.format(Locale.ENGLISH, "%,.0f", Math.abs(v))
    return (if (v < 0) "-" else "") + s
}

private fun dayStart(offset: Int = 0): Long {
    val c = Calendar.getInstance()
    c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0)
    c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
    c.add(Calendar.DAY_OF_MONTH, offset)
    return c.timeInMillis
}

@Composable
fun App(db: Db, dbPath: String) {
    var screen by remember { mutableStateOf(Screen.Dashboard) }
    var reload by remember { mutableStateOf(0) }
    MaterialTheme {
        Row(Modifier.fillMaxSize()) {
            Sidebar(screen) { screen = it }
            Box(Modifier.weight(1f).fillMaxHeight().background(Page)) {
                when (screen) {
                    Screen.Dashboard -> Dashboard(db, reload) { Repo.seedSample(db); reload++ }
                    Screen.Bills -> Bills(db, reload)
                    Screen.Margin -> MarginScreen(db, reload)
                    Screen.About -> About(dbPath)
                }
            }
        }
    }
}

@Composable
private fun Sidebar(current: Screen, onPick: (Screen) -> Unit) {
    Column(Modifier.width(210.dp).fillMaxHeight().background(Rail).padding(14.dp)) {
        Text("cc khata", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text("Windows till  " + APP_VERSION, color = Color(0xFF8FA396), fontSize = 10.sp)
        Spacer(Modifier.height(22.dp))
        Screen.entries.forEach { s ->
            val on = s == current
            Box(
                Modifier.fillMaxWidth().padding(vertical = 3.dp)
                    .background(if (on) ShopGreen else Color.Transparent)
                    .clickable { onPick(s) }
                    .padding(horizontal = 10.dp, vertical = 9.dp)
            ) {
                Text(s.label, color = Color.White, fontSize = 13.sp,
                    fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
            }
        }
    }
}

@Composable
private fun Tile(modifier: Modifier, label: String, value: String, colour: Color = Ink, note: String? = null) {
    Card(modifier) {
        Column(Modifier.padding(14.dp)) {
            Text(label.uppercase(), fontSize = 10.sp, color = Muted)
            Text(value, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = colour)
            if (note != null) Text(note, fontSize = 10.sp, color = Muted)
        }
    }
}

@Composable
private fun Dashboard(db: Db, reload: Int, onSeed: () -> Unit) {
    val t = remember(reload) { Repo.totals(db, dayStart(0), dayStart(1)) }
    val units = remember(reload) { Repo.stockUnits(db) }
    val bills = remember(reload) { Repo.recentBills(db, 40) }
    Column(Modifier.fillMaxSize().padding(20.dp)) {
        Text("Today", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Ink)
        Text(SimpleDateFormat("EEEE d MMMM yyyy", Locale.ENGLISH).format(Date()), fontSize = 12.sp, color = Muted)
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Tile(Modifier.weight(1f), "Sales", "\u20B9" + inr(t.sales))
            Tile(Modifier.weight(1f), "Gross margin", "\u20B9" + inr(t.gross), Color(0xFF1565C0),
                if (t.noCost > 0) t.noCost.toString() + " bill(s) with no cost" else null)
            Tile(Modifier.weight(1f), "Bills", t.bills.toString())
            Tile(Modifier.weight(1f), "Units in stock", units.toString())
        }
        Spacer(Modifier.height(18.dp))
        if (bills.isEmpty()) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp)) {
                    Text("No bills yet", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text("This is a fresh database. Load three sample bills to see the screens work, " +
                         "or restore a PenKhata backup.", fontSize = 11.sp, color = Muted)
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(onClick = onSeed) { Text("Load sample bills") }
                }
            }
        } else {
            Text("Recent bills", fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Spacer(Modifier.height(6.dp))
            BillTable(bills)
        }
    }
}

@Composable
private fun Bills(db: Db, reload: Int) {
    val bills = remember(reload) { Repo.recentBills(db) }
    Column(Modifier.fillMaxSize().padding(20.dp)) {
        Text("Bills", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Ink)
        Text(bills.size.toString() + " shown", fontSize = 11.sp, color = Muted)
        Spacer(Modifier.height(12.dp))
        BillTable(bills)
    }
}

@Composable
private fun BillTable(bills: List<BillRow>) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(6.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)) {
                Text("Invoice", fontSize = 10.sp, color = Muted, modifier = Modifier.width(150.dp))
                Text("Buyer", fontSize = 10.sp, color = Muted, modifier = Modifier.weight(1f))
                Text("Total", fontSize = 10.sp, color = Muted, modifier = Modifier.width(90.dp))
                Text("Margin", fontSize = 10.sp, color = Muted, modifier = Modifier.width(90.dp))
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFFE6EAE6)))
            LazyColumn(Modifier.fillMaxWidth().height(360.dp)) {
                items(bills) { b ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 7.dp)) {
                        Text(b.inv, fontSize = 12.sp, modifier = Modifier.width(150.dp))
                        Text(if (b.buyer.isBlank()) "Walk-in" else b.buyer, fontSize = 12.sp,
                            modifier = Modifier.weight(1f))
                        Text("\u20B9" + inr(b.total), fontSize = 12.sp, modifier = Modifier.width(90.dp))
                        Text("\u20B9" + inr(b.total - b.cogs), fontSize = 12.sp,
                            color = if (b.cogs <= 0.004) Color(0xFFB26A00) else ShopGreen,
                            modifier = Modifier.width(90.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun MarginScreen(db: Db, reload: Int) {
    val t = remember(reload) { Repo.totals(db, dayStart(0), dayStart(1)) }
    Column(Modifier.fillMaxSize().padding(20.dp)) {
        Text("Margin", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Ink)
        Text("Same formula as the Android app: sales - cost + scheme - dealer share - subsidy",
            fontSize = 11.sp, color = Muted)
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Tile(Modifier.weight(1f), "Sales", "\u20B9" + inr(t.sales))
            Tile(Modifier.weight(1f), "Cost of goods", "\u20B9" + inr(t.cogs))
            Tile(Modifier.weight(1f), "Gross margin", "\u20B9" + inr(t.gross), Color(0xFF1565C0))
            Tile(Modifier.weight(1f), "True margin", "\u20B9" + inr(t.gross),
                if (t.gross < 0) Color.Red else ShopGreen, "no schemes loaded yet")
        }
        Spacer(Modifier.height(16.dp))
        if (t.noCost > 0) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Text(t.noCost.toString() + " bill(s) this month carry no cost", fontWeight = FontWeight.Bold,
                        fontSize = 13.sp, color = Color(0xFFB26A00))
                    Text("Those bills report 100% margin. Enter the purchase cost before trusting this number.",
                        fontSize = 11.sp, color = Muted)
                }
            }
        }
    }
}

@Composable
private fun About(dbPath: String) {
    val outlets = remember { listOf<Pair<String, String>>() }
    Column(Modifier.fillMaxSize().padding(20.dp)) {
        Text("About", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Ink)
        Spacer(Modifier.height(12.dp))
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Line("Version", APP_VERSION)
                Line("Database", dbPath)
                Line("Build", "PP-1.0 Foundation - domain, data, shell")
                Line("Port", "Kotlin + Compose Multiplatform (desktop JVM)")
                Line("Outlets", outlets.size.toString())
            }
        }
        Spacer(Modifier.height(14.dp))
        Text("What is not ported yet", fontWeight = FontWeight.Bold, fontSize = 13.sp)
        Spacer(Modifier.height(6.dp))
        listOf(
            "Billing form and printed bill (PP-2.2)",
            "Thermal printer / ESC-POS output (PP-2.3)",
            "Backup and restore of .pkh files (PP-2.4)",
            "GRN, purchases, schemes, trade-ins, CRM screens (PP-3)",
            "Embedded server, pairing and Android sync (PP-4)",
            "Money to integer paise (PP-5.1)"
        ).forEach { Text("- " + it, fontSize = 11.sp, color = Muted) }
    }
}

@Composable
private fun Line(k: String, v: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(k, fontSize = 11.sp, color = Muted, modifier = Modifier.width(110.dp))
        Text(v, fontSize = 11.sp, color = Ink)
    }
}
