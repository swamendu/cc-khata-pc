package com.swamendu.cckhata.pc

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.focusable
import androidx.compose.foundation.clickable
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.swamendu.cckhata.data.Db
import com.swamendu.cckhata.data.UserRow
import com.swamendu.cckhata.data.Users
import com.swamendu.cckhata.domain.Role
import com.swamendu.cckhata.domain.can
import com.swamendu.cckhata.data.marginTotals
import com.swamendu.cckhata.domain.ageBucket
import com.swamendu.cckhata.domain.cashGuard
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Where the keyboard is, drawn as a ring.
 *
 * A counter is driven by Tab and by a barcode gun, and neither shows a mouse pointer. This draws a
 * 2 dp cobalt ring outside the control - outside, in `drawBehind`, so gaining focus never nudges
 * the layout by a pixel. It is deliberately not green: green means the brand and a confirmation,
 * and "you are here" must never be mistaken for either.
 */
/**
 * The four states every list can be in, drawn the same way everywhere.
 *
 * A shopkeeper who has just installed the app sees nothing but empty tables. An empty state has to
 * say two things - what is missing, and what to do next - and a filtered-to-nothing list is a
 * different state from a list that has never had anything in it.
 */
@Composable
private fun EmptyWell(fact: String, next: String, action: (() -> Unit)? = null, actionLabel: String = "") {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 18.dp, horizontal = 14.dp)
            .background(Color(0xFFF8FAF8), androidx.compose.foundation.shape.RoundedCornerShape(6.dp))
            .padding(16.dp),
        horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally
    ) {
        Text(fact, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Ink)
        Spacer(Modifier.height(3.dp))
        Text(next, fontSize = 14.sp, color = Muted)
        if (action != null && actionLabel.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            OutlinedButton(onClick = action) { Text(actionLabel, fontSize = 14.sp) }
        }
    }
}

/**
 * The one line a screen shows after an action - a failure in red, a confirmation in teal.
 *
 * Twenty-seven screens each wrote this by hand, in three slightly different colours. One composable
 * means a failure looks the same everywhere, and that a shopkeeper learns to recognise it.
 */
@Composable
private fun OutcomeLine(message: String, ok: Boolean) {
    if (message.isBlank()) return
    Spacer(Modifier.height(8.dp))
    if (ok) {
        Row(Modifier.fillMaxWidth()
            .background(Color(0xFFE6F5ED), androidx.compose.foundation.shape.RoundedCornerShape(6.dp))
            .border(1.dp, Color(0xFF3D9970), androidx.compose.foundation.shape.RoundedCornerShape(6.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(message, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Success)
        }
    } else {
        FailedWell("That did not work", message)
    }
}

/** Something went wrong, said in one line with what to do about it. */
@Composable
private fun FailedWell(what: String, why: String) {
    Row(Modifier.fillMaxWidth()
        .background(Color(0xFFFDECEC), androidx.compose.foundation.shape.RoundedCornerShape(6.dp))
        .border(1.dp, Color(0xFFE7B4B4), androidx.compose.foundation.shape.RoundedCornerShape(6.dp))
        .padding(12.dp)) {
        Column {
            Text(what, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFB41C1C))
            Text(why, fontSize = 14.sp, color = Color(0xFF8E1616))
        }
    }
}

/**
 * Every card in the app.
 *
 * White cards on a near-white page need one line to say where they end - without it, two cards that
 * sit close together read as one tall white block, and the shopkeeper cannot tell whether "Automatic
 * backups" is part of the box above it. A single hairline does that and nothing else.
 */
@Composable
internal fun ShopCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = modifier.border(1.dp, CardLine, androidx.compose.foundation.shape.RoundedCornerShape(12.dp)),
        content = content
    )
}

@Composable
private fun Modifier.ccFocusRing(): Modifier {
    var focused by remember { mutableStateOf(false) }
    return this
        .onFocusChanged { focused = it.isFocused }
        .focusable(true)
        .drawBehind {
            if (focused) {
                val gap = 2.dp.toPx()
                drawRoundRect(
                    color = Select,
                    topLeft = androidx.compose.ui.geometry.Offset(-gap, -gap),
                    size = androidx.compose.ui.geometry.Size(size.width + gap * 2, size.height + gap * 2),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx())
                )
            }
        }
}

/**
 * The shop's own colours, handed to Material 3.
 *
 * Left alone, Material 3 supplies its baseline purple - a colour nobody in this shop chose - for
 * every primary button, and a lavender wash for every card. Overriding the whole scheme means a
 * filled button is the shop's green, a warning is the shop's amber, and a failure is crimson.
 */
@Composable
private fun shopColors() = androidx.compose.material3.lightColorScheme(
    primary = ShopGreen,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE6F2E7),
    onPrimaryContainer = Color(0xFF0B3D14),
    secondary = Select,
    onSecondary = Color.White,
    secondaryContainer = SelectTint,
    onSecondaryContainer = Color(0xFF0A3D7A),
    tertiary = Success,
    onTertiary = Color.White,
    background = Page,
    onBackground = Ink,
    surface = Color.White,
    onSurface = Ink,
    surfaceVariant = Color(0xFFEFF3F0),
    onSurfaceVariant = Muted,
    error = Bad,
    onError = Color.White,
    errorContainer = Color(0xFFFDECEC),
    onErrorContainer = Color(0xFF8E1616),
    outline = Color(0xFF748078),
    outlineVariant = Color(0xFFC9D3C6),
    // Material 3 tints a Card through its own container tokens, not through `surface`. Left
    // alone they are lavender (#F7F2FA to #E6E0E9) - which is what made every card look pink
    // even after the buttons were fixed. These are the same near-white the page already uses.
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color(0xFFFBFCFB),
    surfaceContainerHigh = Color(0xFFF8FAF8),
    surfaceContainerHighest = Color(0xFFF4F6F4),
    surfaceTint = Color.Transparent
)

/** Paise as a shop reads them: rupees with two decimals and a thousands separator. */
private fun rupees(paise: Long): String =
    String.format(java.util.Locale.ENGLISH, "%,.2f", paise / 100.0)

// Four jobs, four owners. One colour never does two jobs, so a shopkeeper can trust what he sees.
/** The brand, and the single filled action on a screen. 7.87:1 on white. */
private val ShopGreen = Color(0xFF1B5E20)
/** A confirmation only - "The book balances", "Up to date". Never a button. 6.32:1. */
private val Success = Color(0xFF0D6540)
/** The armed barcode target. 5.99:1 on its tint, and unmistakable from brand, selection and warning. */
internal val ScanTeal = Color(0xFF006666)
internal val ScanTint = Color(0xFFE0F5F4)
/** Selection: the chosen outlet, the chosen row, a link. Zero green. 6.20:1 on its tint. */
private val Select = Color(0xFF1152A8)
private val SelectTint = Color(0xFFDCEBFC)
private val Ink = Color(0xFF1A1A1A)
/** Secondary text, darkened from #6B7280 which failed AA on white at 3.73:1. Now 6.76:1. */
private val Muted = Color(0xFF47544C)
private val Rail = Color(0xFFE8EEEA)
private val Page = Color(0xFFF6F8F6)
/** The one hairline that separates a card from the page. */
private val CardLine = Color(0xFFE2E8E2)
/** Warning, darkened from #B26A00 which failed AA everywhere (3.97:1). Now 6.40:1. */
private val Warn = Color(0xFF854D00)
private val Bad = Color(0xFFC62828)
private val Blue = Color(0xFF1565C0)

enum class Screen(val label: String) {
    Bill("New bill"), Dashboard("Dashboard"), Bills("Bills"), Report("Sales report"),
    Reports("Reports"), Ledger("Ledger"),
    Margin("Margin"),
    Gst("GSTR-1"), Stock("Stock"), Serial("Serial lookup"), Grn("Receive"),
    Purchases("Purchases"), Master("Catalogue"),
    Schemes("Schemes"), PriceList("Price list"), Finance("Finance"), TradeIn("Trade-in"),
    Audit("Audit"), Customers("Customers"), Backup("Backup"),
    Server("Hub"), Users("People"), Settings("Printer"), Shop("Settings"),
    Developer("Diagnostics"), About("About")
}

fun inr(v: Double): String =
    (if (v < 0) "-" else "") + String.format(Locale.ENGLISH, "%,.0f", Math.abs(v))

private fun dayStart(offset: Int = 0): Long {
    val c = Calendar.getInstance()
    c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0)
    c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
    c.add(Calendar.DAY_OF_MONTH, offset)
    return c.timeInMillis
}

/** The restore in flight, if any: one shop, one restore, one bar. */
val restoreProgress = com.swamendu.cckhata.data.RestoreProgress()

/** Drawn over everything while a restore runs, so the shop can see it is working, not frozen. */
@Composable
fun RestoreOverlay() {
    var snap by remember { mutableStateOf(restoreProgress.state) }
    LaunchedEffect(Unit) {
        while (true) {
            snap = restoreProgress.state
            kotlinx.coroutines.delay(120)
        }
    }
    val st = snap
    if (!st.running) return
    Box(Modifier.fillMaxSize().background(Color(0xCC000000)), contentAlignment = androidx.compose.ui.Alignment.Center) {
        ShopCard(Modifier.fillMaxWidth(0.8f)) {
            Column(Modifier.padding(18.dp)) {
                Text("Restoring", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text(st.step, fontSize = 14.sp, color = Muted)
                Spacer(Modifier.height(12.dp))
                androidx.compose.material3.LinearProgressIndicator(
                    progress = { st.fraction },
                    modifier = Modifier.fillMaxWidth().testTag("restoreBar"))
                Spacer(Modifier.height(8.dp))
                Text((st.fraction * 100).toInt().toString() + "%  ·  do not close the window",
                    fontSize = 14.sp, color = Muted)
            }
        }
    }
}

@Composable
fun App(db: Db, dbPath: String, user: UserRow, onLogout: () -> Unit, initialScreen: Screen = Screen.Dashboard) {
    var screen by remember { mutableStateOf(initialScreen) }
    var reload by remember { mutableStateOf(0) }
    // the copy the shop never has to remember: made at launch, off the drawing thread, once
    var backupSaid by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        val said = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            com.swamendu.cckhata.data.StartupBackup.runOnce(db, java.io.File(dbPath).absoluteFile.parentFile
                ?: java.io.File("."))
        }
        if (!said.isNullOrBlank()) { backupSaid = said; reload++ }
    }
    val backupRoot = remember { java.io.File(dbPath).absoluteFile.parentFile ?: java.io.File(".") }
    MaterialTheme(colorScheme = shopColors()) {
        // Every digit in the app is tabular, so 1,111.00 and 9,999.00 occupy the same width and a
        // money column lines up on its decimal point without a single call site being changed.
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalTextStyle provides
                androidx.compose.material3.LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
        ) {
        Row(Modifier.fillMaxSize()) {
            Sidebar(screen, user, onLogout) { screen = it }
            Box(Modifier.weight(1f).fillMaxHeight().background(Page)) {
                RestoreOverlay()
                when (screen) {
                    Screen.Bill -> BillScreen(db, user.name) { reload++ }
                    Screen.Dashboard -> Dashboard(db, reload, backupRoot) { Repo.seedSample(db); reload++ }
                    Screen.Bills -> Bills(db, reload)
                    Screen.Report -> ReportScreen(db, reload)
                    Screen.Reports -> ReportsScreen(db, reload) { reload++ }
                    Screen.Ledger -> LedgerScreen(db, reload) { reload++ }
                    Screen.Margin -> MarginScreen(db, reload)
                    Screen.Gst -> GstScreen(db, reload) { reload++ }
                    Screen.Customers -> CustomersScreen(db, reload)
                    Screen.Stock -> StockScreen(db, reload, { reload++ }, user.name)
                    Screen.Serial -> SerialScreen(db, reload)
                    Screen.Grn -> GrnScreen(db, reload) { reload++ }
                    Screen.Purchases -> PurchasesScreen(db, reload) { reload++ }
                    Screen.Master -> MasterScreen(db, reload) { reload++ }
                    Screen.Schemes -> SchemesScreen(db, reload) { reload++ }
                    Screen.PriceList -> PriceListScreen(db, reload) { reload++ }
                    Screen.Finance -> FinanceScreen(db, reload) { reload++ }
                    Screen.TradeIn -> TradeInScreen(db, reload) { reload++ }
                    Screen.Audit -> AuditScreen(db, reload) { reload++ }
                    Screen.Backup -> BackupScreen(db)
                    Screen.Server -> ServerScreen(db)
                    Screen.Users -> UsersScreen(db, reload, user) { reload++ }
                    Screen.Settings -> SettingsScreen(db)
                    Screen.Shop -> ShopSettingsScreen(db, reload, user.name) { reload++ }
                    Screen.Developer -> DeveloperScreen(db, reload, user.name, dbPath) { reload++ }
                    Screen.About -> About(db, dbPath)
                }
            }
        }
        }
    }
}

@Composable
private fun Sidebar(current: Screen, user: UserRow, onLogout: () -> Unit, onPick: (Screen) -> Unit) {
    // A near-black rail beside a near-white page forces the eye to re-adapt every time it crosses,
    // all day. The rail is now the same family as the page, one step darker.
    //
    // The rail needs about 771 dp and a 1366x768 counter gives 688, so the destinations sit in their
    // own scrolling column and Sign out stays pinned below it. Before this the last few fell off the
    // bottom of the window with no scrollbar and no way to reach them.
    val railScroll = rememberScrollState()
    Column(Modifier.width(210.dp).fillMaxHeight().background(Rail).padding(horizontal = 12.dp, vertical = 10.dp)) {
        Text("cc khata", color = Ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text("Windows till  " + APP_VERSION, color = Muted, fontSize = 14.sp)
        Spacer(Modifier.height(6.dp))
        Text(user.name, color = Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Text(user.role.label, color = Muted, fontSize = 14.sp)
        Spacer(Modifier.height(8.dp))
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(railScroll)) {
        Screen.entries.forEach { s ->
            val on = s == current
            Box(
                // height(IntrinsicSize.Min) is what keeps the selection to the row it belongs to.
                // Without it the rail's fillMaxHeight passes a "fill everything below me" constraint
                // down, and the blue bar - and the pale blue tint - ran to the bottom of the window.
                Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(vertical = 1.dp)
                    .ccFocusRing()
                    .background(if (on) SelectTint else Color.Transparent)
                    .clickable { onPick(s) }
                    .padding(horizontal = 8.dp, vertical = 5.dp)
            ) {
                if (on) Box(Modifier.width(3.dp).fillMaxHeight().background(Select))
                Text(s.label, color = if (on) Select else Ink, fontSize = 14.sp,
                    fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
            }
        }
        }
        Box(Modifier.fillMaxWidth().clickable { onLogout() }.padding(vertical = 8.dp)) {
            Text("Sign out", color = Muted, fontSize = 14.sp)
        }
    }
}

@Composable
private fun Tile(modifier: Modifier, label: String, value: String, colour: Color = Ink, note: String? = null) {
    Card(modifier) {
        Column(Modifier.padding(14.dp)) {
            Text(label.uppercase(), fontSize = 14.sp, color = Muted)
            Text(value, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = colour)
            if (note != null) Text(note, fontSize = 14.sp, color = Muted)
        }
    }
}

@Composable
private fun Heading(title: String, sub: String) {
    Text(title, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Ink)
    Text(sub, fontSize = 14.sp, color = Muted)
}

@Composable
private fun Dashboard(db: Db, reload: Int, root: java.io.File, onSeed: () -> Unit) {
    var nudged by remember { mutableStateOf(0) }
    val t = remember(reload) { Repo.totals(db, dayStart(0), dayStart(1)) }
    val units = remember(reload) { Repo.stockUnits(db) }
    val cash = remember(reload) { cashInRange(db, dayStart(0), dayStart(1)) }
    val guard = cashGuard(0.0, cash)
    val bills = remember(reload) { Repo.recentBills(db, 40) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Heading("Today", SimpleDateFormat("EEEE d MMMM yyyy", Locale.ENGLISH).format(Date()))
        Spacer(Modifier.height(6.dp))
        Text(com.swamendu.cckhata.data.StartupBackup.lastLine(db, root),
            fontSize = 14.sp,
            color = if (com.swamendu.cckhata.data.StartupBackup.isStale(db)) Warn else Muted,
            modifier = Modifier.testTag("lastCopy"))
        if (remember(nudged, reload) { com.swamendu.cckhata.data.OffDevice.isDue(db) }) {
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(com.swamendu.cckhata.data.OffDevice.line(db), fontSize = 14.sp,
                    color = Warn, modifier = Modifier.weight(1f).testTag("offDevice"))
                OutlinedButton(onClick = { com.swamendu.cckhata.data.OffDevice.snooze(db); nudged++ },
                    modifier = Modifier.testTag("offDeviceLater")) { Text("Later", fontSize = 14.sp) }
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Tile(Modifier.weight(1f), "Sales", "\u20B9" + inr(t.sales))
            Tile(Modifier.weight(1f), "Gross margin", "\u20B9" + inr(t.gross), Blue,
                if (t.noCost > 0) t.noCost.toString() + " bill(s) with no cost" else null)
            Tile(Modifier.weight(1f), "Bills", t.bills.toString())
            Tile(Modifier.weight(1f), "Units in stock", units.toString())
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Tile(
                Modifier.weight(1f), "Cash today", "\u20B9" + inr(cash),
                if (guard.level == 2) Bad else if (guard.level == 1) Warn else Ink,
                when (guard.level) {
                    2 -> "section 186: at or over \u20B92,00,000 - not allowed"
                    1 -> "approaching the \u20B92,00,000 cash limit"
                    else -> "section 186 limit \u20B92,00,000"
                }
            )
        }
        if (guard.level > 0) {
            Spacer(Modifier.height(10.dp))
            ShopCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Text(
                        if (guard.level == 2) "Cash of \u20B9" + inr(guard.total) + " today breaches section 186"
                        else "Cash of \u20B9" + inr(guard.total) + " today is close to the section 186 limit",
                        fontWeight = FontWeight.Bold, fontSize = 14.sp,
                        color = if (guard.level == 2) Bad else Warn
                    )
                    Text("The app warns and never blocks the bill. Two lakh or more in cash from one person is barred.",
                        fontSize = 14.sp, color = Muted)
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        if (bills.isEmpty()) {
            ShopCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp)) {
                    EmptyWell("No bills yet",
                        "This is a fresh database. Load sample bills, or restore a PenKhata backup.",
                        action = onSeed, actionLabel = "Load sample bills")
                }
            }
        } else {
            Text("Recent bills", fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Spacer(Modifier.height(6.dp))
            BillTable(bills, fill = true, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun Bills(db: Db, reload: Int) {
    var selected by remember { mutableStateOf<String?>(null) }
    var reason by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    var ok by remember { mutableStateOf(true) }
    var local by remember { mutableStateOf(0) }
    var shareMsg by remember { mutableStateOf("") }
    var quoteNote by remember { mutableStateOf("") }
    val bills = remember(reload, local) { Repo.recentBills(db) }
    val outletCode = remember { com.swamendu.cckhata.data.Branches.active(db)?.code ?: "S01" }
    // a parked quote holds a handset; when it has held it too long it lets go on its own
    val expiredNow = remember(reload) { com.swamendu.cckhata.data.Quotes.expireDue(db) }
    val who = remember { com.swamendu.cckhata.data.Branches.active(db)?.name ?: "Manager" }
    val detail = remember(selected, local) { selected?.let { com.swamendu.cckhata.data.BillView.byInv(db, it) } }

    fun printRow(inv: String) {
        Reprint.receipt(db, inv)?.let { r ->
            val cfg = Printer.load(db)
            if (cfg.mode == PrinterMode.HTML) {
                Printing.open(Printing.billHtml(r.inv, r.date, r.outletName, r.gstin,
                    com.swamendu.cckhata.data.NewBill(buyerName = r.buyer, buyerPhone = r.buyerPhone,
                        buyerGst = r.buyerGst),
                    com.swamendu.cckhata.domain.computeBillPaise(emptyList())), r.inv)
            } else {
                Printer.send(com.swamendu.cckhata.domain.EscPos.receipt(r, cfg.width), cfg, r.inv)
            }
        }
    }

    // A bill opened at the top needs the page to scroll; a plain list must not, or the counter ends
    // up with one scrollbar inside another and the wheel does the wrong thing.
    val pageScroll = if (detail != null) Modifier.verticalScroll(rememberScrollState()) else Modifier
    Column(Modifier.fillMaxSize().then(pageScroll).padding(16.dp)) {
        Heading("Bills", bills.size.toString() + " shown - tap a bill to open it")
        Spacer(Modifier.height(10.dp))

        // What the floor has sent up and the counter has not billed yet. A quotation is not a sale:
        // it takes no invoice number, promises no stock, and the goods leave the shelf only when
        // the manager turns it into a bill.
        run {
            // the quotes table, not bills.quote: a quotation is its own document with its own
            // states, and the counter reads only what is waiting or parked
            val waiting = remember(reload, local) {
                db.query(
                    """SELECT id, ref, IFNULL(buyerName,'') AS b, IFNULL(buyerPhone,'') AS p,
                              IFNULL(quotedRupees,0) AS q, IFNULL(finalRupees,0) AS f, state
                       FROM quotes
                       WHERE outlet = ? AND state IN ('AT_COUNTER','PARKED')
                       ORDER BY createdMs""", outletCode).map { it }
            }
            if (waiting.isNotEmpty()) {
                ShopCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp)) {
                        Text("Waiting at this counter", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        if (expiredNow.isNotEmpty()) {
                            Text(expiredNow.size.toString() + " quote(s) expired and released their handset: " +
                                expiredNow.joinToString(", "), fontSize = 14.sp, color = Warn)
                        }
                        Text("Sent up from the floor. Turn one into a bill when the customer pays.",
                            fontSize = 14.sp, color = Muted)
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(quoteNote, { quoteNote = it },
                            label = { Text("Reason, for parking or cancelling") }, singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("quoteNote"))
                        Spacer(Modifier.height(6.dp))
                        waiting.forEach { w ->
                            val qid = (w["id"] as? Number)?.toLong() ?: 0L
                            val ref = w["ref"] as? String ?: ""
                            val quoted = (w["q"] as? Number)?.toDouble() ?: 0.0
                            val final = (w["f"] as? Number)?.toDouble() ?: 0.0
                            val price = if (final > 0.0) final else quoted
                            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                                Text(ref, fontSize = 14.sp, modifier = Modifier.width(150.dp))
                                Text(((w["b"] as? String) ?: "").ifBlank { "Walk-in" },
                                    fontSize = 14.sp, modifier = Modifier.weight(1f))
                                Text(((w["p"] as? String) ?: "").ifBlank { "-" }, fontSize = 14.sp,
                                    color = Muted, modifier = Modifier.width(120.dp))
                                // when the manager has changed the price, both figures are shown
                                Text(
                                    if (final > 0.0 && final != quoted)
                                        com.swamendu.cckhata.domain.Paise((quoted * 100).toLong()).format() +
                                            " → " + com.swamendu.cckhata.domain.Paise((final * 100).toLong()).format()
                                    else com.swamendu.cckhata.domain.Paise((price * 100).toLong()).format(),
                                    fontSize = 14.sp, color = if (final > 0.0 && final != quoted) Warn else Ink,
                                    modifier = Modifier.width(190.dp), textAlign = TextAlign.End)
                                Box(Modifier.width(310.dp), contentAlignment = androidx.compose.ui.Alignment.CenterEnd) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Button(
                                            onClick = {
                                                try {
                                                    val inv = com.swamendu.cckhata.data.Quotes.toBill(db, qid, who, outletCode)
                                                    ok = true; msg = "Billed as " + inv; selected = inv
                                                } catch (e: Exception) {
                                                    ok = false; msg = e.message ?: e.toString()
                                                }
                                                local++
                                            },
                                            modifier = Modifier.testTag("bill" + ref)
                                        ) { Text("Bill it", fontSize = 14.sp) }
                                        // parked, not deleted: the customer may come back
                                        OutlinedButton(
                                            onClick = {
                                                if (quoteNote.isBlank()) {
                                                    ok = false; msg = "Type a reason first - it is kept with the quote."
                                                } else {
                                                    try {
                                                        com.swamendu.cckhata.data.Quotes.park(db, qid, who, quoteNote, outletCode)
                                                        ok = true; msg = ref + " parked"; quoteNote = ""
                                                    } catch (e: Exception) {
                                                        ok = false; msg = e.message ?: e.toString()
                                                    }
                                                }
                                                local++
                                            },
                                            modifier = Modifier.testTag("park" + ref)
                                        ) { Text("Park", fontSize = 14.sp) }
                                        OutlinedButton(
                                            onClick = {
                                                if (quoteNote.isBlank()) {
                                                    ok = false; msg = "Type a reason first - why was it cancelled?"
                                                } else {
                                                    try {
                                                        com.swamendu.cckhata.data.Quotes.cancel(
                                                            db, qid, who, com.swamendu.cckhata.domain.Role.MANAGER,
                                                            quoteNote, outletCode)
                                                        ok = true; msg = ref + " cancelled"; quoteNote = ""
                                                    } catch (e: Exception) {
                                                        ok = false; msg = e.message ?: e.toString()
                                                    }
                                                }
                                                local++
                                            },
                                            modifier = Modifier.testTag("cancel" + ref)
                                        ) { Text("Cancel", fontSize = 14.sp) }
                                    }
                                }
                            }
                        }
                        if (msg.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            OutcomeLine(msg, ok)
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }

            // What was closed, and why. A cancelled or expired quote is never deleted, so the shop
            // can always answer "what happened to the phone Ramesh was quoted?"
            val closed = remember(reload, local) {
                db.query(
                    """SELECT ref, IFNULL(buyerName,'') AS b, state, IFNULL(note,'') AS n
                       FROM quotes
                       WHERE outlet = ? AND state IN ('CANCELLED','EXPIRED','INVOICED')
                       ORDER BY createdMs DESC LIMIT 6""", outletCode).map { it }
            }
            if (closed.isNotEmpty()) {
                ShopCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp)) {
                        Text("Recently closed", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(4.dp))
                        closed.forEach { c ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                                Text(c["ref"] as? String ?: "", fontSize = 14.sp, modifier = Modifier.width(150.dp))
                                Text(((c["b"] as? String) ?: "").ifBlank { "Walk-in" },
                                    fontSize = 14.sp, modifier = Modifier.weight(1f))
                                Text(c["state"] as? String ?: "", fontSize = 14.sp,
                                    color = if ((c["state"] as? String) == "INVOICED") ShopGreen else Warn,
                                    modifier = Modifier.width(110.dp))
                                Text(((c["n"] as? String) ?: ""), fontSize = 14.sp, color = Muted,
                                    modifier = Modifier.weight(1.2f))
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }

        val d = detail
        if (d != null) {
            ShopCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Row(Modifier.fillMaxWidth()) {
                        Column(Modifier.weight(1f)) {
                            Text(d.inv, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Ink)
                            Text(d.date + (if (d.phone.isBlank()) "" else "  ·  " + d.phone), fontSize = 14.sp, color = Muted)
                            Text(if (d.buyer.isBlank()) "Walk-in customer" else d.buyer,
                                fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }
                        if (d.quote) {
                            Text(if (d.convertedTo.isBlank()) "QUOTATION" else "QUOTATION - billed as " + d.convertedTo,
                                fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Warn)
                            if (d.convertedTo.isBlank() && !d.cancelled) {
                                Button(onClick = {
                                    val r = com.swamendu.cckhata.data.Quotations.convert(db, d.inv)
                                    if (r.contains("/")) selected = r
                                    local++
                                }, modifier = Modifier.testTag("convertQuote")) { Text("Make this a bill", fontSize = 14.sp) }
                            }
                        }
                        OutlinedButton(onClick = {
                            try {
                                val shop = com.swamendu.cckhata.data.ShopSettings.load(db)
                                if (shop == null) shareMsg = "Set the shop's particulars first"
                                else {
                                    val f = Share.billPdf(db, d, shop)
                                    Share.reveal(f)
                                    shareMsg = "Saved " + f.absolutePath
                                }
                            } catch (e: Exception) {
                                shareMsg = "Could not write the PDF: " + (e.message ?: e.toString())
                            }
                        }, modifier = Modifier.testTag("sharePdf")) { Text("Send the PDF", fontSize = 14.sp) }
                        if (com.swamendu.cckhata.data.PdfArchive.has(db, d.inv)) {
                            Text("copy kept", fontSize = 14.sp, color = Success)
                        }
                        OutlinedButton(onClick = { selected = null }) { Text("close", fontSize = 14.sp) }
                    }
                    Spacer(Modifier.height(8.dp))
                    if (d.cancelled) {
                        Text("CANCELLED  ·  " + d.cancelReason, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Bad)
                        Spacer(Modifier.height(6.dp))
                    }
                    d.lines.forEach { l ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                            Text(l.model, fontSize = 14.sp, modifier = Modifier.weight(2f))
                            Text(l.serial, fontSize = 14.sp, color = Muted, modifier = Modifier.weight(1.4f))
                            Text(com.swamendu.cckhata.domain.Paise(l.amountPaise).format(), fontSize = 14.sp,
                                modifier = Modifier.width(120.dp))
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth()) {
                        Text("Taxable", fontSize = 14.sp, color = Muted, modifier = Modifier.width(120.dp))
                        Text(com.swamendu.cckhata.domain.Paise(d.taxablePaise).format(), fontSize = 14.sp)
                    }
                    Row(Modifier.fillMaxWidth()) {
                        Text(if (d.interState) "IGST" else "CGST + SGST", fontSize = 14.sp, color = Muted,
                            modifier = Modifier.width(120.dp))
                        Text(com.swamendu.cckhata.domain.Paise(d.cgstPaise + d.sgstPaise + d.igstPaise).format(),
                            fontSize = 14.sp)
                    }
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Text("Total", fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(120.dp))
                        Text(com.swamendu.cckhata.domain.Paise(d.totalPaise).format(), fontSize = 14.sp,
                            fontWeight = FontWeight.Bold)
                    }
                    Text("Paid " + com.swamendu.cckhata.domain.Paise(d.paidPaise).format() +
                        "  ·  balance " + com.swamendu.cckhata.domain.Paise(d.balancePaise).format(),
                        fontSize = 14.sp, color = if (d.balancePaise != 0L) Warn else Success)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { printRow(d.inv) }) { Text("Slip") }
                        Button(onClick = {
                            val shop = com.swamendu.cckhata.data.ShopSettings.load(db)
                            if (shop != null) {
                                val html = InvoiceA4.render(d, shop, showQr = Qr.isOn(db),
                                    ledger = com.swamendu.cckhata.data.InvoiceTemplate.isLedger(db))
                                Printing.open(html, d.inv + "-A4")
                            }
                        }) { Text("A4 invoice") }
                        OutlinedButton(onClick = {
                            val shop = com.swamendu.cckhata.data.ShopSettings.load(db)
                            if (shop != null) {
                                Printing.open(InvoiceA4.render(d, shop, paper = "A5",
                                    ledger = com.swamendu.cckhata.data.InvoiceTemplate.isLedger(db)), d.inv + "-A5")
                            }
                        }) { Text("A5 invoice", fontSize = 14.sp) }
                        // Both designs, side by side, on this bill - so the shop can look before it
                        // chooses. This changes nothing: it opens two previews and prints nothing.
                        OutlinedButton(onClick = {
                            val shop = com.swamendu.cckhata.data.ShopSettings.load(db)
                            if (shop != null) {
                                Printing.open(InvoiceA4.render(d, shop, showQr = Qr.isOn(db), ledger = false),
                                    d.inv + "-design-1-standard")
                                Printing.open(InvoiceA4.render(d, shop, showQr = Qr.isOn(db), ledger = true),
                                    d.inv + "-design-2-ledger")
                                msg = "Two previews opened: design 1 (standard) and design 2 (ledger frame)"
                                ok = true
                            }
                        }, modifier = Modifier.testTag("compareDesigns")) { Text("Compare designs", fontSize = 14.sp) }
                        Button(onClick = {
                            val shop = com.swamendu.cckhata.data.ShopSettings.load(db)
                            if (shop != null) {
                                val err = PrintDirect.print(d, shop, a5 = false)
                                msg = err ?: ("Sent " + d.inv + " to the printer on A4")
                                ok = err == null
                                com.swamendu.cckhata.data.Diag.note("print",
                                    (if (err == null) "sent " else "refused ") + d.inv + " A4" + (err?.let { ": " + it } ?: ""))
                            }
                        }) { Text("Print A4 \u2192", fontSize = 14.sp) }
                        OutlinedButton(onClick = {
                            val shop = com.swamendu.cckhata.data.ShopSettings.load(db)
                            if (shop != null) {
                                val err = PrintDirect.print(d, shop, a5 = true)
                                msg = err ?: ("Sent " + d.inv + " to the printer on A5")
                                ok = err == null
                            }
                        }) { Text("Print A5 \u2192", fontSize = 14.sp) }
                        OutlinedButton(onClick = {
                            val shop = com.swamendu.cckhata.data.ShopSettings.load(db)
                            if (shop != null) {
                                val html = InvoiceA4.render(d, shop, quotation = true)
                                Printing.open(html, d.inv + "-QUOTE")
                            }
                        }) { Text("Quotation", fontSize = 14.sp) }
                        if (!d.cancelled) {
                            OutlinedTextField(reason, { reason = it }, label = { Text("Reason for cancelling") },
                                singleLine = true, modifier = Modifier.weight(1f))
                            OutlinedButton(onClick = {
                                try {
                                    com.swamendu.cckhata.data.Billing.cancel(db, d.inv, reason)
                                    ok = true; msg = "Cancelled " + d.inv + " - the stock is back"
                                    reason = ""
                                    local++
                                } catch (e: Exception) {
                                    ok = false; msg = "Could not cancel: " + (e.message ?: e.toString())
                                }
                            }) { Text("Cancel bill", fontSize = 14.sp) }
                        }
                    }
                    if (msg.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        OutcomeLine(msg, ok)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        BillTable(bills, onPrint = { row -> printRow(row.inv) }, onSelect = { row -> selected = row.inv })
    }
}

@Composable
private fun BillTable(bills: List<BillRow>, onPrint: ((BillRow) -> Unit)? = null,
                      onSelect: ((BillRow) -> Unit)? = null, fill: Boolean = false,
                      modifier: Modifier = Modifier) {
    // the weight has to come from the caller: Modifier.weight only exists inside a Column
    ShopCard(modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxHeight().padding(4.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
                Text("Invoice", fontSize = 14.sp, color = Muted, modifier = Modifier.width(150.dp))
                Text("Buyer", fontSize = 14.sp, color = Muted, modifier = Modifier.weight(1f))
                Text("Total", fontSize = 14.sp, color = Muted,
                    modifier = Modifier.width(90.dp), textAlign = TextAlign.End)
                Text("Margin", fontSize = 14.sp, color = Muted,
                    modifier = Modifier.width(90.dp), textAlign = TextAlign.End)
                if (onPrint != null) Text("", fontSize = 14.sp, modifier = Modifier.width(90.dp))
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFFE6EAE6)))
            // When the screen gives the table its height, the list takes all of it - one scrollbar
            // instead of two. When it does not, the fixed height keeps the page predictable.
            LazyColumn(Modifier.fillMaxWidth().then(
                if (fill) Modifier.weight(1f) else Modifier.height(620.dp))) {
                items(bills) { b ->
                    Row(Modifier.fillMaxWidth()
                        .then(if (onSelect != null) Modifier.clickable { onSelect(b) } else Modifier)
                        .padding(horizontal = 8.dp, vertical = 7.dp)) {
                        Text(b.inv, fontSize = 14.sp, modifier = Modifier.width(150.dp))
                        Text(if (b.buyer.isBlank()) "Walk-in" else b.buyer, fontSize = 14.sp,
                            modifier = Modifier.weight(1f))
                        Text("\u20B9" + inr(b.total), fontSize = 14.sp,
                            modifier = Modifier.width(90.dp), textAlign = TextAlign.End)
                        Text("\u20B9" + inr(b.total - b.cogs), fontSize = 14.sp,
                            color = if (b.cogs <= 0.004) Warn else Success,
                            modifier = Modifier.width(90.dp), textAlign = TextAlign.End)
                        if (onPrint != null) {
                            Box(Modifier.width(90.dp)) {
                                OutlinedButton(onClick = { onPrint(b) }) {
                                    Text("print", fontSize = 14.sp, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MarginScreen(db: Db, reload: Int) {
    val m = remember(reload) { marginTotals(db, dayStart(-30), dayStart(1)) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Heading("Margin", "Last 30 days - the same formula as the Android app")
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Tile(Modifier.weight(1f), "Sales", "\u20B9" + inr(m.sales))
            Tile(Modifier.weight(1f), "Scheme earned", "\u20B9" + inr(m.scheme), ShopGreen)
            Tile(Modifier.weight(1f), "Gross margin", "\u20B9" + inr(m.gross), Blue)
            Tile(Modifier.weight(1f), "True margin", "\u20B9" + inr(m.net),
                if (m.net < 0) Bad else ShopGreen)
        }
        Spacer(Modifier.height(12.dp))
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                Text("The honest line", fontSize = 14.sp, color = Muted)
                Spacer(Modifier.height(6.dp))
                ReconRow("Sales (before GST)", m.sales, false, Ink)
                ReconRow("Cost of goods (before GST)", -m.cogs, false, Ink)
                ReconRow("Gross margin", m.gross, true, Blue)
                if (m.scheme > 0.5) ReconRow("Scheme earned from brands", m.scheme, false, ShopGreen)
                if (m.dealerShare > 0.5) ReconRow("Dealer share you paid", -m.dealerShare, false, Warn)
                if (m.subsidy > 0.5) ReconRow("Interest subsidy you bore", -m.subsidy, false, Warn)
                ReconRow("True margin", m.net, true, if (m.net < 0) Bad else ShopGreen)
                if (m.outTax > 0.5 || m.inTax > 0.5) {
                    Spacer(Modifier.height(8.dp))
                    Text("GST for the month", fontSize = 14.sp, color = Muted)
                    ReconRow("GST collected on these sales", m.outTax, false, Ink)
                    ReconRow("GST on stock received (credit)", -m.inTax, false, Ink)
                    ReconRow("GST to pay", m.netGst, true, if (m.netGst < 0) ShopGreen else Ink)
                    Text("Credit is claimed when stock is received, not when it sells. A phone that " +
                        "reads as a loss here is not one - its GST comes back.",
                        fontSize = 14.sp, color = Muted)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        val brandLines = remember(reload) { com.swamendu.cckhata.data.brandMargins(db, dayStart(-30), dayStart(1)) }
        val monthExpenses = remember(reload) { com.swamendu.cckhata.data.expensesIn(db, dayStart(-30), dayStart(1)) }
        if (brandLines.isNotEmpty()) {
            ShopCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Text("By brand", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    if (monthExpenses > 0.5) {
                        Text("Expenses for the month " + com.swamendu.cckhata.domain.Paise((monthExpenses * 100).toLong()).format() +
                            " are shared across the brands below by what each sold. Rent is not caused by a brand, " +
                            "so read this as a fair share, not a cost.",
                            fontSize = 14.sp, color = Muted)
                    }
                    Spacer(Modifier.height(6.dp))
                    brandLines.forEach { l ->
                        val share = com.swamendu.cckhata.data.expenseShare(monthExpenses, l.sales, m.sales)
                        val contributes = l.net - share
                        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                            Text(l.brand, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(130.dp))
                            Text("sales " + com.swamendu.cckhata.domain.Paise((l.sales * 100).toLong()).format(),
                                fontSize = 14.sp, color = Muted, modifier = Modifier.weight(1f))
                            Text("net " + com.swamendu.cckhata.domain.Paise((l.net * 100).toLong()).format(),
                                fontSize = 14.sp, fontWeight = FontWeight.Bold,
                                color = if (l.net < 0) Bad else ShopGreen, modifier = Modifier.width(120.dp))
                            if (monthExpenses > 0.5) {
                                Text("expenses \u2212" + com.swamendu.cckhata.domain.Paise((share * 100).toLong()).format(),
                                    fontSize = 14.sp, color = Muted, modifier = Modifier.width(140.dp))
                                Text("contributes " + com.swamendu.cckhata.domain.Paise((contributes * 100).toLong()).format(),
                                    fontSize = 14.sp, fontWeight = FontWeight.Bold,
                                    color = if (contributes < 0) Bad else Blue)
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        if (m.noCost > 0) {
            ShopCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Text(m.noCost.toString() + " bill(s) in this period carry no cost", fontWeight = FontWeight.Bold,
                        fontSize = 14.sp, color = Warn)
                    Text("Those bills report 100% margin. Enter the purchase cost before trusting this number.",
                        fontSize = 14.sp, color = Muted)
                }
            }
        }
    }
}

@Composable
private fun ReconRow(label: String, value: Double, bold: Boolean, colour: Color) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, fontSize = if (bold) 11.sp else 10.sp,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            color = if (bold) Ink else Muted)
        Text((if (value < 0) "\u2212\u20B9" else "\u20B9") + inr(Math.abs(value)),
            fontSize = if (bold) 12.sp else 10.sp,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, color = colour)
    }
}

@Composable
private fun GstScreen(db: Db, reload: Int, onChanged: () -> Unit = {}) {
    var offset by remember { mutableStateOf(0) }
    var msg by remember { mutableStateOf("") }
    var csvPath by remember { mutableStateOf("") }
    val now = remember { System.currentTimeMillis() }
    val start = remember(offset) { com.swamendu.cckhata.data.Reports.monthStart(now, offset) }
    val end = remember(offset) { com.swamendu.cckhata.data.Reports.monthEnd(now, offset) }
    val sections = remember(reload, offset) { gstrSections(db, start, end) }
    val series = remember(reload, offset) { docSeries(db, start, end) }
    val hsn = remember(reload, offset) { com.swamendu.cckhata.data.Gstr1Table.table12(db, start, end) }
    val cancelled = remember(reload, offset) { com.swamendu.cckhata.data.Gstr1Table.cancelledCount(db, start, end) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Heading("GSTR-1", "How the month's bills classify, the HSN summary, and the documents issued")

        Spacer(Modifier.height(12.dp))
        PeriodBar(db, reload) { onChanged() }

        Spacer(Modifier.height(12.dp))
        FiledCard(db, reload) { onChanged() }

        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            OutlinedButton(onClick = { offset -= 1 }) { Text("\u2039  Prev", fontSize = 14.sp) }
            Text("   " + com.swamendu.cckhata.data.Reports.monthLabel(start) + "   ",
                fontSize = 14.sp, fontWeight = FontWeight.Bold)
            OutlinedButton(onClick = { if (offset < 0) offset += 1 }) { Text("Next  \u203a", fontSize = 14.sp) }
            Text("      cancelled this month: " + cancelled, fontSize = 14.sp, color = Muted)
        }

        Spacer(Modifier.height(10.dp))
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(10.dp)) {
                Text("B2B / B2C", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 5.dp)) {
                    Text("Section", fontSize = 14.sp, color = Muted, modifier = Modifier.weight(1f))
                    Text("Bills", fontSize = 14.sp, color = Muted,
                        modifier = Modifier.width(70.dp), textAlign = TextAlign.End)
                    Text("Value", fontSize = 14.sp, color = Muted,
                        modifier = Modifier.width(130.dp), textAlign = TextAlign.End)
                }
                sections.forEach { s ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp)) {
                        Text(s.section, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        Text(s.bills.toString(), fontSize = 14.sp,
                            modifier = Modifier.width(70.dp), textAlign = TextAlign.End)
                        Text("\u20B9" + inr(s.total), fontSize = 14.sp,
                            modifier = Modifier.width(130.dp), textAlign = TextAlign.End)
                    }
                }
                Text("B2C large means inter-state and over \u20B92,50,000 on one bill.",
                    fontSize = 14.sp, color = Muted)
            }
        }

        Spacer(Modifier.height(12.dp))
        HsnRateCard(db, reload, onChanged)

        Spacer(Modifier.height(12.dp))
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(10.dp)) {
                Text("Table 12 - HSN summary", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 5.dp)) {
                    Text("HSN", fontSize = 14.sp, color = Muted, modifier = Modifier.width(110.dp))
                    Text("Qty", fontSize = 14.sp, color = Muted, modifier = Modifier.width(70.dp))
                    Text("Taxable", fontSize = 14.sp, color = Muted, modifier = Modifier.width(130.dp))
                    Text("Tax", fontSize = 14.sp, color = Muted, modifier = Modifier.weight(1f))
                }
                if (hsn.isEmpty()) {
                    Text("Nothing filed this month.", fontSize = 14.sp, color = Muted,
                        modifier = Modifier.padding(8.dp))
                }
                hsn.forEach { h ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp)) {
                        Text(h.hsn, fontSize = 14.sp, modifier = Modifier.width(110.dp))
                        Text(if (h.qty % 1.0 == 0.0) h.qty.toInt().toString() else h.qty.toString(),
                            fontSize = 14.sp, modifier = Modifier.width(70.dp))
                        Text(com.swamendu.cckhata.domain.Paise(h.taxablePaise).format(), fontSize = 14.sp,
                            modifier = Modifier.width(130.dp))
                        Text(com.swamendu.cckhata.domain.Paise(h.taxPaise).format(), fontSize = 14.sp,
                            modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(10.dp)) {
                Text("Table 13 - documents issued, series by series", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 5.dp)) {
                    Text("Series", fontSize = 14.sp, color = Muted, modifier = Modifier.width(120.dp))
                    Text("From", fontSize = 14.sp, color = Muted, modifier = Modifier.weight(1f))
                    Text("To", fontSize = 14.sp, color = Muted, modifier = Modifier.weight(1f))
                    Text("Total", fontSize = 14.sp, color = Muted, modifier = Modifier.width(60.dp))
                    Text("Cancelled", fontSize = 14.sp, color = Muted, modifier = Modifier.width(70.dp))
                }
                if (series.isEmpty()) {
                    Text("No documents in this period", fontSize = 14.sp, color = Muted,
                        modifier = Modifier.padding(8.dp))
                }
                series.forEach { r ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp)) {
                        Text(r.series, fontSize = 14.sp, modifier = Modifier.width(120.dp))
                        Text(r.first.substringAfterLast('/'), fontSize = 14.sp, modifier = Modifier.weight(1f))
                        Text(r.last.substringAfterLast('/'), fontSize = 14.sp, modifier = Modifier.weight(1f))
                        Text(r.total.toString(), fontSize = 14.sp, modifier = Modifier.width(60.dp))
                        Text(r.cancelled.toString(), fontSize = 14.sp, modifier = Modifier.width(70.dp))
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("Export", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text("One row per bill with its section, so the portal can be keyed without arithmetic.",
                    fontSize = 14.sp, color = Muted)
                Spacer(Modifier.height(6.dp))
                Button(onClick = {
                    try {
                        val csv = com.swamendu.cckhata.data.Gstr1Table.exportCsv(db, start, end)
                        val f = java.io.File(System.getProperty("java.io.tmpdir"),
                            "GSTR1-" + com.swamendu.cckhata.data.Reports.monthLabel(start).replace(" ", "") + ".csv")
                        f.writeText(csv)
                        csvPath = f.absolutePath
                        msg = "Wrote " + (csv.trim().lines().size - 1) + " bills"
                    } catch (e: Exception) {
                        msg = "Could not export: " + (e.message ?: e.toString())
                    }
                }) { Text("Export GSTR-1 CSV") }
                if (msg.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(msg, fontSize = 14.sp, color = Success)
                }
                if (csvPath.isNotBlank()) Text(csvPath, fontSize = 14.sp, color = Muted)
            }
        }
        Spacer(Modifier.height(12.dp))
        CreditNotesCard(db, start, end, onChanged)
    }
}

@Composable
private fun CustomersScreen(db: Db, reload: Int) {
    var query by remember { mutableStateOf("") }
    var letter by remember { mutableStateOf("") }
    var pickedPhone by remember { mutableStateOf("") }
    var pickedName by remember { mutableStateOf("") }
    val all = remember(reload) { com.swamendu.cckhata.data.Crm.customers(db) }
    var showMoney by remember { mutableStateOf(false) }
    var segment by remember { mutableStateOf("") }
    var picked by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    val nowMs = remember(reload) { System.currentTimeMillis() }
    val matrix = remember(reload) { com.swamendu.cckhata.data.CrmSegments.matrix(db, nowMs) }
    val money = remember(reload) { com.swamendu.cckhata.data.CrmSegments.matrixMoney(db, nowMs) }
    val segs = remember(reload) { com.swamendu.cckhata.data.CrmSegments.segments(db, nowMs) }
    val people = remember(reload, picked) {
        picked?.let { (b, c) -> com.swamendu.cckhata.data.CrmSegments.inCell(db, b, c, nowMs) } ?: emptyList()
    }
    val inSegment = remember(reload, segment) {
        if (segment.isBlank()) null else com.swamendu.cckhata.data.CrmSegments.phonesIn(db, segment, nowMs)
    }
    val rows = remember(reload, query, letter, inSegment) {
        val base = if (query.isBlank()) all else all.filter { it.name.contains(query, true) || it.phone.contains(query) }
        val byLetter = if (letter.isBlank()) base else base.filter { it.letter == letter }
        if (inSegment == null) byLetter else byLetter.filter { it.phone in inSegment }
    }
    val profile = remember(reload, pickedPhone, pickedName) {
        if (pickedPhone.isBlank() && pickedName.isBlank()) null
        else com.swamendu.cckhata.data.CustomerDetailOf.of(db, pickedPhone, pickedName)
    }

    fun inr(p: Long) = com.swamendu.cckhata.domain.Paise(p).format()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Heading("Customers", "Who buys, how much, and how long since they were last here")
        Spacer(Modifier.height(10.dp))

        // the nine segments, as chips: who is due, who is new, who has not been in for a year
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            segs.forEach { seg ->
                val on = segment == seg.key
                OutlinedButton(
                    onClick = { segment = if (on) "" else seg.key },
                    modifier = Modifier.testTag("seg" + seg.key)
                ) {
                    Text(seg.label + "  " + seg.count, fontSize = 14.sp,
                        color = if (on) ShopGreen else Ink,
                        fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }
        Spacer(Modifier.height(8.dp))

        val pr = profile
        if (pr != null) {
            ShopCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Row(Modifier.fillMaxWidth()) {
                        Column(Modifier.weight(1f)) {
                            Text(pr.name.ifBlank { "Walk-in" }, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Ink)
                            if (pr.phone.isNotBlank()) Text(pr.phone, fontSize = 14.sp, color = Muted)
                        }
                        OutlinedButton(onClick = { pickedPhone = ""; pickedName = "" }) { Text("close", fontSize = 14.sp) }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Tile(Modifier.weight(1f), "Total spent", inr(pr.totalPaise))
                        Tile(Modifier.weight(1f), "Bills", pr.billCount.toString())
                        Tile(Modifier.weight(1f), "Outstanding", inr(pr.outstandingPaise),
                            if (pr.outstandingPaise != 0L) Warn else Success)
                        Tile(Modifier.weight(1f), "Since", pr.since, Color(0xFF1565C0))
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("THE PATTERN", fontSize = 15.sp, color = Muted, fontWeight = FontWeight.Bold)
                    Text(pr.pattern, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(10.dp))
                    Text("BILL HISTORY", fontSize = 15.sp, color = Muted, fontWeight = FontWeight.Bold)
                    pr.history.forEach { b ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text(b.inv, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                                    color = if (b.cancelled) Muted else Color(0xFF1565C0))
                                Text(b.date + (if (b.models.isBlank()) "" else "  ·  " + b.models),
                                    fontSize = 14.sp, color = Muted)
                            }
                            Text(if (b.cancelled) "cancelled" else b.payMode, fontSize = 14.sp,
                                color = if (b.cancelled) Bad else Muted, modifier = Modifier.width(90.dp))
                            Text(inr(b.totalPaise), fontSize = 14.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier.width(130.dp))
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Row(Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) {
                        Text("Spend against recency", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Text(if (showMoney) "Each cell holds the money spent this financial year."
                             else "Each cell counts customers. A cell with a big number and an old column is money walking away.",
                            fontSize = 14.sp, color = Muted)
                    }
                    OutlinedButton(onClick = { showMoney = !showMoney }) {
                        Text(if (showMoney) "COUNTS" else "MONEY", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth()) {
                    Text("", modifier = Modifier.width(110.dp))
                    com.swamendu.cckhata.domain.RECENCY_BAND_LABELS.forEach { h ->
                        Text(h, fontSize = 14.sp, color = Muted, modifier = Modifier.weight(1f))
                    }
                }
                com.swamendu.cckhata.domain.SPEND_BAND_LABELS.forEachIndexed { si, label ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                        Text(label, fontSize = 14.sp, color = Muted, modifier = Modifier.width(110.dp))
                        for (ri in 0..4) {
                            val n = matrix[si * 5 + ri]
                            val m = money[si * 5 + ri]
                            val shown = if (showMoney) (if (m == 0L) "" else com.swamendu.cckhata.domain.shortMoney(com.swamendu.cckhata.domain.Paise(m)))
                                        else (if (n == 0) "" else n.toString())
                            Box(Modifier.weight(1f).padding(2.dp)
                                // a cell with no customers shows no number, so it needs to say
                                // what it is out loud - an empty button is one a screen reader
                                // cannot name and a shopkeeper cannot tell from a dead one
                                .semantics {
                                    contentDescription = label + ", band " + (ri + 1) + ": " +
                                        (if (shown.isBlank()) "none" else shown)
                                }
                                .clickable { picked = if (picked == (si to ri)) null else (si to ri) }
                                .background(if (n == 0) Color(0xFFF3F4F6) else Color(0xFFDCEFE0))
                                .padding(6.dp)) {
                                Text(shown, fontSize = if (showMoney) 10.sp else 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (n == 0) Muted else ShopGreen)
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(query, { query = it }, label = { Text("Name or phone") },
                singleLine = true, modifier = Modifier.width(320.dp))
            OutlinedButton(onClick = { letter = "" }) {
                Text(if (letter.isBlank()) "\u25CF All" else "\u25CB All", fontSize = 14.sp)
            }
            listOf("A", "B", "C", "M", "R", "S", "V").forEach { l ->
                OutlinedButton(onClick = { letter = if (letter == l) "" else l }) {
                    Text((if (letter == l) "\u25CF " else "") + l, fontSize = 14.sp)
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(10.dp)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp)) {
                    Text("Name", fontSize = 14.sp, color = Muted, modifier = Modifier.weight(2f))
                    Text("Phone", fontSize = 14.sp, color = Muted, modifier = Modifier.width(140.dp))
                    Text("Bills", fontSize = 14.sp, color = Muted, modifier = Modifier.width(70.dp))
                    Text("Spend", fontSize = 14.sp, color = Muted, modifier = Modifier.width(130.dp))
                    Text("Last seen", fontSize = 14.sp, color = Muted, modifier = Modifier.width(120.dp))
                }
                if (rows.isEmpty()) {
                    EmptyWell("No customer matches that",
                        "Try fewer letters, or clear the search to see everyone.")
                }
                rows.forEach { c ->
                    Row(Modifier.fillMaxWidth()
                        .clickable { pickedPhone = c.phone; pickedName = c.name }
                        .padding(horizontal = 6.dp, vertical = 6.dp)) {
                        Text(c.name, fontSize = 14.sp, modifier = Modifier.weight(2f))
                        Text(c.phone, fontSize = 14.sp, color = Muted, modifier = Modifier.width(140.dp))
                        Text(c.bills.toString(), fontSize = 14.sp, modifier = Modifier.width(70.dp))
                        Text(com.swamendu.cckhata.domain.shortMoney(com.swamendu.cckhata.domain.Paise(c.spendPaise)),
                            fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(130.dp))
                        Text(if (c.days >= 9999) "-" else c.days.toString() + " days", fontSize = 14.sp,
                            color = if (c.days > 180) Warn else Muted, modifier = Modifier.width(120.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun About(db: Db, dbPath: String) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Heading("About", "What this build is, and what it is not")
        Spacer(Modifier.height(12.dp))
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Line("Version", APP_VERSION)
                Line("Database", dbPath)
                Line("Build", "PP-5.6 - screens render, the hub answers, the app self-tests")
                Line("Port", "Kotlin + Compose Multiplatform (desktop JVM)")
                Line("Rules", "money, GST, invoice number, finance, schemes, ageing, cash limit, credit note")
            }
        }
        Spacer(Modifier.height(14.dp))
        Spacer(Modifier.height(14.dp))
        UpdateCard(db)
        Spacer(Modifier.height(14.dp))
        Text("What this build still does not do", fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Spacer(Modifier.height(6.dp))
        listOf(
            "The hub certificate is regenerated each launch (PP-4.5, parked)",
            "The Android client is not built (PP-4.6, parked)",
            "The installer does not add the firewall rule - use the Hub screen",
            "Bills are not e-invoiced; no IRP connection yet",
            "The build is unsigned until a certificate is added to CI",
            "Permissions are checked in the screen, not in the database"
        ).forEach { Text("- " + it, fontSize = 14.sp, color = Muted) }
    }
}

@Composable
private fun Line(k: String, v: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(k, fontSize = 14.sp, color = Muted, modifier = Modifier.width(110.dp))
        Text(v, fontSize = 14.sp, color = Ink)
    }
}

@Composable
private fun SettingsScreen(db: Db) {
    var cfg by remember { mutableStateOf(Printer.load(db)) }
    var msg by remember { mutableStateOf("") }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Heading("Printer", "Where the bill goes after it is saved")
        Spacer(Modifier.height(14.dp))
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                Text("Mode", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                PrinterMode.entries.forEach { m ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                        OutlinedButton(onClick = { cfg = cfg.copy(mode = m) }) {
                            Text((if (cfg.mode == m) "\u25CF  " else "\u25CB  ") + m.label, fontSize = 14.sp)
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(cfg.target, { cfg = cfg.copy(target = it) },
                    label = { Text(if (cfg.mode == PrinterMode.WINDOWS_SHARE) "Shared printer name (as in \\\\localhost\\NAME)" else "Address, e.g. 192.168.1.50:9100") },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(10.dp))
                Text("Paper width", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { cfg = cfg.copy(width = 48) }) {
                        Text(if (cfg.width == 48) "\u25CF  80 mm (48 cols)" else "\u25CB  80 mm (48 cols)", fontSize = 14.sp)
                    }
                    OutlinedButton(onClick = { cfg = cfg.copy(width = 32) }) {
                        Text(if (cfg.width == 32) "\u25CF  58 mm (32 cols)" else "\u25CB  58 mm (32 cols)", fontSize = 14.sp)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { Printer.save(db, cfg); msg = "Saved" }) { Text("Save") }
                    OutlinedButton(onClick = {
                        msg = try {
                            val r = com.swamendu.cckhata.domain.Receipt(
                                outletName = "TEST PRINT",
                                gstin = "21ABCDE1234F1ZC",
                                inv = "S01/2627/00000",
                                date = com.swamendu.cckhata.data.Billing.today(),
                                buyer = "Test", buyerPhone = "", buyerGst = "",
                                lines = listOf(com.swamendu.cckhata.domain.ReceiptLine("Test item", 1.0,
                                    com.swamendu.cckhata.domain.Paise.ofRupees(100),
                                    com.swamendu.cckhata.domain.Paise.ofRupees(100))),
                                taxable = com.swamendu.cckhata.domain.Paise.ofRupees(85),
                                cgst = com.swamendu.cckhata.domain.Paise.ofRupees(8),
                                sgst = com.swamendu.cckhata.domain.Paise.ofRupees(7),
                                igst = com.swamendu.cckhata.domain.Paise.ZERO,
                                roundOff = com.swamendu.cckhata.domain.Paise.ZERO,
                                total = com.swamendu.cckhata.domain.Paise.ofRupees(100),
                                paid = com.swamendu.cckhata.domain.Paise.ofRupees(100),
                                balance = com.swamendu.cckhata.domain.Paise.ZERO
                            )
                            if (cfg.mode == PrinterMode.HTML) {
                                Printing.open(Printing.billHtml("TEST", com.swamendu.cckhata.data.Billing.today(),
                                    "TEST PRINT", "", com.swamendu.cckhata.data.NewBill(), 
                                    com.swamendu.cckhata.domain.computeBillPaise(emptyList())), "test")
                                "Print dialog opened"
                            } else {
                                Printer.send(com.swamendu.cckhata.domain.EscPos.receipt(r, cfg.width), cfg, "test")
                            }
                        } catch (e: Exception) {
                            "Failed: " + (e.message ?: e.toString())
                        }
                    }) { Text("Test print") }
                }
                if (msg.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(msg, fontSize = 14.sp,
                        color = if (msg.startsWith("Failed")) Bad else ShopGreen)
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Text("A network printer answers on port 9100 unless you give another. A shared printer is " +
             "printed through Windows, so it must already be shared from this PC.", fontSize = 14.sp, color = Muted)
    }
}

@Composable
private fun BackupScreen(db: Db) {
    val scope = rememberCoroutineScope()
    val backupRoot = remember { com.swamendu.cckhata.data.AutoBackup.dir(java.io.File(".")).parentFile ?: java.io.File(".") }
    val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.ENGLISH).format(java.util.Date())
    var path by remember {
        mutableStateOf(java.io.File(System.getProperty("user.home"), "cc-khata-backup-" + stamp + ".pkh").absolutePath)
    }
    var password by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    var ok by remember { mutableStateOf(true) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Heading("Backup", "One file holds the shop. Without it, one dead disk is the end of the ledger.")

        PenDriveCard(db)
        Spacer(Modifier.height(14.dp))
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                OutlinedTextField(path, { path = it }, label = { Text("File") },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(password, { password = it }, label = { Text("Password (optional)") },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                Text("A password encrypts the file with AES-GCM. There is no recovery if it is forgotten.",
                    fontSize = 14.sp, color = Muted)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = {
                        try {
                            val f = com.swamendu.cckhata.data.Backup.writeFile(db, java.io.File(path),
                                password.ifBlank { null })
                            ok = true
                            msg = "Saved " + f.absolutePath + "  ·  " + f.length() + " bytes"
                        } catch (e: Exception) {
                            ok = false
                            msg = "Could not save: " + (e.message ?: e.toString())
                        }
                        // a copy that goes somewhere else is the one that matters
                        if (com.swamendu.cckhata.data.OffDevice.isOffDevice(java.io.File(path), backupRoot)) {
                            com.swamendu.cckhata.data.OffDevice.markDone(db)
                        }
                    }) { Text("Write backup") }

                    OutlinedButton(onClick = {
                        try {
                            val p = com.swamendu.cckhata.data.Backup.peek(java.io.File(path), password.ifBlank { null })
                            ok = p.ok
                            msg = if (p.ok) com.swamendu.cckhata.data.Backup.describe(p) +
                                "  -  restoring will replace everything here" else p.note
                        } catch (e: Exception) { ok = false; msg = "Could not read it: " + (e.message ?: e.toString()) }
                    }, modifier = Modifier.testTag("peekBackup")) { Text("Look at the file first", fontSize = 14.sp) }

                    OutlinedButton(onClick = {
                        // a restore of five thousand bills must not look like a freeze
                        scope.launch {
                            try {
                                // a copy of what is here, before anything is replaced
                                val snap = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                    com.swamendu.cckhata.data.AutoBackup.run(db,
                                        backupRoot)
                                }
                                val r = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                    com.swamendu.cckhata.data.Backup.readFile(db, java.io.File(path),
                                        password.ifBlank { null }, restoreProgress)
                                }
                                restoreProgress.step("Rebuilding the customers")
                                com.swamendu.cckhata.data.Repair.customers(db)
                                restoreProgress.step("Rebuilding the daily totals")
                                com.swamendu.cckhata.data.Repair.salesDay(db)
                                restoreProgress.end()
                                ok = true
                                val report = com.swamendu.cckhata.data.HealthCheck.run(db, "db", "1.0.0", "PP12.4b")
                                msg = "Restored " + r.bills + " bills  ·  total \u20B9" +
                                    com.swamendu.cckhata.domain.Paise(r.totalPaise).format() +
                                    (if (snap != null) "  ·  previous data kept as " + snap.name else "") +
                                    "  ·  " + (if (report.failed == 0) "the books add up" else
                                        report.failed.toString() + " check(s) failed - see Diagnostics")
                            } catch (e: Exception) {
                                restoreProgress.end()
                                ok = false
                                msg = "Could not restore: " + (e.message ?: e.toString())
                            }
                        }
                    }) { Text("Restore from this file") }
                }
                if (msg.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    OutcomeLine(msg, ok)
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Text("Restore replaces matching rows and adds the rest. Take a backup of the current data first - " +
             "a restore into a shop that already has bills will merge, not clear.", fontSize = 14.sp, color = Muted)
        Spacer(Modifier.height(12.dp))
        AutoBackupCard(db)
    }

}

@Composable
private fun StockScreen(db: Db, reload: Int, onChanged: () -> Unit, who: String = "") {
    val units = remember(reload) { com.swamendu.cckhata.data.Stock.units(db) }
    val summary = remember(reload) { com.swamendu.cckhata.data.StockReport.summary(db) }
    val brands = remember(reload) { com.swamendu.cckhata.data.StockReport.byBrand(db) }
    val ageing = remember(reload) { com.swamendu.cckhata.data.StockReport.ageing(db) }
    val models = remember(reload) { com.swamendu.cckhata.data.StockReport.models(db) }
    var brandFilter by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var model by remember { mutableStateOf("") }
    var serial by remember { mutableStateOf("") }
    var cost by remember { mutableStateOf("") }
    var mrp by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    var ok by remember { mutableStateOf(true) }
    val branch = remember { com.swamendu.cckhata.data.Branches.active(db)?.code ?: "S01" }

    val shown = remember(reload, brandFilter, query) {
        models.filter { m ->
            (brandFilter.isBlank() || m.brand == brandFilter) &&
            (query.isBlank() || m.model.contains(query, true))
        }
    }

    fun inr(p: Long) = com.swamendu.cckhata.domain.Paise(p).format()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Heading("Stock", "What is on the shelf, what it cost, how long it has sat there")

        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Tile(Modifier.weight(1f), "Models", summary.models.toString())
            Tile(Modifier.weight(1f), "Units in hand", summary.units.toString())
            Tile(Modifier.weight(1f), "Cash outlay (what you paid)", inr(summary.costPaise))
            Tile(Modifier.weight(1f), "Balance-sheet value (ex-GST)", inr(summary.taxablePaise))
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Tile(Modifier.weight(1f), "MRP on the shelf (not a book value)", inr(summary.mrpPaise))
            Tile(Modifier.weight(1f), "Low stock (1 or less)", summary.lowCount.toString(),
                if (summary.lowCount > 0) Bad else ShopGreen)
            Tile(Modifier.weight(1f), "Awaiting serials", summary.awaitingSerials.toString(),
                if (summary.awaitingSerials > 0) Warn else Success)
        }

        Spacer(Modifier.height(12.dp))
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("Brand wise", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                brands.take(12).forEach { b ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                        Text(b.brand + "  (" + b.qty + ")", fontSize = 14.sp, modifier = Modifier.weight(1f))
                        Text(inr(b.costPaise), fontSize = 14.sp, textAlign = TextAlign.End,
                            modifier = Modifier.width(120.dp))
                    }
                }
                if (brands.isEmpty()) EmptyWell("Nothing on the shelf",
                    "Receive a challan to bring phones and accessories into stock.")
                Spacer(Modifier.height(10.dp))
                Text("Stock ageing - days since received", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text("How long each unit has sat on your shelf. This is not the distributor's credit period.",
                    fontSize = 14.sp, color = Muted)
                Spacer(Modifier.height(4.dp))
                ageing.forEach { a ->
                    if (a.units > 0) {
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                            Text(a.label + " days in shop  (" + a.units + " units)", fontSize = 14.sp,
                                modifier = Modifier.weight(1f))
                            Text(inr(a.costPaise), fontSize = 14.sp,
                                color = if (a.label == "90+") Bad else Ink,
                                textAlign = TextAlign.End, modifier = Modifier.width(120.dp))
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = { brandFilter = "" }) {
                Text((if (brandFilter.isBlank()) "\u25CF " else "") + "ALL " + summary.units, fontSize = 14.sp)
            }
            brands.take(6).forEach { b ->
                OutlinedButton(onClick = { brandFilter = if (brandFilter == b.brand) "" else b.brand }) {
                    Text((if (brandFilter == b.brand) "\u25CF " else "") + b.brand + " " + b.qty, fontSize = 14.sp)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(query, { query = it }, label = { Text("Search model") },
            singleLine = true, modifier = Modifier.width(360.dp))

        Spacer(Modifier.height(10.dp))
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(10.dp)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp)) {
                    Text("Model", fontSize = 14.sp, color = Muted, modifier = Modifier.weight(2f))
                    Text("Brand", fontSize = 14.sp, color = Muted, modifier = Modifier.width(140.dp))
                    Text("Qty", fontSize = 14.sp, color = Muted, modifier = Modifier.width(70.dp))
                    Text("Cost value", fontSize = 14.sp, color = Muted, modifier = Modifier.width(140.dp))
                    Text("MRP value", fontSize = 14.sp, color = Muted, modifier = Modifier.width(140.dp))
                }
                if (shown.isEmpty()) {
                    Text("Nothing matches.", fontSize = 14.sp, color = Muted, modifier = Modifier.padding(8.dp))
                }
                shown.forEach { m ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp)) {
                        Text(m.model, fontSize = 14.sp, modifier = Modifier.weight(2f))
                        Text(m.brand, fontSize = 14.sp, color = Muted, modifier = Modifier.width(140.dp))
                        Text(m.qty.toString(), fontSize = 14.sp, fontWeight = FontWeight.Bold,
                            color = if (m.qty <= 1) Bad else Ink, modifier = Modifier.width(70.dp))
                        Text(inr(m.costPaise), fontSize = 14.sp, modifier = Modifier.width(140.dp))
                        Text(inr(m.mrpPaise), fontSize = 14.sp, color = Muted, modifier = Modifier.width(140.dp))
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        StockAdjustCard(db, who, reload, onChanged)

        Spacer(Modifier.height(12.dp))
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("Receive one unit", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(model, { model = it }, label = { Text("Model") }, singleLine = true, modifier = Modifier.weight(1.6f))
                    OutlinedTextField(serial, { serial = it }, label = { Text("Serial / IMEI") }, singleLine = true, modifier = Modifier.weight(1.6f))
                    OutlinedTextField(cost, { cost = it }, label = { Text("Cost") }, singleLine = true, modifier = Modifier.width(110.dp))
                    OutlinedTextField(mrp, { mrp = it }, label = { Text("MRP") }, singleLine = true, modifier = Modifier.width(110.dp))
                    Button(onClick = {
                        try {
                            com.swamendu.cckhata.data.Stock.receive(db, model, serial,
                                cost.toDoubleOrNull() ?: 0.0, mrp.toDoubleOrNull() ?: 0.0, branch)
                            ok = true; msg = "Received " + serial
                            model = ""; serial = ""; cost = ""; mrp = ""
                            onChanged()
                        } catch (e: Exception) {
                            ok = false; msg = "Could not receive: " + (e.message ?: e.toString())
                        }
                    }) { Text("Receive") }
                }
                if (msg.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    OutcomeLine(msg, ok)
                }
                Spacer(Modifier.height(6.dp))
                Text(units.count { it.status != "SOLD" }.toString() + " units on the shelf, " + units.size + " rows in total",
                    fontSize = 14.sp, color = Muted)
            }
        }
    }
}

private class GrnDraftLine {
    var model by mutableStateOf("")
    var qty by mutableStateOf("1")
    var cost by mutableStateOf("")
    var gst by mutableStateOf("18")
    var serials by mutableStateOf("")
}

@Composable
private fun GrnScreen(db: Db, reload: Int, onChanged: () -> Unit) {
    val branch = remember { com.swamendu.cckhata.data.Branches.active(db)?.code ?: "S01" }
    var distributor by remember { mutableStateOf("") }
    var invoiceNo by remember { mutableStateOf("") }
    var brand by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(com.swamendu.cckhata.data.Billing.today()) }
    val lines = remember { mutableStateListOf(GrnDraftLine()) }
    var msg by remember { mutableStateOf("") }
    var ok by remember { mutableStateOf(true) }
    val recent = remember(reload) { com.swamendu.cckhata.data.Purchase.recent(db) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Heading("Receive stock", "A distributor invoice, and the serials that came with it")
        Spacer(Modifier.height(12.dp))
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(distributor, { distributor = it }, label = { Text("Distributor") },
                        singleLine = true, modifier = Modifier.weight(1.6f))
                    OutlinedTextField(invoiceNo, { invoiceNo = it }, label = { Text("Invoice no") },
                        singleLine = true, modifier = Modifier.weight(1.2f))
                    OutlinedTextField(brand, { brand = it }, label = { Text("Brand") },
                        singleLine = true, modifier = Modifier.width(140.dp))
                    OutlinedTextField(date, { date = it }, label = { Text("Date") },
                        singleLine = true, modifier = Modifier.width(130.dp))
                }
                Spacer(Modifier.height(8.dp))
                Text("Lines", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                lines.forEachIndexed { i, l ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(l.model, { l.model = it }, label = { Text("Model") },
                            singleLine = true, modifier = Modifier.weight(1.5f))
                        OutlinedTextField(l.qty, { l.qty = it }, label = { Text("Qty") },
                            singleLine = true, modifier = Modifier.width(70.dp))
                        OutlinedTextField(l.cost, { l.cost = it }, label = { Text("Cost each") },
                            singleLine = true, modifier = Modifier.width(110.dp))
                        OutlinedTextField(l.gst, { l.gst = it }, label = { Text("GST %") },
                            singleLine = true, modifier = Modifier.width(80.dp))
                        OutlinedTextField(l.serials, { l.serials = it }, label = { Text("Serials, one per line") },
                            minLines = 1, maxLines = 3, modifier = Modifier.weight(2f))
                        OutlinedButton(onClick = { if (lines.size > 1) lines.removeAt(i) }) { Text("x") }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { lines.add(GrnDraftLine()) }) { Text("Add line") }
                    Button(onClick = {
                        try {
                            val draft = com.swamendu.cckhata.data.GrnDraft(
                                distributor = distributor, invoiceNo = invoiceNo, date = date,
                                branch = branch, brand = brand,
                                lines = lines.map {
                                    com.swamendu.cckhata.data.GrnLine(
                                        model = it.model, qty = it.qty.toDoubleOrNull() ?: 0.0,
                                        costRupees = it.cost.toDoubleOrNull() ?: 0.0,
                                        gstRate = it.gst.toDoubleOrNull() ?: 18.0,
                                        serials = it.serials
                                    )
                                }
                            )
                            val r = com.swamendu.cckhata.data.Purchase.receive(db, draft)
                            ok = true
                            msg = "Received " + r.units + " units  ·  \u20B9" +
                                com.swamendu.cckhata.domain.Paise(r.totalPaise).format()
                            distributor = ""; invoiceNo = ""; brand = ""
                            lines.clear(); lines.add(GrnDraftLine())
                            onChanged()
                        } catch (e: Exception) {
                            ok = false
                            msg = "Could not receive: " + (e.message ?: e.toString())
                        }
                    }) { Text("Receive into stock") }
                }
                if (msg.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    OutcomeLine(msg, ok)
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Text("Recent receipts", fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Spacer(Modifier.height(6.dp))
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(10.dp)) {
                if (recent.isEmpty()) {
                    Text("Nothing received yet", fontSize = 14.sp, color = Muted, modifier = Modifier.padding(8.dp))
                }
                recent.forEach { r ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp)) {
                        Text(r["no"] as? String ?: "", fontSize = 14.sp, modifier = Modifier.width(160.dp))
                        Text(r["distributor"] as? String ?: "", fontSize = 14.sp, modifier = Modifier.weight(1f))
                        Text(r["date"] as? String ?: "", fontSize = 14.sp, color = Muted, modifier = Modifier.width(110.dp))
                        Text(com.swamendu.cckhata.domain.Paise((r["total"] as? Number)?.toLong() ?: 0L).format(),
                            fontSize = 14.sp, modifier = Modifier.width(110.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun SchemesScreen(db: Db, reload: Int, onChanged: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var brand by remember { mutableStateOf("") }
    var perUnit by remember { mutableStateOf("") }
    var dealerShare by remember { mutableStateOf("0") }
    var from by remember { mutableStateOf(com.swamendu.cckhata.data.Billing.today()) }
    var to by remember { mutableStateOf(com.swamendu.cckhata.data.Billing.today()) }
    var msg by remember { mutableStateOf("") }
    var ok by remember { mutableStateOf(true) }
    val schemes = remember(reload) { com.swamendu.cckhata.data.Schemes.list(db) }
    val claims = remember(reload) { com.swamendu.cckhata.data.Schemes.claims(db) }

    fun parse(s: String): Long = try {
        java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale.ENGLISH).parse(s.trim())?.time ?: 0L
    } catch (e: Exception) { 0L }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Heading("Schemes", "What the brands owe the shop, and what has been earned")
        Spacer(Modifier.height(12.dp))

        ClaimsCard(db) { onChanged() }
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("New per-unit scheme", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.weight(1.5f))
                    OutlinedTextField(brand, { brand = it }, label = { Text("Brand (blank = all)") }, singleLine = true, modifier = Modifier.weight(1.2f))
                    OutlinedTextField(perUnit, { perUnit = it }, label = { Text("Per unit") }, singleLine = true, modifier = Modifier.width(110.dp))
                    OutlinedTextField(dealerShare, { dealerShare = it }, label = { Text("Dealer share") }, singleLine = true, modifier = Modifier.width(120.dp))
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(from, { from = it }, label = { Text("From dd/MM/yyyy") }, singleLine = true, modifier = Modifier.width(170.dp))
                    OutlinedTextField(to, { to = it }, label = { Text("To dd/MM/yyyy") }, singleLine = true, modifier = Modifier.width(170.dp))
                    Button(onClick = {
                        try {
                            val f = parse(from); val t = parse(to)
                            require(f > 0 && t > 0) { "the dates must be dd/MM/yyyy" }
                            require(t >= f) { "the window ends before it starts" }
                            com.swamendu.cckhata.data.Schemes.createPerUnit(db, name, brand,
                                perUnit.toDoubleOrNull() ?: 0.0, dealerShare.toDoubleOrNull() ?: 0.0,
                                f, t + 86_399_999L)
                            ok = true; msg = "Scheme added"
                            name = ""; brand = ""; perUnit = ""; dealerShare = "0"
                            onChanged()
                        } catch (e: Exception) {
                            ok = false; msg = "Could not add: " + (e.message ?: e.toString())
                        }
                    }) { Text("Add scheme") }
                }
                if (msg.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    OutcomeLine(msg, ok)
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Text("Schemes", fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Spacer(Modifier.height(6.dp))
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(10.dp)) {
                if (schemes.isEmpty()) Text("No schemes yet", fontSize = 14.sp, color = Muted, modifier = Modifier.padding(8.dp))
                schemes.forEach { s ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp)) {
                        Text(s.name, fontSize = 14.sp, modifier = Modifier.weight(1.5f))
                        Text(if (s.brand.isBlank()) "all brands" else s.brand, fontSize = 14.sp, color = Muted, modifier = Modifier.weight(1f))
                        Text(com.swamendu.cckhata.domain.Paise(s.perUnitPaise).format() + " / unit", fontSize = 14.sp, modifier = Modifier.width(150.dp))
                        Text(s.kind, fontSize = 14.sp, color = Muted, modifier = Modifier.width(90.dp))
                        Text(s.status, fontSize = 14.sp, color = Success, modifier = Modifier.width(80.dp))
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Text("Claims earned", fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Spacer(Modifier.height(6.dp))
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(10.dp)) {
                if (claims.isEmpty()) Text("Nothing claimed yet - a claim is recorded when a matching bill is saved.",
                    fontSize = 14.sp, color = Muted, modifier = Modifier.padding(8.dp))
                claims.forEach { c ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp)) {
                        Text(c.inv, fontSize = 14.sp, modifier = Modifier.width(160.dp))
                        Text("scheme " + c.schemeId, fontSize = 14.sp, color = Muted, modifier = Modifier.width(100.dp))
                        Text(c.qty.toInt().toString() + " unit(s)", fontSize = 14.sp, modifier = Modifier.width(90.dp))
                        Text(com.swamendu.cckhata.domain.Paise(c.amountPaise).format(), fontSize = 14.sp,
                            color = Success, modifier = Modifier.width(120.dp))
                        Text(c.status, fontSize = 14.sp, color = Muted, modifier = Modifier.width(90.dp))
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        WarrantyCard(db, reload, onChanged)
    }
}

@Composable
private fun TradeInScreen(db: Db, reload: Int, onChanged: () -> Unit) {
    val branch = remember { com.swamendu.cckhata.data.Branches.active(db)?.code ?: "S01" }
    var model by remember { mutableStateOf("") }
    var imei by remember { mutableStateOf("") }
    var buyback by remember { mutableStateOf("") }
    var condition by remember { mutableStateOf("Used") }
    var seller by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var vendor by remember { mutableStateOf("") }
    var vendorRate by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    var ok by remember { mutableStateOf(true) }
    val rows = remember(reload) { com.swamendu.cckhata.data.TradeIn.list(db) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Heading("Trade-in", "The vendor quotes a price, you offer the customer less, and the gap is your spread.")
        Spacer(Modifier.height(12.dp))
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(model, { model = it }, label = { Text("Model") }, singleLine = true, modifier = Modifier.weight(1.4f))
                    OutlinedTextField(imei, { imei = it }, label = { Text("IMEI") }, singleLine = true, modifier = Modifier.weight(1.4f))
                    OutlinedTextField(buyback, { buyback = it }, label = { Text("Buyback") }, singleLine = true, modifier = Modifier.width(120.dp))
                    OutlinedTextField(condition, { condition = it }, label = { Text("Condition") }, singleLine = true, modifier = Modifier.width(120.dp))
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(seller, { seller = it }, label = { Text("Seller name") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(phone, { phone = it }, label = { Text("Seller phone") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(vendor, { vendor = it }, label = { Text("2nd-hand vendor") }, singleLine = true, modifier = Modifier.weight(1.2f))
                    OutlinedTextField(vendorRate, { vendorRate = it }, label = { Text("Vendor quote") }, singleLine = true, modifier = Modifier.width(130.dp))
                    Button(onClick = {
                        try {
                            com.swamendu.cckhata.data.TradeIn.record(db, model, imei,
                                buyback.toDoubleOrNull() ?: 0.0, condition, seller, phone, branch,
                                System.currentTimeMillis(), vendor,
                                vendorRate.toDoubleOrNull() ?: 0.0)
                            ok = true; msg = "Taken in: " + model
                            model = ""; imei = ""; buyback = ""; seller = ""; phone = ""
                            vendor = ""; vendorRate = ""
                            onChanged()
                        } catch (e: Exception) {
                            ok = false; msg = "Could not record: " + (e.message ?: e.toString())
                        }
                    }) { Text("Take in") }
                }
                if (msg.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    OutcomeLine(msg, ok)
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(10.dp)) {
                if (rows.isEmpty()) Text("No trade-ins yet", fontSize = 14.sp, color = Muted, modifier = Modifier.padding(8.dp))
                if (rows.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp)) {
                        Text("Model", fontSize = 14.sp, color = Muted, modifier = Modifier.weight(1.4f))
                        Text("Vendor", fontSize = 14.sp, color = Muted, modifier = Modifier.weight(1.2f))
                        Text("Quote", fontSize = 14.sp, color = Muted, modifier = Modifier.width(100.dp), textAlign = TextAlign.End)
                        Text("To customer", fontSize = 14.sp, color = Muted, modifier = Modifier.width(110.dp), textAlign = TextAlign.End)
                        Text("Spread", fontSize = 14.sp, color = Muted, modifier = Modifier.width(100.dp), textAlign = TextAlign.End)
                    }
                }
                rows.forEach { t ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp)) {
                        Text(t.model, fontSize = 14.sp, modifier = Modifier.weight(1.4f))
                        Text(t.vendor.ifBlank { "not quoted" }, fontSize = 14.sp,
                            color = if (t.vendor.isBlank()) Warn else Muted, modifier = Modifier.weight(1.2f))
                        Text(if (t.vendorRatePaise > 0) com.swamendu.cckhata.domain.Paise(t.vendorRatePaise).format() else "-",
                            fontSize = 14.sp, modifier = Modifier.width(100.dp), textAlign = TextAlign.End)
                        Text(com.swamendu.cckhata.domain.Paise(t.buybackPaise).format(), fontSize = 14.sp,
                            modifier = Modifier.width(110.dp), textAlign = TextAlign.End)
                        Text(com.swamendu.cckhata.domain.Paise(t.spreadPaise).format(), fontSize = 14.sp,
                            color = if (t.spreadPaise > 0) Success else Bad, fontWeight = FontWeight.Bold,
                            modifier = Modifier.width(100.dp), textAlign = TextAlign.End)
                        Box(Modifier.width(110.dp), contentAlignment = androidx.compose.ui.Alignment.CenterEnd) {
                            if (t.handedOver) {
                                Text("handed over", fontSize = 14.sp, color = Muted)
                            } else if (t.vendorRatePaise <= 0L) {
                                Text("no quote", fontSize = 14.sp, color = Warn)
                            } else {
                                Button(
                                    onClick = {
                                        try {
                                            val spread = com.swamendu.cckhata.data.TradeIn.handOff(db, t.id)
                                            ok = true
                                            msg = "Handed to " + t.vendor + " - your spread " +
                                                com.swamendu.cckhata.domain.Paise(spread).format()
                                            onChanged()
                                        } catch (e: Exception) {
                                            ok = false; msg = "Could not hand over: " + (e.message ?: e.toString())
                                        }
                                    },
                                    modifier = Modifier.testTag("handOver" + t.id)
                                ) { Text("Hand over", fontSize = 14.sp) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AuditScreen(db: Db, reload: Int, onChanged: () -> Unit) {
    val branch = remember { com.swamendu.cckhata.data.Branches.active(db)?.code ?: "S01" }
    var auditId by remember { mutableStateOf(0L) }
    var countedBy by remember { mutableStateOf("") }
    var model by remember { mutableStateOf("") }
    var counted by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    // two ways of counting live here: a rep scanning serials for his brand, and a whole-shelf
    // quantity count. Shown together they read as one list with two meanings.
    var tab by remember { mutableStateOf("brand") }
    val audits = remember(reload) { com.swamendu.cckhata.data.Audit.list(db) }
    val lines = remember(reload, auditId) {
        if (auditId > 0) com.swamendu.cckhata.data.Audit.lines(db, auditId) else emptyList()
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Heading("Stock audit", "Count the shelf. The variance is recorded, never quietly adjusted.")
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { tab = "brand" }, modifier = Modifier.testTag("tabBrand")) {
                Text((if (tab == "brand") "\u25CF " else "\u25CB ") + "Brand audit (serials)", fontSize = 14.sp)
            }
            OutlinedButton(onClick = { tab = "qty" }, modifier = Modifier.testTag("tabQty")) {
                Text((if (tab == "qty") "\u25CF " else "\u25CB ") + "Quantity count (whole shelf)", fontSize = 14.sp)
            }
        }
        Spacer(Modifier.height(12.dp))
        if (tab == "brand") {
            BrandAuditCard(db, reload, onChanged)
            Spacer(Modifier.height(14.dp))
        }
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(countedBy, { countedBy = it }, label = { Text("Counted by") }, singleLine = true, modifier = Modifier.weight(1f))
                    Button(onClick = {
                        try {
                            auditId = com.swamendu.cckhata.data.Audit.start(db, branch, countedBy)
                            msg = "Audit started"; onChanged()
                        } catch (e: Exception) { msg = "Could not start: " + (e.message ?: e.toString()) }
                    }) { Text("Start audit") }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(model, { model = it }, label = { Text("Model") }, singleLine = true, modifier = Modifier.weight(1.6f))
                    OutlinedTextField(counted, { counted = it }, label = { Text("Counted") }, singleLine = true, modifier = Modifier.width(120.dp))
                    Button(onClick = {
                        try {
                            require(auditId > 0) { "start an audit first" }
                            com.swamendu.cckhata.data.Audit.addLine(db, auditId, model,
                                counted.toDoubleOrNull() ?: 0.0, branch)
                            msg = "Counted " + model
                            model = ""; counted = ""
                            onChanged()
                        } catch (e: Exception) { msg = "Could not add: " + (e.message ?: e.toString()) }
                    }) { Text("Add count") }
                }
                if (msg.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(msg, fontSize = 14.sp, color = Muted)
                }
            }
        }
        if (tab == "qty") {
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(10.dp)) {
                if (lines.isEmpty()) Text("No counts yet for this audit", fontSize = 14.sp, color = Muted, modifier = Modifier.padding(8.dp))
                lines.forEach { l ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp)) {
                        Text(l.model, fontSize = 14.sp, modifier = Modifier.weight(2f))
                        Text("book " + l.bookQty.toInt(), fontSize = 14.sp, color = Muted, modifier = Modifier.width(100.dp))
                        Text("counted " + l.countedQty.toInt(), fontSize = 14.sp, modifier = Modifier.width(120.dp))
                        Text(if (l.variance == 0.0) "ok" else "variance " + l.variance.toInt(),
                            fontSize = 14.sp, color = if (l.variance == 0.0) ShopGreen else Bad,
                            modifier = Modifier.width(130.dp))
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Text("Past audits", fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Spacer(Modifier.height(6.dp))
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(10.dp)) {
                if (audits.isEmpty()) Text("None yet", fontSize = 14.sp, color = Muted, modifier = Modifier.padding(8.dp))
                audits.forEach { a ->
                    Row(Modifier.fillMaxWidth().clickable { auditId = a.id; onChanged() }
                        .padding(horizontal = 6.dp, vertical = 6.dp)) {
                        Text("#" + a.id, fontSize = 14.sp, modifier = Modifier.width(60.dp))
                        Text(a.date, fontSize = 14.sp, color = Muted, modifier = Modifier.width(110.dp))
                        Text(a.countedBy, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        Text(a.note, fontSize = 14.sp, color = Muted, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun ServerScreen(db: Db) {
    val hub = remember { Hub(db) }
    var running by remember { mutableStateOf(false) }
    var port by remember { mutableStateOf(Hub.DEFAULT_PORT) }
    var code by remember { mutableStateOf(hub.code) }
    var msg by remember { mutableStateOf("") }
    val addresses = remember { Hub.lanAddresses() }
    var modeCfg by remember { mutableStateOf(com.swamendu.cckhata.data.HubMode.load(db)) }
    var modeMsg by remember { mutableStateOf("") }

    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { hub.stop() }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Heading("Hub", "Phones on this shop's network talk to this PC, and only after the code is read out")
        Spacer(Modifier.height(14.dp))
        // Where the book lives decides what a phone must check, so the shop states it plainly
        // rather than discovering it when a phone will not connect.
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                Text("Where this hub runs", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { modeCfg = modeCfg.copy(mode = com.swamendu.cckhata.data.HubMode.LAN); modeMsg = "" },
                        modifier = Modifier.testTag("modeLan")
                    ) { Text(if (modeCfg.mode == com.swamendu.cckhata.data.HubMode.LAN) "● This counter PC" else "This counter PC") }
                    OutlinedButton(
                        onClick = { modeCfg = modeCfg.copy(mode = com.swamendu.cckhata.data.HubMode.HOSTED); modeMsg = "" },
                        modifier = Modifier.testTag("modeHosted")
                    ) { Text(if (modeCfg.hosted) "● A server" else "A server") }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    if (modeCfg.hosted)
                        "Phones reach this hub over the internet. The certificate comes from an authority, so a phone checks it the ordinary way - nothing is pinned."
                    else
                        "Phones reach this hub on the shop's own Wi-Fi. It signs its own certificate, so a phone pins the fingerprint it scanned.",
                    fontSize = 14.sp, color = Muted)
                if (modeCfg.hosted) {
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(modeCfg.hostName, { modeCfg = modeCfg.copy(hostName = it); modeMsg = "" },
                        label = { Text("Name phones dial, like shop.example.in") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("hostName"))
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(modeCfg.keystorePath, { modeCfg = modeCfg.copy(keystorePath = it); modeMsg = "" },
                        label = { Text("Certificate file, like /etc/cckhata/hub.p12") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("keystorePath"))
                    Spacer(Modifier.height(6.dp))
                    Text("Set CCKHATA_KEYSTORE_PASSWORD before starting - the password is not kept in a file.",
                        fontSize = 13.sp, color = Muted)
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            com.swamendu.cckhata.data.HubMode.save(db, modeCfg)
                            val p = com.swamendu.cckhata.data.HubMode.validate(modeCfg)
                            modeMsg = if (p.isEmpty()) "This is a complete setting." else p.first()
                        },
                        modifier = Modifier.testTag("modeSave")
                    ) { Text("Save this choice") }
                }
                if (modeMsg.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(modeMsg, fontSize = 14.sp, color = Warn)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = {
                        if (!running) {
                            try {
                                port = if (modeCfg.hosted) hub.startHosted(modeCfg) else hub.start(port)
                                running = true
                                msg = (if (modeCfg.hosted) "Serving at " + modeCfg.hostName + " on port " else "Listening on port ") + port
                            } catch (e: Exception) {
                                running = false
                                msg = "Could not start: " + (e.message ?: e.toString())
                            }
                        } else {
                            hub.stop(); running = false; msg = "Stopped"
                        }
                    }) { Text(if (running) "Disconnect" else "Connect") }

                    OutlinedButton(onClick = { code = hub.newCode() }) { Text("New pairing code") }
                }
                Spacer(Modifier.height(12.dp))
                Text(if (running) "RUNNING" else "STOPPED", fontWeight = FontWeight.Bold, fontSize = 14.sp,
                    color = if (running) ShopGreen else Muted)
                Spacer(Modifier.height(8.dp))
                Text("Pairing code", fontSize = 14.sp, color = Muted)
                Text(code.chunked(3).joinToString(" "), fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Ink)
                Spacer(Modifier.height(10.dp))

                // The phone scans this and learns the address, the port and the hub's fingerprint in
                // one go, so it never has to believe what the network tells it.
                run {
                    val pin = com.swamendu.cckhata.pc.Hub.pin()
                    val host = addresses.firstOrNull() ?: "127.0.0.1"
                    if (pin.isNotBlank()) {
                        val link = try {
                            val shownHost = com.swamendu.cckhata.data.HubMode.pairingHost(modeCfg, host)
                            com.swamendu.cckhata.data.PairPayload.uri(shownHost, port, "S01", pin, code,
                                modeCfg.trust)
                        } catch (e: Exception) { "" }
                        if (link.isNotBlank()) {
                            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                PairQrCanvas(link, 200)
                                Column(Modifier.weight(1f)) {
                                    Text("Scan this on the phone", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                    Text("It carries the address, the port, this hub's fingerprint and the code.",
                                        fontSize = 14.sp, color = Muted)
                                    Spacer(Modifier.height(6.dp))
                                    Text("Address " + host + ":" + port, fontSize = 14.sp)
                                    Text("Fingerprint " + pin, fontSize = 12.sp, color = Muted)
                                    Spacer(Modifier.height(4.dp))
                                    Text("Camera broken? Read out the six digits above.",
                                        fontSize = 14.sp, color = Muted)
                                    val left = com.swamendu.cckhata.pc.Hub.daysLeft()
                                    if (left > 0) Text("Certificate good for " + left + " more days",
                                        fontSize = 12.sp, color = Muted)
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                        }
                    } else {
                        Text("Connect first - the fingerprint appears once the hub has a key.",
                            fontSize = 14.sp, color = Muted)
                        Spacer(Modifier.height(10.dp))
                    }
                }
                Text("Port", fontSize = 14.sp, color = Muted)
                Text(port.toString(), fontSize = 14.sp)
                Spacer(Modifier.height(8.dp))
                Text("This PC answers on", fontSize = 14.sp, color = Muted)
                if (addresses.isEmpty()) Text("no network address found", fontSize = 14.sp, color = Warn)
                addresses.forEach { Text("http://" + it + ":" + port, fontSize = 14.sp) }
                Spacer(Modifier.height(8.dp))
                Text("Devices paired: " + hub.devices, fontSize = 14.sp)
                Text("The pairing code expires in " + (hub.pairing.remainingMs() / 60000) + " minute(s) " +
                     "and locks after five wrong tries.", fontSize = 14.sp, color = Muted)
                if (msg.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(msg, fontSize = 14.sp, color = Muted)
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                Text("What a phone can ask for", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Spacer(Modifier.height(6.dp))
                listOf(
                    "GET /health - open, no pairing, so a phone can find the hub",
                    "POST /pair with {\"code\":\"123456\"} - returns a token, once",
                    "GET /summary - needs the token; sales, cost, scheme, true margin",
                    "GET /bills - needs the token; the last fifty bills"
                ).forEach { Text("- " + it, fontSize = 14.sp, color = Muted) }
                Spacer(Modifier.height(8.dp))
                Text("Windows will ask whether to allow this app through the firewall the first time it " +
                     "listens. That prompt is expected. Nothing here is reachable from the internet.",
                    fontSize = 14.sp, color = Warn)
            }
        }
        Spacer(Modifier.height(14.dp))
        DoctorCard(hub, port, running)
        Spacer(Modifier.height(14.dp))
        DevicesCard(db, running)
    }
}

@Composable
private fun DoctorCard(hub: Hub, port: Int, running: Boolean) {
    var findings by remember { mutableStateOf<List<com.swamendu.cckhata.domain.Finding>>(emptyList()) }
    var advice by remember { mutableStateOf("") }
    var fwMsg by remember { mutableStateOf("") }

    ShopCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Text("Connection doctor", fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Text("When a phone cannot see this PC, press this before anything else.",
                fontSize = 14.sp, color = Muted)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = {
                    val f = Doctor.facts(hub, port)
                    findings = com.swamendu.cckhata.domain.diagnose(f)
                    advice = com.swamendu.cckhata.domain.verdict(f)
                }) { Text("Run checks") }

                OutlinedButton(onClick = { fwMsg = Doctor.allowThroughFirewall(port) }) {
                    Text("Allow through firewall")
                }
            }
            if (findings.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                findings.forEach { f ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                        Text(if (f.ok) "OK" else "NO", fontSize = 14.sp, fontWeight = FontWeight.Bold,
                            color = if (f.ok) ShopGreen else Bad, modifier = Modifier.width(40.dp))
                        Text(f.name, fontSize = 14.sp, modifier = Modifier.width(230.dp))
                        Text(f.advice, fontSize = 14.sp, color = Muted, modifier = Modifier.weight(1f))
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(advice, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Ink)
            }
            if (fwMsg.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(fwMsg, fontSize = 14.sp, color = Muted)
            }
        }
    }
}

@Composable
private fun DevicesCard(db: Db, running: Boolean) {
    var tick by remember { mutableStateOf(0) }
    val devices = remember(tick, running) { com.swamendu.cckhata.data.Devices.list(db) }
    ShopCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Paired devices", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                OutlinedButton(onClick = { tick++ }) { Text("Refresh") }
            }
            Spacer(Modifier.height(6.dp))
            if (devices.isEmpty()) {
                Text("No phone has paired yet. A phone reads the code above and posts it to /pair.",
                    fontSize = 14.sp, color = Muted)
            }
            devices.forEach { d ->
                val silentDays = if (d.lastSeenMs > 0L)
                    (System.currentTimeMillis() - d.lastSeenMs) / 86_400_000L else 999L
                val stale = com.swamendu.cckhata.data.DeviceTrust.isStale(d.lastSeenMs)
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(d.name, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Text(
                            d.role.label +
                                (if (d.lastSeenMs > 0L)
                                    "  ·  last seen " + (if (silentDays < 1L) "today" else silentDays.toString() + " day(s) ago")
                                 else "  ·  never seen"),
                            fontSize = 13.sp, color = Muted)
                        if (!d.revoked && stale) {
                            Text("Silent too long - this phone is already refused. Remove it and pair again.",
                                fontSize = 13.sp, color = Warn)
                        }
                    }
                    Text(
                        when {
                            d.revoked -> "removed"
                            stale -> "silent"
                            else -> "active"
                        },
                        fontSize = 14.sp,
                        color = when {
                            d.revoked -> Muted
                            stale -> Warn
                            else -> ShopGreen
                        },
                        modifier = Modifier.width(90.dp))
                    if (!d.revoked) {
                        OutlinedButton(onClick = {
                            com.swamendu.cckhata.data.Devices.revoke(db, d.id); tick++
                        }, modifier = Modifier.testTag("remove" + d.name)) { Text("Remove", fontSize = 14.sp) }
                    }
                }
            }
        }
    }
}

@Composable
fun LoginScreen(db: Db, dbPath: String = "", onLogin: (UserRow) -> Unit) {
    var name by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var err by remember { mutableStateOf("") }
    var showHealth by remember { mutableStateOf(false) }
    val firstRun = remember { Users.count(db) == 0 }

    if (showHealth) {
        HealthScreen(db, dbPath) { showHealth = false }
        return
    }

    Box(Modifier.fillMaxSize().background(Rail), contentAlignment = androidx.compose.ui.Alignment.Center) {
        ShopCard(Modifier.width(380.dp)) {
            Column(Modifier.padding(20.dp)) {
                Text("cc khata", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Ink)
                Text(
                    if (firstRun) "First run - create the owner of this shop"
                    else "Sign in",
                    fontSize = 14.sp, color = Muted
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(name, { name = it; err = "" }, label = { Text("Name") },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(pin, { pin = it; err = "" }, label = { Text("PIN") },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(12.dp))
                Button(onClick = {
                    try {
                        if (firstRun) {
                            val id = Users.create(db, name, pin, Role.OWNER)
                            onLogin(UserRow(id, name.trim(), Role.OWNER, true))
                        } else {
                            val u = Users.verify(db, name, pin)
                            if (u == null) err = "Wrong name or PIN" else onLogin(u)
                        }
                    } catch (e: Exception) {
                        err = e.message ?: e.toString()
                    }
                }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (firstRun) "Create the owner" else "Sign in")
                }
                if (err.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(err, fontSize = 14.sp, color = Bad)
                }
                if (firstRun) {
                    Spacer(Modifier.height(8.dp))
                    Text("The PIN is at least four digits. It is stored hashed, never as typed.",
                        fontSize = 14.sp, color = Muted)
                }
                Spacer(Modifier.height(12.dp))
                OutlinedButton(onClick = { showHealth = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("Something wrong? Run diagnostics", fontSize = 14.sp)
                }
                Text("Checks the database, the money arithmetic, invoice numbering and the pincode file - without signing in.",
                    fontSize = 14.sp, color = Muted)
            }
        }
    }
}

/** Runs every check the install can run about itself, and says what to do about a failure. */
@Composable
private fun HealthScreen(db: Db, dbPath: String, onClose: () -> Unit) {
    var report by remember { mutableStateOf<com.swamendu.cckhata.data.HealthReport?>(null) }
    var running by remember { mutableStateOf(true) }

    androidx.compose.runtime.LaunchedEffect(dbPath) {
        report = try {
            com.swamendu.cckhata.data.HealthCheck.run(db, dbPath, "1.0.0-PP7.10", "PP7.10")
        } catch (e: Exception) {
            com.swamendu.cckhata.data.HealthCheck.runRulesOnly()
        }
        running = false
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Diagnostics", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Ink)
                Text("Everything this install can check about itself", fontSize = 14.sp, color = Muted)
            }
            OutlinedButton(onClick = onClose) { Text("Back to sign in", fontSize = 14.sp) }
        }
        Spacer(Modifier.height(12.dp))

        val r = report
        if (running || r == null) {
            Text("Running the checks...", fontSize = 14.sp, color = Muted)
            return@Column
        }

        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                Text(
                    if (r.healthy) "Everything passed" else r.failed.toString() + " check(s) failed",
                    fontSize = 16.sp, fontWeight = FontWeight.Bold,
                    color = if (r.healthy) ShopGreen else Bad
                )
                Text(r.passed.toString() + " passed  ·  " + r.warned + " warning(s)  ·  " + r.checks.size + " checks run",
                    fontSize = 14.sp, color = Muted)
            }
        }

        Spacer(Modifier.height(10.dp))
        r.checks.groupBy { it.group }.forEach { (group, checks) ->
            ShopCard(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text(group, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    checks.forEach { c ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            Text(
                                when {
                                    c.ok -> "\u2713"
                                    c.warnOnly -> "!"
                                    else -> "\u2717"
                                },
                                fontSize = 14.sp, fontWeight = FontWeight.Bold,
                                color = when {
                                    c.ok -> ShopGreen
                                    c.warnOnly -> Warn
                                    else -> Bad
                                },
                                modifier = Modifier.width(28.dp)
                            )
                            Column(Modifier.weight(1f)) {
                                Text(c.name, fontSize = 14.sp)
                                Text(c.detail, fontSize = 14.sp, color = Muted)
                                if (!c.ok && c.fix.isNotBlank()) {
                                    Text("What to do: " + c.fix, fontSize = 14.sp, color = Warn)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UsersScreen(db: Db, reload: Int, me: UserRow, onChanged: () -> Unit) {
    val people = remember(reload) { Users.list(db) }
    var name by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var brand by remember { mutableStateOf("") }
    var roleFor by remember { mutableStateOf("") }
    var role by remember { mutableStateOf(Role.CASHIER) }
    var msg by remember { mutableStateOf("") }
    var ok by remember { mutableStateOf(true) }
    val mayManage = me.role.can(com.swamendu.cckhata.domain.Action.MANAGE_USERS)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Heading("People", "Who works here, and what each of them may do")
        Spacer(Modifier.height(12.dp))
        if (mayManage) {
            ShopCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(name, { name = it }, label = { Text("Name") },
                            singleLine = true, modifier = Modifier.weight(1.4f))
                        OutlinedTextField(pin, { pin = it }, label = { Text("PIN") },
                            singleLine = true, modifier = Modifier.width(120.dp))
                        OutlinedTextField(brand, { brand = it }, label = { Text("Brand (rep only)") },
                            singleLine = true, modifier = Modifier.width(170.dp).testTag("personBrand"))
                        Button(onClick = {
                            try {
                                Users.create(db, name, pin, role, brand = brand, who = me.name)
                                ok = true; msg = "Added " + name + (if (brand.isBlank()) "" else " for " + brand)
                                name = ""; pin = ""; brand = ""; onChanged()
                            } catch (e: Exception) {
                                ok = false; msg = "Could not add: " + (e.message ?: e.toString())
                            }
                        }) { Text("Add person") }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Role.entries.forEach { r ->
                            OutlinedButton(onClick = { role = r }) {
                                Text((if (role == r) "\u25CF " else "\u25CB ") + r.label, fontSize = 14.sp)
                            }
                        }
                    }
                    if (msg.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        OutcomeLine(msg, ok)
                    }

                    // a promotion is a change of authority, and the app records it like one
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(roleFor, { roleFor = it }, label = { Text("Change role of") },
                            singleLine = true, modifier = Modifier.weight(1.2f).testTag("roleFor"))
                        Button(
                            onClick = {
                                val p = people.firstOrNull { it.name.equals(roleFor.trim(), true) }
                                if (p == null) { ok = false; msg = "No one here is called " + roleFor }
                                else {
                                    val why = com.swamendu.cckhata.data.Users.setRole(db, p.id, role, me.name)
                                    ok = why == null
                                    msg = why ?: (p.name + " is now " + role.label)
                                    roleFor = ""
                                    onChanged()
                                }
                            },
                            modifier = Modifier.testTag("roleSave")
                        ) { Text("Set role") }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
        } else {
            ShopCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Text("Only the owner can add or remove people.", fontSize = 14.sp, color = Muted)
                }
            }
            Spacer(Modifier.height(14.dp))
        }
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(10.dp)) {
                people.forEach { p ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp)) {
                        Text(p.name, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        Text(p.role.label, fontSize = 14.sp, color = Muted, modifier = Modifier.width(180.dp))
                        Text(if (p.active) "active" else "left", fontSize = 14.sp,
                            color = if (p.active) ShopGreen else Muted, modifier = Modifier.width(80.dp))
                        // a brand changes: a rep moves to another company, or the shop takes one on.
                        // Setting it only at creation would leave the shop with no way to correct it.
                        if (mayManage) {
                            var b by remember(p.id, p.brand) { mutableStateOf(p.brand) }
                            OutlinedTextField(b, { b = it.uppercase() }, label = { Text("Brand") },
                                singleLine = true, modifier = Modifier.width(150.dp).testTag("brand" + p.id))
                            OutlinedButton(
                                onClick = {
                                    com.swamendu.cckhata.data.Users.setBrand(db, p.id, b, me.name)
                                    onChanged()
                                },
                                modifier = Modifier.testTag("brandSave" + p.id)
                            ) { Text("save", fontSize = 13.sp) }
                        } else {
                            Text(p.brand, fontSize = 13.sp, color = Muted, modifier = Modifier.width(150.dp))
                        }
                        if (mayManage && p.active && p.id != me.id) {
                            OutlinedButton(onClick = { Users.deactivate(db, p.id, me.name); onChanged() }) {
                                Text("deactivate", fontSize = 14.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UpdateCard(db: Db) {
    var msg by remember { mutableStateOf("") }
    var url by remember { mutableStateOf(com.swamendu.cckhata.data.Updates.url(db)) }

    ShopCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Text("Updates", fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Text("This build is " + APP_VERSION + ".", fontSize = 14.sp, color = Muted)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(url, { url = it }, label = { Text("Manifest address") },
                    singleLine = true, modifier = Modifier.weight(1f))
                Button(onClick = {
                    com.swamendu.cckhata.data.Updates.setUrl(db, url)
                    msg = if (url.isBlank()) "No address set - nothing to check."
                    else {
                        val body = Updater.fetch(url)
                        if (body == null) "Could not reach the manifest."
                        else {
                            val c = com.swamendu.cckhata.data.Updates.check(APP_VERSION, body)
                            when (c.decision) {
                                com.swamendu.cckhata.domain.UpdateDecision.AVAILABLE ->
                                    "Version " + (c.manifest?.version ?: "") + " is available: " +
                                        (c.manifest?.url ?: "")
                                com.swamendu.cckhata.domain.UpdateDecision.UP_TO_DATE ->
                                    "This is the newest build."
                                else -> "The manifest could not be read."
                            }
                        }
                    }
                }) { Text("Check now") }
            }
            if (msg.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(msg, fontSize = 14.sp, color = Ink)
            }
        }
    }
}

@Composable
private fun PriceListScreen(db: Db, reload: Int, onChanged: () -> Unit) {
    val rows = remember(reload) { com.swamendu.cckhata.data.PriceList.list(db) }
    var model by remember { mutableStateOf("") }
    var brand by remember { mutableStateOf("") }
    var variant by remember { mutableStateOf("") }
    var hsn by remember { mutableStateOf("") }
    var gst by remember { mutableStateOf("18") }
    var mrp by remember { mutableStateOf("") }
    var dp by remember { mutableStateOf("") }
    var mop by remember { mutableStateOf("") }
    var cash by remember { mutableStateOf("") }
    var card by remember { mutableStateOf("") }
    var finance by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    var ok by remember { mutableStateOf(true) }

    fun d(s: String): Double = s.trim().toDoubleOrNull() ?: 0.0

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Heading("Price list", "The landing price for each mode. A mode with no price charges the MOP.")
        Spacer(Modifier.height(12.dp))
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("Add or replace a model", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(model, { model = it }, label = { Text("Model") },
                        singleLine = true, modifier = Modifier.weight(1.6f))
                    OutlinedTextField(brand, { brand = it }, label = { Text("Brand") },
                        singleLine = true, modifier = Modifier.width(140.dp))
                    OutlinedTextField(variant, { variant = it }, label = { Text("Variant") },
                        singleLine = true, modifier = Modifier.width(120.dp))
                    OutlinedTextField(hsn, { hsn = it }, label = { Text("HSN") },
                        singleLine = true, modifier = Modifier.width(110.dp))
                    OutlinedTextField(gst, { gst = it }, label = { Text("GST %") },
                        singleLine = true, modifier = Modifier.width(90.dp))
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(mrp, { mrp = it }, label = { Text("MRP") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(dp, { dp = it }, label = { Text("DP") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(mop, { mop = it }, label = { Text("MOP") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(cash, { cash = it }, label = { Text("Cash") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(card, { card = it }, label = { Text("Card") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(finance, { finance = it }, label = { Text("Finance") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                Button(onClick = {
                    try {
                        com.swamendu.cckhata.data.PriceList.upsert(db, model, brand, variant, hsn,
                            d(gst), d(mrp), d(dp), d(mop), d(cash), d(card), d(finance))
                        ok = true; msg = "Saved " + model
                        model = ""; brand = ""; variant = ""; hsn = ""
                        mrp = ""; dp = ""; mop = ""; cash = ""; card = ""; finance = ""
                        onChanged()
                    } catch (e: Exception) {
                        ok = false; msg = "Could not save: " + (e.message ?: e.toString())
                    }
                }) { Text("Save price") }
                if (msg.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    OutcomeLine(msg, ok)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        var csv by remember { mutableStateOf("") }
        var report by remember { mutableStateOf("") }
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("Import a price list", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text("Paste rows as: model,brand,hsn,gst,mrp,dp,mop,cash,card,finance",
                    fontSize = 14.sp, color = Muted)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(csv, { csv = it }, label = { Text("Rows") },
                    modifier = Modifier.fillMaxWidth().height(120.dp))
                Spacer(Modifier.height(6.dp))
                Button(onClick = {
                    val r = com.swamendu.cckhata.data.PriceImport.into(db, csv)
                    report = "Imported " + r.imported + ", skipped " + r.skipped +
                        (if (r.problems.isEmpty()) "" else "  ·  " + r.problems.take(3).joinToString("; "))
                    if (r.imported > 0) { csv = ""; onChanged() }
                }) { Text("Import") }
                if (report.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(report, fontSize = 14.sp, color = Ink)
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(10.dp)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 5.dp)) {
                    Text("Model", fontSize = 14.sp, color = Muted, modifier = Modifier.weight(2f))
                    Text("Brand", fontSize = 14.sp, color = Muted, modifier = Modifier.width(110.dp))
                    Text("MRP", fontSize = 14.sp, color = Muted, modifier = Modifier.width(100.dp))
                    Text("DP", fontSize = 14.sp, color = Muted, modifier = Modifier.width(100.dp))
                    Text("MOP", fontSize = 14.sp, color = Muted, modifier = Modifier.width(100.dp))
                    Text("Cash", fontSize = 14.sp, color = Muted, modifier = Modifier.width(100.dp))
                    Text("Card", fontSize = 14.sp, color = Muted, modifier = Modifier.width(100.dp))
                    Text("Finance", fontSize = 14.sp, color = Muted, modifier = Modifier.width(100.dp))
                }
                if (rows.isEmpty()) {
                    Text("No prices yet. Add one above, or import a price list later.",
                        fontSize = 14.sp, color = Muted, modifier = Modifier.padding(8.dp))
                }
                rows.forEach { r ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp)) {
                        Text(r.label, fontSize = 14.sp, modifier = Modifier.weight(2f))
                        Text(r.brand, fontSize = 14.sp, color = Muted, modifier = Modifier.width(110.dp))
                        Text(com.swamendu.cckhata.domain.Paise(r.mrpPaise).format(), fontSize = 14.sp, modifier = Modifier.width(100.dp))
                        Text(com.swamendu.cckhata.domain.Paise(r.dpPaise).format(), fontSize = 14.sp, modifier = Modifier.width(100.dp))
                        Text(com.swamendu.cckhata.domain.Paise(r.mopPaise).format(), fontSize = 14.sp, modifier = Modifier.width(100.dp))
                        Text(com.swamendu.cckhata.domain.Paise(r.cashPaise).format(), fontSize = 14.sp, modifier = Modifier.width(100.dp))
                        Text(com.swamendu.cckhata.domain.Paise(r.cardPaise).format(), fontSize = 14.sp, modifier = Modifier.width(100.dp))
                        Text(com.swamendu.cckhata.domain.Paise(r.financePaise).format(), fontSize = 14.sp, modifier = Modifier.width(100.dp))
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        PriceDropsCard(db)
    }
}

@Composable
private fun PurchasesScreen(db: Db, reload: Int, onChanged: () -> Unit) {
    val owed = remember(reload) { com.swamendu.cckhata.data.Payables.outstanding(db) }
    val register = remember(reload) { com.swamendu.cckhata.data.Payables.register(db) }
    val payments = remember(reload) { com.swamendu.cckhata.data.Payables.payments(db) }
    var distributor by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf("NEFT") }
    var ref by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    var ok by remember { mutableStateOf(true) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Heading("Purchases", "What was received, and what is still owed to each distributor")
        Spacer(Modifier.height(12.dp))

        CoverageCard(db) { onChanged() }

        Spacer(Modifier.height(12.dp))
        ReturnsCard(db, reload, onChanged)

        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("Owed to distributors", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp)) {
                    Text("Distributor", fontSize = 14.sp, color = Muted, modifier = Modifier.weight(2f))
                    Text("Received", fontSize = 14.sp, color = Muted, modifier = Modifier.width(120.dp))
                    Text("Paid", fontSize = 14.sp, color = Muted, modifier = Modifier.width(120.dp))
                    Text("Balance", fontSize = 14.sp, color = Muted, modifier = Modifier.width(130.dp))
                    Text("Age", fontSize = 14.sp, color = Muted, modifier = Modifier.width(90.dp))
                }
                if (owed.isEmpty()) {
                    Text("Nothing received yet. Receive a distributor invoice first.",
                        fontSize = 14.sp, color = Muted, modifier = Modifier.padding(8.dp))
                }
                owed.forEach { d ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp)) {
                        Text(d.distributor, fontSize = 14.sp, modifier = Modifier.weight(2f))
                        Text(com.swamendu.cckhata.domain.Paise(d.billedPaise).format(), fontSize = 14.sp, modifier = Modifier.width(120.dp))
                        Text(com.swamendu.cckhata.domain.Paise(d.paidPaise).format(), fontSize = 14.sp, modifier = Modifier.width(120.dp))
                        Text(com.swamendu.cckhata.domain.Paise(d.balancePaise).format(), fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (d.balancePaise > 0) Warn else Success,
                            modifier = Modifier.width(130.dp))
                        Text(d.bucket, fontSize = 14.sp, color = Muted, modifier = Modifier.width(90.dp))
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        PurchaseEntryCard(db, reload, onChanged)

        Spacer(Modifier.height(12.dp))
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("Record a payment", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(distributor, { distributor = it }, label = { Text("Distributor") },
                        singleLine = true, modifier = Modifier.weight(1.6f))
                    OutlinedTextField(amount, { amount = it }, label = { Text("Amount") },
                        singleLine = true, modifier = Modifier.width(140.dp))
                    OutlinedTextField(mode, { mode = it }, label = { Text("Mode") },
                        singleLine = true, modifier = Modifier.width(120.dp))
                    OutlinedTextField(ref, { ref = it }, label = { Text("UTR / ref") },
                        singleLine = true, modifier = Modifier.weight(1f))
                    Button(onClick = {
                        try {
                            com.swamendu.cckhata.data.Payables.recordPayment(db, distributor,
                                amount.toDoubleOrNull() ?: 0.0, mode, ref)
                            ok = true; msg = "Paid " + amount + " to " + distributor
                            amount = ""; ref = ""
                            onChanged()
                        } catch (e: Exception) {
                            ok = false; msg = "Could not record: " + (e.message ?: e.toString())
                        }
                    }) { Text("Record") }
                }
                if (msg.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    OutcomeLine(msg, ok)
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(10.dp)) {
                Text("Purchase register", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp)) {
                    Text("Invoice", fontSize = 14.sp, color = Muted, modifier = Modifier.width(160.dp))
                    Text("Distributor", fontSize = 14.sp, color = Muted, modifier = Modifier.weight(2f))
                    Text("Date", fontSize = 14.sp, color = Muted, modifier = Modifier.width(110.dp))
                    Text("Total", fontSize = 14.sp, color = Muted, modifier = Modifier.width(130.dp))
                }
                if (register.isEmpty()) {
                    Text("No receipts yet", fontSize = 14.sp, color = Muted, modifier = Modifier.padding(8.dp))
                }
                register.forEach { g ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp)) {
                        Text(g.no, fontSize = 14.sp, modifier = Modifier.width(160.dp))
                        Text(g.distributor, fontSize = 14.sp, modifier = Modifier.weight(2f))
                        Text(g.date, fontSize = 14.sp, color = Muted, modifier = Modifier.width(110.dp))
                        Text(com.swamendu.cckhata.domain.Paise(g.totalPaise).format(), fontSize = 14.sp, modifier = Modifier.width(130.dp))
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(10.dp)) {
                Text("Payments made", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                if (payments.isEmpty()) {
                    Text("None yet", fontSize = 14.sp, color = Muted, modifier = Modifier.padding(8.dp))
                }
                payments.forEach { p ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp)) {
                        Text(p.distributor, fontSize = 14.sp, modifier = Modifier.weight(2f))
                        Text(p.mode, fontSize = 14.sp, color = Muted, modifier = Modifier.width(90.dp))
                        Text(p.ref, fontSize = 14.sp, color = Muted, modifier = Modifier.weight(1f))
                        Text(com.swamendu.cckhata.domain.Paise(p.amountPaise).format(), fontSize = 14.sp, modifier = Modifier.width(130.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun FinanceScreen(db: Db, reload: Int, onChanged: () -> Unit) {
    val rows = remember(reload) { com.swamendu.cckhata.data.Finance.list(db) }
    val sum = remember(reload) { com.swamendu.cckhata.data.Finance.summary(db) }
    var inv by remember { mutableStateOf("") }
    var buyer by remember { mutableStateOf("") }
    var lender by remember { mutableStateOf("") }
    var tenure by remember { mutableStateOf("9") }
    var financed by remember { mutableStateOf("") }
    var disbursed by remember { mutableStateOf("") }
    var settleInv by remember { mutableStateOf("") }
    var received by remember { mutableStateOf("") }
    var utr by remember { mutableStateOf("") }
    var bank by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    var ok by remember { mutableStateOf(true) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Heading("Finance", "A financed sale pays later, sometimes short. The shortfall is a cost.")
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Tile(Modifier.weight(1f), "Financed", com.swamendu.cckhata.domain.Paise(sum.financedPaise).format())
            Tile(Modifier.weight(1f), "Received", com.swamendu.cckhata.domain.Paise(sum.receivedPaise).format(), ShopGreen)
            Tile(Modifier.weight(1f), "Pending", com.swamendu.cckhata.domain.Paise(sum.pendingPaise).format(), Warn)
            Tile(Modifier.weight(1f), "Subsidy borne", com.swamendu.cckhata.domain.Paise(sum.subsidyPaise).format(),
                if (sum.subsidyPaise > 0) Warn else Success)
        }

        Spacer(Modifier.height(12.dp))
        // Rule 6, the settlement half: what each lender still owes, oldest bill first. The money was
        // moved off the customer and onto the lender's ledger in PP-19.5; this is where the shop
        // sees it and chases it.
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("Settlement queue", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text("What each lender still owes, oldest bill first.", fontSize = 14.sp, color = Muted)
                Spacer(Modifier.height(6.dp))
                val open = remember(reload) { rows.filter { !it.settled } }
                if (open.isEmpty()) {
                    Text("Every financed bill is settled.", fontSize = 14.sp, color = Success)
                } else {
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                        Text("Invoice", fontSize = 14.sp, color = Muted, modifier = Modifier.width(140.dp))
                        Text("Lender", fontSize = 14.sp, color = Muted, modifier = Modifier.weight(1f))
                        Text("Financed", fontSize = 14.sp, color = Muted, modifier = Modifier.width(110.dp), textAlign = TextAlign.End)
                        Text("Received", fontSize = 14.sp, color = Muted, modifier = Modifier.width(110.dp), textAlign = TextAlign.End)
                        Text("Still owed", fontSize = 14.sp, color = Muted, modifier = Modifier.width(110.dp), textAlign = TextAlign.End)
                        Text("Age", fontSize = 14.sp, color = Muted, modifier = Modifier.width(70.dp), textAlign = TextAlign.End)
                    }
                    val now = System.currentTimeMillis()
                    open.sortedBy { it.ms }.take(25).forEach { f ->
                        val owed = f.financedPaise - f.receivedPaise
                        val age = ((now - f.ms) / 86_400_000L).toInt()
                        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                            Text(f.inv.ifBlank { f.date }, fontSize = 14.sp, modifier = Modifier.width(140.dp))
                            Text(f.lender.ifBlank { "Finance company" }, fontSize = 14.sp, modifier = Modifier.weight(1f))
                            Text(com.swamendu.cckhata.domain.Paise(f.financedPaise).format(), fontSize = 14.sp,
                                modifier = Modifier.width(110.dp), textAlign = TextAlign.End)
                            Text(com.swamendu.cckhata.domain.Paise(f.receivedPaise).format(), fontSize = 14.sp,
                                modifier = Modifier.width(110.dp), textAlign = TextAlign.End)
                            Text(com.swamendu.cckhata.domain.Paise(owed).format(), fontSize = 14.sp,
                                color = if (age > 30) Warn else Ink,
                                modifier = Modifier.width(110.dp), textAlign = TextAlign.End)
                            Text(age.toString() + "d", fontSize = 14.sp,
                                color = if (age > 30) Warn else Muted,
                                modifier = Modifier.width(70.dp), textAlign = TextAlign.End)
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("Add a finance line", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(inv, { inv = it }, label = { Text("Invoice") }, singleLine = true, modifier = Modifier.weight(1.6f))
                    OutlinedTextField(buyer, { buyer = it }, label = { Text("Buyer") }, singleLine = true, modifier = Modifier.weight(1.2f))
                    OutlinedTextField(lender, { lender = it }, label = { Text("Lender") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(tenure, { tenure = it }, label = { Text("Tenure") }, singleLine = true, modifier = Modifier.width(100.dp))
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(financed, { financed = it }, label = { Text("Financed") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(disbursed, { disbursed = it }, label = { Text("Disbursed") }, singleLine = true, modifier = Modifier.weight(1f))
                    Button(onClick = {
                        try {
                            com.swamendu.cckhata.data.Finance.record(db, inv, buyer, "", lender,
                                tenure.toIntOrNull() ?: 0, "",
                                financed.toDoubleOrNull() ?: 0.0, disbursed.toDoubleOrNull() ?: 0.0)
                            ok = true; msg = "Added " + inv
                            inv = ""; buyer = ""; lender = ""; financed = ""; disbursed = ""
                            onChanged()
                        } catch (e: Exception) {
                            ok = false; msg = "Could not add: " + (e.message ?: e.toString())
                        }
                    }) { Text("Add") }
                }
                if (msg.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    OutcomeLine(msg, ok)
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("Settle a line", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text("The lender has paid. Enter what actually arrived; anything short is the shop's cost.",
                    fontSize = 14.sp, color = Muted)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(settleInv, { settleInv = it }, label = { Text("Invoice") },
                        singleLine = true, modifier = Modifier.weight(1.6f))
                    OutlinedTextField(received, { received = it }, label = { Text("Received") },
                        singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(utr, { utr = it }, label = { Text("UTR") },
                        singleLine = true, modifier = Modifier.width(170.dp))
                    OutlinedTextField(bank, { bank = it }, label = { Text("Bank") },
                        singleLine = true, modifier = Modifier.width(140.dp))
                    Button(onClick = {
                        try {
                            val row = rows.firstOrNull { it.inv.equals(settleInv.trim(), true) }
                                ?: throw IllegalStateException("no finance line for " + settleInv)
                            val err = com.swamendu.cckhata.data.Settlements.settle(db, listOf(row.ms), utr, bank,
                                com.swamendu.cckhata.data.Billing.today(), received.toDoubleOrNull() ?: 0.0)
                            if (err != null) { ok = false; msg = err }
                            else {
                                ok = true; msg = "Settled " + settleInv + " against " + utr
                                settleInv = ""; received = ""; utr = ""
                                onChanged()
                            }
                        } catch (e: Exception) {
                            ok = false; msg = "Could not settle: " + (e.message ?: e.toString())
                        }
                    }) { Text("Settle") }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(10.dp)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp)) {
                    Text("Invoice", fontSize = 14.sp, color = Muted, modifier = Modifier.width(160.dp))
                    Text("Buyer", fontSize = 14.sp, color = Muted, modifier = Modifier.weight(1.4f))
                    Text("Lender", fontSize = 14.sp, color = Muted, modifier = Modifier.weight(1f))
                    Text("Financed", fontSize = 14.sp, color = Muted, modifier = Modifier.width(120.dp))
                    Text("Received", fontSize = 14.sp, color = Muted, modifier = Modifier.width(120.dp))
                    Text("Status", fontSize = 14.sp, color = Muted, modifier = Modifier.width(100.dp))
                }
                if (rows.isEmpty()) {
                    Text("No finance lines yet", fontSize = 14.sp, color = Muted, modifier = Modifier.padding(8.dp))
                }
                rows.forEach { f ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp)) {
                        Text(f.inv, fontSize = 14.sp, modifier = Modifier.width(160.dp))
                        Text(f.buyer, fontSize = 14.sp, modifier = Modifier.weight(1.4f))
                        Text(f.lender, fontSize = 14.sp, color = Muted, modifier = Modifier.weight(1f))
                        Text(com.swamendu.cckhata.domain.Paise(f.financedPaise).format(), fontSize = 14.sp, modifier = Modifier.width(120.dp))
                        Text(com.swamendu.cckhata.domain.Paise(f.receivedPaise).format(), fontSize = 14.sp, modifier = Modifier.width(120.dp))
                        Text(f.status, fontSize = 14.sp,
                            color = if (f.settled) Success else Warn,
                            modifier = Modifier.width(100.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun MasterScreen(db: Db, reload: Int, onChanged: () -> Unit) {
    var tab by remember { mutableStateOf(0) }
    val brands = remember(reload) { com.swamendu.cckhata.data.Master.brands(db) }
    val categories = remember(reload) { com.swamendu.cckhata.data.Master.categories(db) }
    val models = remember(reload) { com.swamendu.cckhata.data.Master.models(db) }
    val dists = remember(reload) { com.swamendu.cckhata.data.Parties.distributors(db) }
    val vendors = remember(reload) { com.swamendu.cckhata.data.Parties.vendors(db) }
    val matrix = remember(reload) { com.swamendu.cckhata.data.Parties.matrix(db) }

    var brand by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("") }
    var mBrand by remember { mutableStateOf("") }
    var mCategory by remember { mutableStateOf("mobile") }
    var mName by remember { mutableStateOf("") }
    var mHsn by remember { mutableStateOf("") }
    var mGst by remember { mutableStateOf("18") }
    var mWarranty by remember { mutableStateOf("12") }
    var dName by remember { mutableStateOf("") }
    var dGstin by remember { mutableStateOf("") }
    var dPhone by remember { mutableStateOf("") }
    var dLimit by remember { mutableStateOf("") }
    var dDays by remember { mutableStateOf("") }
    var dBrands by remember { mutableStateOf("") }
    var vName by remember { mutableStateOf("") }
    var vPhone by remember { mutableStateOf("") }
    var vNote by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    var ok by remember { mutableStateOf(true) }

    fun inr(p: Long) = com.swamendu.cckhata.domain.Paise(p).format()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Heading("Catalogue", "Models, brands, distributors and vendors - the people and things behind every bill")

        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Models", "Brands", "Distributors", "Vendors").forEachIndexed { i, label ->
                OutlinedButton(onClick = { tab = i }) {
                    Text((if (tab == i) "\u25CF " else "\u25CB ") + label, fontSize = 14.sp)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        if (msg.isNotBlank()) {
            OutcomeLine(msg, ok)
            Spacer(Modifier.height(6.dp))
        }

        when (tab) {
            0 -> {
                ShopCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text("Add or replace a model", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(mBrand, { mBrand = it }, label = { Text("Brand") },
                                singleLine = true, modifier = Modifier.width(150.dp))
                            OutlinedTextField(mCategory, { mCategory = it }, label = { Text("Category") },
                                singleLine = true, modifier = Modifier.width(150.dp))
                            OutlinedTextField(mName, { mName = it }, label = { Text("Model") },
                                singleLine = true, modifier = Modifier.weight(1.6f))
                            OutlinedTextField(mHsn, { mHsn = it }, label = { Text("HSN") },
                                singleLine = true, modifier = Modifier.width(120.dp))
                            OutlinedTextField(mGst, { mGst = it }, label = { Text("GST %") },
                                singleLine = true, modifier = Modifier.width(100.dp))
                            OutlinedTextField(mWarranty, { mWarranty = it }, label = { Text("Warranty (m)") },
                                singleLine = true, modifier = Modifier.width(130.dp))
                            Button(onClick = {
                                try {
                                    com.swamendu.cckhata.data.Master.addModel(db, mBrand, mCategory, mName, mHsn,
                                        mGst.toDoubleOrNull() ?: 18.0, mWarranty.toIntOrNull() ?: 12)
                                    ok = true; msg = "Saved " + mBrand + " " + mName; mName = ""; mHsn = ""
                                    onChanged()
                                } catch (e: Exception) {
                                    ok = false; msg = "Could not save: " + (e.message ?: e.toString())
                                }
                            }) { Text("Save model") }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                ShopCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(10.dp)) {
                        Text("Product matrix - models per brand and category", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(6.dp))
                        if (matrix.isEmpty()) Text("No models yet.", fontSize = 14.sp, color = Muted)
                        matrix.forEach { (b, cats) ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                                Text(b, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(180.dp))
                                Text(cats.entries.joinToString("  ·  ") { it.key + " " + it.value },
                                    fontSize = 14.sp, color = Muted)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                ShopCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(10.dp)) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp)) {
                            Text("Brand", fontSize = 14.sp, color = Muted, modifier = Modifier.width(140.dp))
                            Text("Model", fontSize = 14.sp, color = Muted, modifier = Modifier.weight(2f))
                            Text("Category", fontSize = 14.sp, color = Muted, modifier = Modifier.width(120.dp))
                            Text("HSN", fontSize = 14.sp, color = Muted, modifier = Modifier.width(100.dp))
                            Text("GST", fontSize = 14.sp, color = Muted, modifier = Modifier.width(70.dp))
                            Text("Warranty", fontSize = 14.sp, color = Muted, modifier = Modifier.width(100.dp))
                        }
                        if (models.isEmpty()) {
                            Text("No models yet. Add a brand, then a model.", fontSize = 14.sp, color = Muted,
                                modifier = Modifier.padding(8.dp))
                        }
                        models.forEach { m ->
                            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp)) {
                                Text(m.brand, fontSize = 14.sp, modifier = Modifier.width(140.dp))
                                Text(m.name, fontSize = 14.sp, modifier = Modifier.weight(2f))
                                Text(m.category, fontSize = 14.sp, color = Muted, modifier = Modifier.width(120.dp))
                                Text(m.hsn, fontSize = 14.sp, color = Muted, modifier = Modifier.width(100.dp))
                                Text(m.gstRate.toInt().toString() + "%", fontSize = 14.sp, modifier = Modifier.width(70.dp))
                                Text(m.warrantyMonths.toString() + " months", fontSize = 14.sp, color = Muted,
                                    modifier = Modifier.width(100.dp))
                            }
                        }
                    }
                }
            }
            1 -> {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ShopCard(Modifier.weight(1f)) {
                        Column(Modifier.padding(12.dp)) {
                            Text("Brands", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedTextField(brand, { brand = it }, label = { Text("Brand") },
                                    singleLine = true, modifier = Modifier.weight(1f))
                                Button(onClick = {
                                    try {
                                        com.swamendu.cckhata.data.Master.addBrand(db, brand); brand = ""
                                        ok = true; msg = ""; onChanged()
                                    } catch (e: Exception) { ok = false; msg = e.message ?: "" }
                                }) { Text("Add") }
                            }
                            Spacer(Modifier.height(6.dp))
                            brands.forEach { Text("- " + it, fontSize = 14.sp) }
                        }
                    }
                    ShopCard(Modifier.weight(1f)) {
                        Column(Modifier.padding(12.dp)) {
                            Text("Categories", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedTextField(category, { category = it }, label = { Text("Category") },
                                    singleLine = true, modifier = Modifier.weight(1f))
                                Button(onClick = {
                                    try {
                                        com.swamendu.cckhata.data.Master.addCategory(db, category); category = ""
                                        ok = true; msg = ""; onChanged()
                                    } catch (e: Exception) { ok = false; msg = e.message ?: "" }
                                }) { Text("Add") }
                            }
                            Spacer(Modifier.height(6.dp))
                            categories.forEach { Text("- " + it, fontSize = 14.sp) }
                        }
                    }
                }
            }
            2 -> {
                ShopCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text("Add a distributor", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Text("Credit days default to what you already work on.",
                            fontSize = 14.sp, color = Muted)
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(dName, { dName = it }, label = { Text("Name") },
                                singleLine = true, modifier = Modifier.weight(1.6f))
                            OutlinedTextField(dGstin, { dGstin = it.uppercase().take(15) }, label = { Text("GSTIN") },
                                singleLine = true, modifier = Modifier.width(200.dp))
                            OutlinedTextField(dPhone, { dPhone = it }, label = { Text("Phone") },
                                singleLine = true, modifier = Modifier.width(160.dp))
                            OutlinedTextField(dLimit, { dLimit = it }, label = { Text("Credit limit") },
                                singleLine = true, modifier = Modifier.width(150.dp))
                            OutlinedTextField(dDays, { dDays = it }, label = { Text("Credit days") },
                                singleLine = true, modifier = Modifier.width(130.dp))
                            OutlinedTextField(dBrands, { dBrands = it }, label = { Text("Brands") },
                                singleLine = true, modifier = Modifier.weight(1f))
                            Button(onClick = {
                                try {
                                    com.swamendu.cckhata.data.Parties.addDistributor(db, dName, dGstin, dPhone, "",
                                        dLimit.toDoubleOrNull() ?: 0.0,
                                        dDays.toIntOrNull() ?: com.swamendu.cckhata.data.Parties.usualCreditDays(db),
                                        dBrands)
                                    ok = true; msg = "Saved " + dName
                                    dName = ""; dGstin = ""; dPhone = ""; dLimit = ""; dDays = ""; dBrands = ""
                                    onChanged()
                                } catch (e: Exception) {
                                    ok = false; msg = "Could not save: " + (e.message ?: e.toString())
                                }
                            }) { Text("Save") }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                ShopCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(10.dp)) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp)) {
                            Text("Name", fontSize = 14.sp, color = Muted, modifier = Modifier.weight(2f))
                            Text("GSTIN", fontSize = 14.sp, color = Muted, modifier = Modifier.width(200.dp))
                            Text("Phone", fontSize = 14.sp, color = Muted, modifier = Modifier.width(160.dp))
                            Text("Credit limit", fontSize = 14.sp, color = Muted, modifier = Modifier.width(150.dp))
                            Text("Days", fontSize = 14.sp, color = Muted, modifier = Modifier.width(80.dp))
                        }
                        if (dists.isEmpty()) {
                            Text("No distributors yet.", fontSize = 14.sp, color = Muted, modifier = Modifier.padding(8.dp))
                        }
                        dists.forEach { d ->
                            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp)) {
                                Text(d.name, fontSize = 14.sp, modifier = Modifier.weight(2f))
                                Text(d.gstin, fontSize = 14.sp, color = Muted, modifier = Modifier.width(200.dp))
                                Text(d.phone, fontSize = 14.sp, color = Muted, modifier = Modifier.width(160.dp))
                                Text(inr(d.creditLimitPaise), fontSize = 14.sp, modifier = Modifier.width(150.dp))
                                Text(d.creditDays.toString(), fontSize = 14.sp, modifier = Modifier.width(80.dp))
                            }
                        }
                    }
                }
            }
            else -> {
                ShopCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text("Add a vendor", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Text("They take the phones you trade in. Not distributors - they supply no new stock.",
                            fontSize = 14.sp, color = Muted)
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(vName, { vName = it }, label = { Text("Name") },
                                singleLine = true, modifier = Modifier.weight(1.6f))
                            OutlinedTextField(vPhone, { vPhone = it }, label = { Text("Phone") },
                                singleLine = true, modifier = Modifier.width(180.dp))
                            OutlinedTextField(vNote, { vNote = it }, label = { Text("Note") },
                                singleLine = true, modifier = Modifier.weight(1f))
                            Button(onClick = {
                                try {
                                    com.swamendu.cckhata.data.Parties.addVendor(db, vName, vPhone, vNote)
                                    ok = true; msg = "Saved " + vName
                                    vName = ""; vPhone = ""; vNote = ""
                                    onChanged()
                                } catch (e: Exception) {
                                    ok = false; msg = "Could not save: " + (e.message ?: e.toString())
                                }
                            }) { Text("Save") }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                ShopCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(10.dp)) {
                        if (vendors.isEmpty()) {
                            Text("No vendors yet.", fontSize = 14.sp, color = Muted, modifier = Modifier.padding(8.dp))
                        }
                        vendors.forEach { v ->
                            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp)) {
                                Text(v.name, fontSize = 14.sp, modifier = Modifier.weight(2f))
                                Text(v.phone, fontSize = 14.sp, color = Muted, modifier = Modifier.width(180.dp))
                                Text(v.note, fontSize = 14.sp, color = Muted, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SerialScreen(db: Db, reload: Int) {
    var query by remember { mutableStateOf("") }
    var hit by remember { mutableStateOf<com.swamendu.cckhata.data.SerialHit?>(null) }
    var loose by remember { mutableStateOf<List<com.swamendu.cckhata.data.SerialHit>>(emptyList()) }
    var warranty by remember { mutableStateOf<String?>(null) }
    var searched by remember { mutableStateOf(false) }
    val recent = remember(reload) { com.swamendu.cckhata.data.Serials.recent(db, 40) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Heading("Serial lookup", "Type an IMEI to see where the handset came from and who took it")
        Spacer(Modifier.height(12.dp))
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(query, { query = it }, label = { Text("IMEI or serial") },
                        singleLine = true, modifier = Modifier.weight(1f))
                    Button(onClick = {
                        searched = true
                        val exact = com.swamendu.cckhata.data.Serials.find(db, query)
                        hit = exact
                        loose = if (exact == null) com.swamendu.cckhata.data.Serials.findLoose(db, query) else emptyList()
                        warranty = exact?.let { com.swamendu.cckhata.data.Serials.warrantyEndsOn(db, it) }
                    }) { Text("Find") }
                }
                Spacer(Modifier.height(10.dp))
                val h = hit
                if (h != null) {
                    Text(h.model, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Ink)
                    Text(h.serial, fontSize = 14.sp, color = Muted)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(30.dp)) {
                        Column {
                            Text("STATUS", fontSize = 14.sp, color = Muted)
                            Text(if (h.sold) "Sold" else "In stock", fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (h.sold) Warn else Success)
                        }
                        Column {
                            Text("BILL", fontSize = 14.sp, color = Muted)
                            Text(if (h.inv.isBlank()) "-" else h.inv, fontSize = 14.sp)
                        }
                        Column {
                            Text("BUYER", fontSize = 14.sp, color = Muted)
                            Text(if (h.buyer.isBlank()) "-" else h.buyer + (if (h.phone.isBlank()) "" else "  " + h.phone), fontSize = 14.sp)
                        }
                        Column {
                            Text("COST", fontSize = 14.sp, color = Muted)
                            Text(com.swamendu.cckhata.domain.Paise(h.costPaise).format(), fontSize = 14.sp)
                        }
                        Column {
                            Text("WARRANTY TO", fontSize = 14.sp, color = Muted)
                            Text(warranty ?: "-", fontSize = 14.sp)
                        }
                    }
                } else if (searched) {
                    Text(
                        if (loose.isEmpty()) "No handset with that serial."
                        else loose.size.toString() + " possible matches - type more digits.",
                        fontSize = 14.sp, color = Warn
                    )
                    loose.take(5).forEach { l ->
                        Text("- " + l.serial + "  " + l.model + "  " + l.status, fontSize = 14.sp, color = Muted)
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(10.dp)) {
                Text("Recently handled", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp)) {
                    Text("Serial", fontSize = 14.sp, color = Muted, modifier = Modifier.width(180.dp))
                    Text("Model", fontSize = 14.sp, color = Muted, modifier = Modifier.weight(1.6f))
                    Text("Status", fontSize = 14.sp, color = Muted, modifier = Modifier.width(100.dp))
                    Text("Bill", fontSize = 14.sp, color = Muted, modifier = Modifier.width(170.dp))
                    Text("Buyer", fontSize = 14.sp, color = Muted, modifier = Modifier.weight(1f))
                }
                if (recent.isEmpty()) {
                    Text("No handsets yet. Receive stock first.", fontSize = 14.sp, color = Muted,
                        modifier = Modifier.padding(8.dp))
                }
                recent.forEach { r ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp)) {
                        Text(r.serial, fontSize = 14.sp, modifier = Modifier.width(180.dp))
                        Text(r.model, fontSize = 14.sp, modifier = Modifier.weight(1.6f))
                        Text(if (r.sold) "Sold" else "In stock", fontSize = 14.sp,
                            color = if (r.sold) Warn else Success, modifier = Modifier.width(100.dp))
                        Text(if (r.inv.isBlank()) "-" else r.inv, fontSize = 14.sp, color = Muted,
                            modifier = Modifier.width(170.dp))
                        Text(if (r.buyer.isBlank()) "-" else r.buyer, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun ReportScreen(db: Db, reload: Int) {
    var period by remember { mutableStateOf(0) }
    val to = remember { dayStart(1) }
    val from = remember(period) {
        when (period) {
            0 -> dayStart(0)
            1 -> dayStart(-6)
            else -> dayStart(-29)
        }
    }
    val s = remember(reload, period) { com.swamendu.cckhata.data.SalesReport.summary(db, from, to) }
    val days = remember(reload, period) { com.swamendu.cckhata.data.SalesReport.byDay(db, from, to) }
    val mix = com.swamendu.cckhata.data.SalesReport.paymentMix(s)

    fun inr(p: Long) = com.swamendu.cckhata.domain.Paise(p).format()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Heading("Sales report", "What was sold, what tax it carried, and how it was paid")
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Today", "Last 7 days", "Last 30 days").forEachIndexed { i, label ->
                OutlinedButton(onClick = { period = i }) {
                    Text((if (period == i) "\u25CF " else "\u25CB ") + label, fontSize = 14.sp)
                }
            }
        }
        Spacer(Modifier.height(12.dp))

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Tile(Modifier.weight(1f), "Sales", inr(s.salesPaise))
            Tile(Modifier.weight(1f), "Bills", s.bills.toString())
            Tile(Modifier.weight(1f), "Average bill", inr(s.averagePaise), Color(0xFF1565C0))
            Tile(Modifier.weight(1f), "Tax", inr(s.taxPaise), Warn)
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Tile(Modifier.weight(1f), "Taxable", inr(s.taxablePaise))
            Tile(Modifier.weight(1f), "CGST", inr(s.cgstPaise))
            Tile(Modifier.weight(1f), "SGST", inr(s.sgstPaise))
            Tile(Modifier.weight(1f), "IGST", inr(s.igstPaise))
        }

        Spacer(Modifier.height(12.dp))
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("How it was paid", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                mix.forEach { (label, amount) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                        Text(label, fontSize = 14.sp, modifier = Modifier.width(120.dp))
                        Text(inr(amount), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(10.dp)) {
                Text("Day by day", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp)) {
                    Text("Day", fontSize = 14.sp, color = Muted, modifier = Modifier.width(160.dp))
                    Text("Bills", fontSize = 14.sp, color = Muted, modifier = Modifier.width(90.dp))
                    Text("Tax", fontSize = 14.sp, color = Muted, modifier = Modifier.width(140.dp))
                    Text("Sales", fontSize = 14.sp, color = Muted, modifier = Modifier.weight(1f))
                }
                if (days.isEmpty()) {
                    Text("Nothing sold in this period.", fontSize = 14.sp, color = Muted,
                        modifier = Modifier.padding(8.dp))
                }
                days.forEach { d ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp)) {
                        Text(d.day, fontSize = 14.sp, modifier = Modifier.width(160.dp))
                        Text(d.bills.toString(), fontSize = 14.sp, modifier = Modifier.width(90.dp))
                        Text(inr(d.taxPaise), fontSize = 14.sp, color = Muted, modifier = Modifier.width(140.dp))
                        Text(inr(d.salesPaise), fontSize = 14.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
fun OnboardingScreen(db: Db, onDone: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var gstin by remember { mutableStateOf("") }
    var prefix by remember { mutableStateOf("S01") }
    var phone by remember { mutableStateOf("") }
    var err by remember { mutableStateOf("") }
    val state = com.swamendu.cckhata.domain.stateFromGstin(gstin)

    Box(Modifier.fillMaxSize().background(Rail), contentAlignment = androidx.compose.ui.Alignment.Center) {
        ShopCard(Modifier.width(560.dp)) {
            Column(Modifier.padding(20.dp)) {
                Text("Set up this shop", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Ink)
                Text("The GSTIN decides the State, and the State decides the tax on every bill.",
                    fontSize = 14.sp, color = Muted)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(name, { name = it; err = "" }, label = { Text("Shop name") },
                    singleLine = true, modifier = Modifier.fillMaxWidth().testTag("setupName"))
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(address, { address = it; err = "" }, label = { Text("Address") },
                    singleLine = true, modifier = Modifier.fillMaxWidth().testTag("setupAddress"))
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(gstin, { gstin = it.uppercase().take(15); err = "" },
                        label = { Text("GSTIN") }, singleLine = true, modifier = Modifier.weight(2f).testTag("setupGstin"))
                    OutlinedTextField(phone, { phone = it }, label = { Text("Phone") },
                        singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(prefix, { prefix = it.uppercase().take(3); err = "" },
                        label = { Text("Invoice prefix") }, singleLine = true, modifier = Modifier.width(150.dp).testTag("setupPrefix"))
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    if (state == null) "Enter the 15-character GSTIN"
                    else "State " + state + " - " + com.swamendu.cckhata.domain.stateName(state),
                    fontSize = 14.sp,
                    color = if (state == null) Muted else ShopGreen
                )
                Spacer(Modifier.height(12.dp))
                Button(onClick = {
                    try {
                        com.swamendu.cckhata.data.Onboarding.setup(db, com.swamendu.cckhata.data.ShopSetup(
                            name = name, address = address, gstin = gstin, state = state ?: "",
                            invoicePrefix = prefix, phone = phone
                        ))
                        onDone()
                    } catch (e: Exception) {
                        err = e.message ?: e.toString()
                    }
                }, modifier = Modifier.fillMaxWidth().testTag("setupSave")) { Text("Save and start") }
                if (err.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(err, fontSize = 14.sp, color = Bad)
                }
            }
        }
    }
}

@Composable
private fun LedgerScreen(db: Db, reload: Int, onChanged: () -> Unit) {
    var tab by remember { mutableStateOf(0) }
    var party by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var debit by remember { mutableStateOf(true) }
    var msg by remember { mutableStateOf("") }
    var ok by remember { mutableStateOf(true) }

    val accounts = remember(reload) { com.swamendu.cckhata.data.Ledger.accounts(db) }
    val entries = remember(reload) { com.swamendu.cckhata.data.Ledger.entries(db) }
    val total = accounts.sumOf { it.netPaise }

    fun inr(p: Long) = com.swamendu.cckhata.domain.Paise(p).format()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Heading("Ledger", "The khata, the receivable total, and any bill left open")

        Spacer(Modifier.height(10.dp))
        // Section 16(2): credit already claimed is taken back if the distributor is not paid within
        // 180 days of the invoice. This is the countdown, oldest invoice first.
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                Text("Input credit clock", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text("Pay a distributor's invoice within 180 days or the GST credit on it is taken " +
                     "back. Days left, oldest first.", fontSize = 14.sp, color = Muted)
                Spacer(Modifier.height(6.dp))
                val clock = remember(reload) { com.swamendu.cckhata.data.ItcClock.unpaid(db) }
                if (clock.isEmpty()) {
                    Text("No distributor invoice is waiting.", fontSize = 14.sp, color = Success)
                } else {
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                        Text("Invoice", fontSize = 14.sp, color = Muted, modifier = Modifier.width(140.dp))
                        Text("Distributor", fontSize = 14.sp, color = Muted, modifier = Modifier.weight(1f))
                        Text("GST at stake", fontSize = 14.sp, color = Muted,
                            modifier = Modifier.width(120.dp), textAlign = TextAlign.End)
                        Text("Days left", fontSize = 14.sp, color = Muted,
                            modifier = Modifier.width(100.dp), textAlign = TextAlign.End)
                    }
                    clock.take(20).forEach { inv ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                            Text(inv.no.ifBlank { inv.date }, fontSize = 14.sp, modifier = Modifier.width(140.dp))
                            Text(inv.distributor.ifBlank { "-" }, fontSize = 14.sp, modifier = Modifier.weight(1f))
                            Text("\u20B9" + inr(inv.gstPaise / 100.0), fontSize = 14.sp,
                                modifier = Modifier.width(120.dp), textAlign = TextAlign.End)
                            Text(
                                when {
                                    inv.expired -> "expired"
                                    else -> inv.daysLeft.toString()
                                },
                                fontSize = 14.sp, fontWeight = if (inv.urgent || inv.expired) FontWeight.Bold else FontWeight.Normal,
                                color = if (inv.expired) Bad else if (inv.urgent) Warn else Muted,
                                modifier = Modifier.width(100.dp), textAlign = TextAlign.End)
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        // Rule 9: the customer's choice comes first, the shop's second, and oldest-first only when
        // neither has chosen. So this suggests, the operator confirms, and the log remembers.
        var allocParty by remember { mutableStateOf("") }
        var allocInv by remember { mutableStateOf("") }
        var allocAmount by remember { mutableStateOf("") }
        var allocMsg by remember { mutableStateOf("") }
        var allocOk by remember { mutableStateOf(true) }
        val openBills = remember(reload, allocParty) {
            if (allocParty.isBlank()) emptyList()
            else com.swamendu.cckhata.data.Allocation.openBills(db, allocParty)
        }
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                Text("Apply a payment", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text("The customer's choice comes first, your choice second, oldest first only if " +
                     "nobody chose. Pick the bill.", fontSize = 14.sp, color = Muted)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(allocParty, { allocParty = it; allocInv = "" },
                        label = { Text("Customer name or phone") }, singleLine = true,
                        modifier = Modifier.weight(1.4f).testTag("allocParty"))
                    Button(
                        onClick = {
                            val oldest = com.swamendu.cckhata.data.Allocation.suggestOldest(db, allocParty)
                            if (oldest == null) {
                                allocOk = false; allocMsg = "No open bill for " + allocParty
                            } else {
                                allocInv = oldest.inv
                                allocAmount = (oldest.balancePaise / 100.0).toString()
                                allocOk = true
                                allocMsg = "Oldest is " + oldest.inv + " - confirm and apply"
                            }
                        },
                        modifier = Modifier.testTag("allocOldest")
                    ) { Text("Suggest oldest") }
                }
                if (openBills.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    openBills.forEach { b ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                            Text(b.inv, fontSize = 14.sp, modifier = Modifier.width(150.dp))
                            Text(b.date, fontSize = 14.sp, color = Muted, modifier = Modifier.width(110.dp))
                            Text(b.ageDays.toString() + "d", fontSize = 14.sp, color = Muted,
                                modifier = Modifier.width(60.dp), textAlign = TextAlign.End)
                            Text(com.swamendu.cckhata.domain.Paise(b.balancePaise).format(), fontSize = 14.sp,
                                modifier = Modifier.weight(1f), textAlign = TextAlign.End)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(allocInv, { allocInv = it }, label = { Text("Bill") },
                            singleLine = true, modifier = Modifier.weight(1.4f).testTag("allocInv"))
                        OutlinedTextField(allocAmount, { allocAmount = it }, label = { Text("Amount") },
                            singleLine = true, modifier = Modifier.width(140.dp).testTag("allocAmount"))
                        Button(
                            onClick = {
                                try {
                                    val paise = Math.round((allocAmount.toDoubleOrNull() ?: 0.0) * 100)
                                    com.swamendu.cckhata.data.Allocation.apply(db, allocInv, paise, "counter",
                                        "Payment received")
                                    allocOk = true
                                    allocMsg = "Applied to " + allocInv + " - receipt shows this bill"
                                    allocInv = ""; allocAmount = ""
                                    onChanged()
                                } catch (e: Exception) {
                                    allocOk = false
                                    allocMsg = "Not applied: " + (e.message ?: e.toString())
                                }
                            },
                            modifier = Modifier.testTag("allocApply")
                        ) { Text("Apply") }
                    }
                }
                if (allocMsg.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    OutcomeLine(allocMsg, allocOk)
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                Text("Oldest unpaid bills", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text("Bill by bill, oldest first - what a CA reads when he asks how old the udhaar is.",
                    fontSize = 14.sp, color = Muted)
                Spacer(Modifier.height(6.dp))
                val unpaid = remember(reload) {
                    db.query("""SELECT inv, date, buyer, bphone, IFNULL(balance,0) AS bal, ms
                                FROM bills WHERE IFNULL(cancelled,0)=0 AND IFNULL(quote,0)=0
                                  AND IFNULL(balance,0) > 0 ORDER BY ms LIMIT 40""")
                        .map { it }
                }
                if (unpaid.isEmpty()) {
                    Text("Every bill is settled.", fontSize = 14.sp, color = Success)
                } else {
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                        Text("Invoice", fontSize = 14.sp, color = Muted, modifier = Modifier.width(150.dp))
                        Text("Date", fontSize = 14.sp, color = Muted, modifier = Modifier.width(110.dp))
                        Text("Buyer", fontSize = 14.sp, color = Muted, modifier = Modifier.weight(1f))
                        Text("Age", fontSize = 14.sp, color = Muted, modifier = Modifier.width(70.dp),
                            textAlign = TextAlign.End)
                        Text("Still owed", fontSize = 14.sp, color = Muted, modifier = Modifier.width(120.dp),
                            textAlign = TextAlign.End)
                    }
                    val now = System.currentTimeMillis()
                    unpaid.forEach { r ->
                        val age = ((now - ((r["ms"] as? Number)?.toLong() ?: now)) / 86_400_000L).toInt()
                        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                            Text((r["inv"] as? String) ?: "", fontSize = 14.sp, modifier = Modifier.width(150.dp))
                            Text((r["date"] as? String) ?: "", fontSize = 14.sp, modifier = Modifier.width(110.dp))
                            Text(((r["buyer"] as? String) ?: "").ifBlank { "Walk-in" }, fontSize = 14.sp,
                                modifier = Modifier.weight(1f))
                            Text(age.toString() + "d", fontSize = 14.sp,
                                color = if (age > 90) Bad else if (age > 30) Warn else Muted,
                                modifier = Modifier.width(70.dp), textAlign = TextAlign.End)
                            Text("\u20B9" + inr(((r["bal"] as? Number)?.toLong() ?: 0L) / 100.0), fontSize = 14.sp,
                                modifier = Modifier.width(120.dp), textAlign = TextAlign.End)
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text("Outstanding", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Row(Modifier.fillMaxWidth()) {
                    Text("Total receivable", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Ink,
                        modifier = Modifier.weight(1f))
                    Text(inr(total), fontSize = 15.sp, fontWeight = FontWeight.Bold,
                        color = if (total >= 0) ShopGreen else Bad)
                }
                Text("Manual khata entries, plus any bill that was not paid in full",
                    fontSize = 14.sp, color = Muted)
            }
        }

        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Accounts", "Matrix", "Day book").forEachIndexed { i, label ->
                OutlinedButton(onClick = { tab = i }) {
                    Text((if (tab == i) "\u25CF " else "\u25CB ") + label, fontSize = 14.sp)
                }
            }
        }
        Spacer(Modifier.height(10.dp))

        if (tab == 2) {
            ShopCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(10.dp)) {
                    Text("Day book - " + entries.size + " entries", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    if (entries.isEmpty()) {
                        Text("Nothing has moved yet.", fontSize = 14.sp, color = Muted,
                            modifier = Modifier.padding(8.dp))
                    }
                    entries.forEach { e ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text(e.party, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                Text(e.date + (if (e.note.isBlank()) "" else "  ·  " + e.note),
                                    fontSize = 14.sp, color = Muted)
                            }
                            Text(if (e.debit) "OWES" else "PAID", fontSize = 14.sp,
                                color = if (e.debit) Bad else ShopGreen, modifier = Modifier.width(70.dp))
                            Text(inr(e.amtPaise), fontSize = 14.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier.width(140.dp))
                            OutlinedButton(onClick = {
                                com.swamendu.cckhata.data.Ledger.remove(db, e.id); onChanged()
                            }) { Text("x", fontSize = 14.sp) }
                        }
                    }
                }
            }
        } else {
            ShopCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(10.dp)) {
                    Text("Parties", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp)) {
                        Text("Party", fontSize = 14.sp, color = Muted, modifier = Modifier.weight(2f))
                        if (tab == 1) {
                            Text("Bills", fontSize = 14.sp, color = Muted, modifier = Modifier.width(130.dp))
                            Text("Khata", fontSize = 14.sp, color = Muted, modifier = Modifier.width(130.dp))
                        }
                        Text("Net", fontSize = 14.sp, color = Muted, modifier = Modifier.width(150.dp))
                    }
                    if (accounts.isEmpty()) {
                        Text("No party owes anything.", fontSize = 14.sp, color = Muted,
                            modifier = Modifier.padding(8.dp))
                    }
                    accounts.forEach { a ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp)) {
                            Column(Modifier.weight(2f)) {
                                Text(a.party, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                if (tab == 0) {
                                    Text("bills " + inr(a.billsPaise) + "  ·  khata " + inr(a.khataPaise),
                                        fontSize = 14.sp, color = Muted)
                                }
                            }
                            if (tab == 1) {
                                Text(inr(a.billsPaise), fontSize = 14.sp, modifier = Modifier.width(130.dp))
                                Text(inr(a.khataPaise), fontSize = 14.sp, modifier = Modifier.width(130.dp))
                            }
                            Text(inr(a.netPaise), fontSize = 14.sp, fontWeight = FontWeight.Bold,
                                color = if (a.netPaise >= 0) ShopGreen else Bad,
                                modifier = Modifier.width(150.dp))
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("Add entry", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(party, { party = it }, label = { Text("Party") },
                        singleLine = true, modifier = Modifier.weight(1.6f))
                    OutlinedTextField(amount, { amount = it }, label = { Text("Amount") },
                        singleLine = true, modifier = Modifier.width(150.dp))
                    OutlinedTextField(note, { note = it }, label = { Text("Note") },
                        singleLine = true, modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { debit = true }) {
                        Text((if (debit) "\u25CF " else "") + "OWES (DEBIT)", fontSize = 14.sp)
                    }
                    OutlinedButton(onClick = { debit = false }) {
                        Text((if (!debit) "\u25CF " else "") + "PAID (CREDIT)", fontSize = 14.sp)
                    }
                    Button(onClick = {
                        try {
                            com.swamendu.cckhata.data.Ledger.add(db, party, amount.toDoubleOrNull() ?: 0.0, debit, note)
                            ok = true; msg = "Added " + party
                            party = ""; amount = ""; note = ""
                            onChanged()
                        } catch (e: Exception) {
                            ok = false; msg = "Could not add: " + (e.message ?: e.toString())
                        }
                    }) { Text("Add") }
                }
                if (msg.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    OutcomeLine(msg, ok)
                }
            }
        }
    }
}





/**
 * The Tally export, with the shop's own company and ledger names.
 *
 * Tally matches names exactly, so a wrong company name means a file that imports nowhere. The
 * period is the financial year the app is looking through, not the calendar year.
 */
@Composable
private fun TallyCard(db: Db, reload: Int) {
    var msg by remember { mutableStateOf("") }
    var ok by remember { mutableStateOf(true) }
    var company by remember(reload) { mutableStateOf(com.swamendu.cckhata.data.TallyPrefs.company(db)) }
    var salesLedger by remember(reload) {
        mutableStateOf(com.swamendu.cckhata.data.TallyPrefs.ledgers(db).sales)
    }
    val scope = rememberCoroutineScope()
    val now = remember(reload) { System.currentTimeMillis() }
    val fy = remember(reload) { com.swamendu.cckhata.data.FiscalYear.of(now) }
    val from = remember(reload) { com.swamendu.cckhata.data.FiscalYear.start(fy) }
    val to = remember(reload) { com.swamendu.cckhata.data.FiscalYear.end(fy) }

    ShopCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text("For Tally", fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text("Sales and purchase vouchers this year, in Tally's own import format. " +
                "Import in Tally with Gateway of Tally, Import Data.", fontSize = 14.sp, color = Muted)
            Spacer(Modifier.height(8.dp))

            OutlinedTextField(
                value = company,
                onValueChange = { company = it; com.swamendu.cckhata.data.TallyPrefs.setCompany(db, it) },
                label = { Text("Company name, exactly as Tally shows it", fontSize = 14.sp) },
                singleLine = true,
                textStyle = TextStyle(fontSize = 14.sp),
                modifier = Modifier.fillMaxWidth().testTag("tallyCompany")
            )
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = salesLedger,
                onValueChange = { salesLedger = it; com.swamendu.cckhata.data.TallyPrefs.setSalesLedger(db, it) },
                label = { Text("Sales ledger name", fontSize = 14.sp) },
                singleLine = true,
                textStyle = TextStyle(fontSize = 14.sp),
                modifier = Modifier.fillMaxWidth().testTag("tallySales")
            )

            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    scope.launch {
                        try {
                            val name = com.swamendu.cckhata.data.TallyPrefs.company(db)
                            if (name.isBlank()) { msg = "Add the company name first"; ok = false; return@launch }
                            val dir = java.io.File(System.getProperty("user.home"), "cc-khata-tally")
                            if (!dir.exists()) dir.mkdirs()
                            val f = java.io.File(dir, "sales-" + fy + ".xml")
                            val led = com.swamendu.cckhata.data.TallyPrefs.ledgers(db)
                            withContext(Dispatchers.IO) {
                                com.swamendu.cckhata.data.TallyExport.writeSales(db, f, name, from, to, led)
                            }
                            msg = "Written to " + f.absolutePath; ok = true
                        } catch (e: Exception) { msg = "Could not: " + (e.message ?: ""); ok = false }
                    }
                }, modifier = Modifier.testTag("tallySalesExport")) { Text("Sales vouchers", fontSize = 14.sp) }

                OutlinedButton(onClick = {
                    scope.launch {
                        try {
                            val name = com.swamendu.cckhata.data.TallyPrefs.company(db)
                            if (name.isBlank()) { msg = "Add the company name first"; ok = false; return@launch }
                            val dir = java.io.File(System.getProperty("user.home"), "cc-khata-tally")
                            if (!dir.exists()) dir.mkdirs()
                            val f = java.io.File(dir, "purchases-" + fy + ".xml")
                            val led = com.swamendu.cckhata.data.TallyPrefs.ledgers(db)
                            withContext(Dispatchers.IO) {
                                com.swamendu.cckhata.data.TallyExport.writePurchases(db, f, name, fy, led)
                            }
                            msg = "Written to " + f.absolutePath; ok = true
                        } catch (e: Exception) { msg = "Could not: " + (e.message ?: ""); ok = false }
                    }
                }, modifier = Modifier.testTag("tallyPurchaseExport")) { Text("Purchase vouchers", fontSize = 14.sp) }

                OutlinedButton(onClick = {
                    scope.launch {
                        try {
                            val name = com.swamendu.cckhata.data.TallyPrefs.company(db)
                            if (name.isBlank()) { msg = "Add the company name first"; ok = false; return@launch }
                            val dir = java.io.File(System.getProperty("user.home"), "cc-khata-tally")
                            if (!dir.exists()) dir.mkdirs()
                            val f = java.io.File(dir, "notes-" + fy + ".xml")
                            val led = com.swamendu.cckhata.data.TallyPrefs.ledgers(db)
                            withContext(Dispatchers.IO) {
                                com.swamendu.cckhata.data.TallyExport.writeNotes(db, f, name, from, to, led)
                            }
                            msg = "Written to " + f.absolutePath; ok = true
                        } catch (e: Exception) { msg = "Could not: " + (e.message ?: ""); ok = false }
                    }
                }, modifier = Modifier.testTag("tallyNotesExport")) { Text("Credit and debit notes", fontSize = 14.sp) }
            }

            if (msg.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(msg, fontSize = 14.sp, color = if (ok) Success else Warn)
            }
        }
    }
}

/**
 * The book as an accountant reads it: a trial balance that must net to zero, and the journal
 * behind it.
 */
@Composable
private fun JournalCard(db: Db, reload: Int) {
    var msg by remember { mutableStateOf("") }
    var ok by remember { mutableStateOf(true) }
    val scope = rememberCoroutineScope()
    val now = remember(reload) { System.currentTimeMillis() }
    val from = remember(reload) { com.swamendu.cckhata.data.FiscalYear.start(
        com.swamendu.cckhata.data.FiscalYear.of(now)) }
    val to = remember(reload) { com.swamendu.cckhata.data.FiscalYear.end(
        com.swamendu.cckhata.data.FiscalYear.of(now)) }
    val tb = remember(reload) { com.swamendu.cckhata.data.Journal.trialBalance(db, from, to) }
    val net = tb.sumOf { it.netPaise }
    val debit = tb.sumOf { it.debitPaise }

    ShopCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text("Trial balance", fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text("Every bill and challan as a balanced entry. The two sides must agree, or the book is not a book a CA will accept.",
                fontSize = 14.sp, color = Muted)
            Spacer(Modifier.height(8.dp))

            tb.take(8).forEach { b ->
                Row(Modifier.fillMaxWidth()) {
                    Text(b.ledger, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    Text(rupees(b.debitPaise), fontSize = 14.sp, modifier = Modifier.width(90.dp),
                        textAlign = TextAlign.End)
                    Text(rupees(b.creditPaise), fontSize = 14.sp, modifier = Modifier.width(90.dp),
                        textAlign = TextAlign.End)
                }
            }
            if (tb.size > 8) Text("and " + (tb.size - 8) + " more ledgers", fontSize = 14.sp, color = Muted)

            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth()) {
                Text("Total", fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text(rupees(debit), fontSize = 14.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.width(90.dp), textAlign = TextAlign.End)
                Text(rupees(debit), fontSize = 14.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.width(90.dp), textAlign = TextAlign.End)
            }
            Text(if (net == 0L) "The book balances." else "It does NOT balance: " + rupees(net),
                fontSize = 14.sp, color = if (net == 0L) Success else Warn)

            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = {
                scope.launch {
                    try {
                        val dir = java.io.File(System.getProperty("user.home"), "cc-khata-books")
                        if (!dir.exists()) dir.mkdirs()
                        val f = java.io.File(dir, "journal-" + com.swamendu.cckhata.data.Billing.today()
                            .replace("/", "-") + ".csv")
                        withContext(Dispatchers.IO) {
                            com.swamendu.cckhata.data.Journal.writeCsv(db, f, from, to)
                        }
                        msg = "Written to " + f.absolutePath; ok = true
                    } catch (e: Exception) { msg = "Could not: " + (e.message ?: ""); ok = false }
                }
            }, modifier = Modifier.testTag("writeJournal")) { Text("Write the journal (CSV)", fontSize = 14.sp) }

            if (msg.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(msg, fontSize = 14.sp, color = if (ok) Success else Warn)
            }
        }
    }
}

@Composable
private fun ReportsScreen(db: Db, reload: Int, onChanged: () -> Unit) {
    var offset by remember { mutableStateOf(0) }
    var note by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    var ok by remember { mutableStateOf(true) }
    var csvOut by remember { mutableStateOf("") }

    val now = remember { System.currentTimeMillis() }
    val start = remember(offset) { com.swamendu.cckhata.data.Reports.monthStart(now, offset) }
    val end = remember(offset) { com.swamendu.cckhata.data.Reports.monthEnd(now, offset) }
    val r = remember(reload, offset) { com.swamendu.cckhata.data.Reports.month(db, start, end) }
    val trend = remember(reload) { com.swamendu.cckhata.data.Reports.trend(db, 6) }
    val peak = trend.maxOfOrNull { it.second } ?: 0L

    fun inr(p: Long) = com.swamendu.cckhata.domain.Paise(p).format()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Heading("Reports", "The month at a glance: sales, tax, profit, expenses and the exports")

        Spacer(Modifier.height(12.dp))
        JournalCard(db, reload)

        Spacer(Modifier.height(12.dp))
        TallyCard(db, reload)

        WorkbookCard(db)

        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            OutlinedButton(onClick = { offset -= 1 }) { Text("\u2039  Prev", fontSize = 14.sp) }
            Text("   " + com.swamendu.cckhata.data.Reports.monthLabel(start) + "   ",
                fontSize = 14.sp, fontWeight = FontWeight.Bold)
            OutlinedButton(onClick = { if (offset < 0) offset += 1 }) { Text("Next  \u203a", fontSize = 14.sp) }
        }

        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Tile(Modifier.weight(1f), "Bills", r.bills.toString())
            Tile(Modifier.weight(1f), "Sales (incl. tax)", inr(r.salesPaise))
            Tile(Modifier.weight(1f), "Taxable value", inr(r.taxablePaise))
            Tile(Modifier.weight(1f), "Total tax", inr(r.taxPaise), Warn)
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Tile(Modifier.weight(1f), "CGST", inr(r.cgstPaise))
            Tile(Modifier.weight(1f), "SGST", inr(r.sgstPaise))
            Tile(Modifier.weight(1f), "IGST", inr(r.igstPaise))
            Tile(Modifier.weight(1f), "Net (profit - expenses)", inr(r.netPaise),
                if (r.netPaise >= 0) ShopGreen else Bad)
        }
        if (r.creditNoteCount > 0) {
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Tile(Modifier.weight(1f), "Credit notes issued", r.creditNoteCount.toString(), Warn)
                Tile(Modifier.weight(1f), "Less credit notes", "\u2212" + inr(r.creditNoteTaxablePaise), Warn)
                Tile(Modifier.weight(1f), "Net taxable value", inr(r.netTaxablePaise))
                Tile(Modifier.weight(1f), "Net tax payable", inr(r.netTaxPaise), Warn)
            }
        }

        Spacer(Modifier.height(12.dp))
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("B2B / B2C", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                    Text("B2B (buyer GSTIN)", fontSize = 14.sp, modifier = Modifier.weight(1f))
                    Text(r.b2bCount.toString() + " bills  " + inr(r.b2bPaise), fontSize = 14.sp)
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                    Text("B2C", fontSize = 14.sp, modifier = Modifier.weight(1f))
                    Text(r.b2cCount.toString() + " bills  " + inr(r.b2cPaise), fontSize = 14.sp)
                }
            }
        }

        if (r.rates.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            ShopCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text("Rate-wise", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    r.rates.forEach { b ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                            Text("GST " + b.rate.toInt() + "%", fontSize = 14.sp, modifier = Modifier.width(110.dp))
                            Text(inr(b.taxablePaise) + "  tax " + inr(b.taxPaise), fontSize = 14.sp)
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("Profit and expenses", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                    Text("Gross profit (taxable - cost)", fontSize = 14.sp, modifier = Modifier.weight(1f))
                    Text(inr(r.profitPaise), fontSize = 14.sp)
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                    Text("Expenses", fontSize = 14.sp, modifier = Modifier.weight(1f))
                    Text(inr(r.expensePaise), fontSize = 14.sp)
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                    Text("Net", fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text(inr(r.netPaise), fontSize = 14.sp, fontWeight = FontWeight.Bold,
                        color = if (r.netPaise >= 0) ShopGreen else Bad)
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(note, { note = it }, label = { Text("Expense note") },
                        singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(amount, { amount = it }, label = { Text("Amount") },
                        singleLine = true, modifier = Modifier.width(140.dp))
                    Button(onClick = {
                        try {
                            com.swamendu.cckhata.data.Reports.addExpense(db, note, amount.toDoubleOrNull() ?: 0.0)
                            ok = true; msg = "Added " + note; note = ""; amount = ""; onChanged()
                        } catch (e: Exception) {
                            ok = false; msg = "Could not add: " + (e.message ?: e.toString())
                        }
                    }) { Text("Add expense") }
                }
                if (msg.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    OutcomeLine(msg, ok)
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("Export", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text("CSV carries this month's bills: invoice, date, buyer, taxable, tax, total, profit.",
                    fontSize = 14.sp, color = Muted)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        try {
                            val csv = com.swamendu.cckhata.data.Reports.csv(db, start, end)
                            val f = java.io.File(System.getProperty("java.io.tmpdir"),
                                "cc-khata-bills-" + com.swamendu.cckhata.data.Reports.monthLabel(start).replace(" ", "") + ".csv")
                            f.writeText(csv)
                            csvOut = f.absolutePath
                            ok = true; msg = "Wrote " + csv.trim().lines().size.minus(1) + " bills"
                        } catch (e: Exception) {
                            ok = false; msg = "Could not export: " + (e.message ?: e.toString())
                        }
                    }) { Text("Export CSV (this month)") }
                }
                if (csvOut.isNotBlank()) Text(csvOut, fontSize = 14.sp, color = Muted)
            }
        }

        Spacer(Modifier.height(12.dp))
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("Sales trend - last 6 months", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth().height(90.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.Bottom) {
                    trend.forEach { (label, v) ->
                        Column(Modifier.weight(1f), horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
                            val h = if (peak <= 0) 2 else ((v.toDouble() / peak) * 60).toInt().coerceAtLeast(2)
                            Box(Modifier.fillMaxWidth().height(h.dp).background(ShopGreen.copy(alpha = 0.75f)))
                            Spacer(Modifier.height(3.dp))
                            Text(label.take(3), fontSize = 14.sp, color = Muted)
                        }
                    }
                }
            }
        }
    }
}

@Composable
/** Not private: a test types into it to prove the settings screen is wired up. */
fun ShopSettingsScreen(db: Db, reload: Int, who: String, onChanged: () -> Unit) {
    val shop = remember(reload) { com.swamendu.cckhata.data.ShopSettings.load(db) }
    var name by remember(shop) { mutableStateOf(shop?.name ?: "") }
    var address by remember(shop) { mutableStateOf(shop?.address ?: "") }
    var address2 by remember(shop) { mutableStateOf(shop?.address2 ?: "") }
    var landmark by remember(shop) { mutableStateOf(shop?.landmark ?: "") }
    var pincode by remember(shop) { mutableStateOf(shop?.pincode ?: "") }
    var phone by remember(shop) { mutableStateOf(shop?.phone ?: "") }
    var email by remember(shop) { mutableStateOf(shop?.email ?: "") }
    var gstin by remember(shop) { mutableStateOf(shop?.gstin ?: "") }
    var state by remember(shop) { mutableStateOf(shop?.state ?: "") }
    var upi by remember(shop) { mutableStateOf(shop?.upi ?: "") }
    var bank by remember(shop) { mutableStateOf(shop?.bank ?: "") }
    var ifsc by remember(shop) { mutableStateOf(shop?.ifsc ?: "") }
    var jurisdiction by remember(shop) { mutableStateOf(shop?.jurisdiction ?: "") }
    var tax by remember(shop) { mutableStateOf((shop?.defaultTax ?: 18.0).toString()) }
    var msg by remember { mutableStateOf("") }
    var ok by remember { mutableStateOf(true) }
    val counts = remember(reload) { com.swamendu.cckhata.data.ShopSettings.tableCounts(db) }
    val changes = remember(reload) { com.swamendu.cckhata.data.ShopSettings.changes(db, 20) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Heading("Settings", "The shop itself, what is in this database, and who changed what")
        Spacer(Modifier.height(12.dp))

        BranchesCard(db) { onChanged() }

        Spacer(Modifier.height(12.dp))
        QrSwitchCard(db) { onChanged() }
        InvoiceTemplateCard(db) { onChanged() }
        ScanGuardCard(db) { onChanged() }

        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                Text("Business", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(name, { name = it }, label = { Text("Firm name") },
                        singleLine = true, modifier = Modifier.weight(2f).testTag("shopName"))
                    OutlinedTextField(gstin, { gstin = it.uppercase().take(15) }, label = { Text("GSTIN") },
                        singleLine = true, modifier = Modifier.weight(1.4f).testTag("shopGstin"))
                    OutlinedTextField(state, { state = it.take(2) }, label = { Text("State code") },
                        singleLine = true, modifier = Modifier.width(130.dp))
                    OutlinedTextField(tax, { tax = it }, label = { Text("Default tax %") },
                        singleLine = true, modifier = Modifier.width(150.dp))
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(address, { address = it }, label = { Text("Address line 1") },
                        singleLine = true, modifier = Modifier.weight(2f))
                    OutlinedTextField(address2, { address2 = it }, label = { Text("Address line 2") },
                        singleLine = true, modifier = Modifier.weight(2f))
                    OutlinedTextField(landmark, { landmark = it }, label = { Text("Landmark") },
                        singleLine = true, modifier = Modifier.weight(1.4f))
                    OutlinedTextField(pincode, { pincode = it.filter { c -> c.isDigit() }.take(6) },
                        label = { Text("Pincode") }, singleLine = true, modifier = Modifier.width(130.dp))
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(phone, { phone = it }, label = { Text("Phone") },
                        singleLine = true, modifier = Modifier.width(180.dp))
                    OutlinedTextField(email, { email = it }, label = { Text("Email") },
                        singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(upi, { upi = it }, label = { Text("UPI ID (for the payment QR)") },
                        singleLine = true, modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(bank, { bank = it }, label = { Text("Bank name and account") },
                        singleLine = true, modifier = Modifier.weight(2f))
                    OutlinedTextField(ifsc, { ifsc = it.uppercase().take(11) }, label = { Text("IFSC") },
                        singleLine = true, modifier = Modifier.width(180.dp))
                    OutlinedTextField(jurisdiction, { jurisdiction = it }, label = { Text("Jurisdiction") },
                        singleLine = true, modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = {
                        try {
                            val changed = com.swamendu.cckhata.data.ShopSettings.save(db, com.swamendu.cckhata.data.Shop(
                                code = shop?.code ?: "S01", name = name, address = address, address2 = address2,
                                landmark = landmark, pincode = pincode, phone = phone, email = email,
                                gstin = gstin, state = state, upi = upi, bank = bank, ifsc = ifsc,
                                jurisdiction = jurisdiction, defaultTax = tax.toDoubleOrNull() ?: 18.0,
                                invoicePrefix = shop?.invoicePrefix ?: "S01"
                            ), who = who)
                            ok = true; msg = if (changed) "Saved - and recorded in the change log" else "Nothing changed"
                            onChanged()
                        } catch (e: Exception) {
                            ok = false; msg = "Could not save: " + (e.message ?: e.toString())
                        }
                    }, modifier = Modifier.testTag("shopSave")) { Text("Save") }
                    if (msg.isNotBlank()) {
                        OutcomeLine(msg, ok)
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("What is in this database", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                counts.chunked(5).forEach { row ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        row.forEach { (t, n) ->
                            Column(Modifier.weight(1f)) {
                                Text(t, fontSize = 14.sp, color = Muted)
                                Text(n.toString(), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        repeat(5 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("Change log", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text("Append-only: nothing here is ever edited or deleted.",
                    fontSize = 14.sp, color = Muted)
                Spacer(Modifier.height(6.dp))
                if (changes.isEmpty()) {
                    Text("Nothing recorded yet.", fontSize = 14.sp, color = Muted, modifier = Modifier.padding(6.dp))
                }
                changes.forEach { c ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                        Text(c.who.ifBlank { "-" }, fontSize = 14.sp, modifier = Modifier.width(140.dp))
                        Text(c.action, fontSize = 14.sp, color = Muted, modifier = Modifier.width(120.dp))
                        Text(c.detail, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        ImportCard(db, onChanged)
    }
}

@Composable
private fun DeveloperScreen(db: Db, reload: Int, who: String, dbPath: String, onChanged: () -> Unit) {
    val d = remember(reload) { com.swamendu.cckhata.data.Maintenance.diagnostics(db, dbPath, "1.0.0-PP7.9", "PP7.9") }
    val changes = remember(reload) { com.swamendu.cckhata.data.ShopSettings.changes(db, 20) }
    var confirmTxn by remember { mutableStateOf("") }
    var confirmAll by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    var ok by remember { mutableStateOf(true) }

    fun kb(b: Long) = String.format(java.util.Locale.ENGLISH, "%.1f MB", b / 1_048_576.0)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Heading("Diagnostics", "What this install is, what is in it, and the two guarded resets")

        RepairCard(db) { onChanged() }

        Spacer(Modifier.height(12.dp))
        ChangeLogCard(db)

        Spacer(Modifier.height(12.dp))
        TrailCard(db)

        Spacer(Modifier.height(12.dp))
        CrashCard(java.io.File(dbPath).absoluteFile.parentFile ?: java.io.File("."))

        Spacer(Modifier.height(12.dp))
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                Text("This install", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                listOf(
                    "Version" to d.version,
                    "Stage" to d.stage,
                    "Database" to d.dbPath,
                    "Database size" to kb(d.dbBytes),
                    "Free disk" to kb(d.freeDiskBytes),
                    "Java" to d.javaVersion,
                    "Machine" to d.os
                ).forEach { (k, v) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                        Text(k, fontSize = 14.sp, color = Muted, modifier = Modifier.width(160.dp))
                        Text(v, fontSize = 14.sp)
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("Row counts", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                d.counts.chunked(5).forEach { row ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        row.forEach { (t, n) ->
                            Column(Modifier.weight(1f)) {
                                Text(t, fontSize = 14.sp, color = Muted)
                                Text(n.toString(), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        repeat(5 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("Clear transactions", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text("Deletes bills, stock, purchases, ledger, expenses, claims, trade-ins and loans. " +
                    "The shop, its people, its catalogue and its parties stay. The invoice series is never reset.",
                    fontSize = 14.sp, color = Muted)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(confirmTxn, { confirmTxn = it }, label = { Text("Type DELETE") },
                        singleLine = true, modifier = Modifier.width(240.dp))
                    Button(onClick = {
                        try {
                            val n = com.swamendu.cckhata.data.Maintenance.wipeTransactions(db, who, confirmTxn)
                            ok = true; msg = "Cleared " + n + " rows"; confirmTxn = ""; onChanged()
                        } catch (e: Exception) {
                            ok = false; msg = "Not cleared: " + (e.message ?: e.toString())
                        }
                    }) { Text("Clear transactions") }
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("Total reset", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text("Deletes everything, including the shop, its people and the PIN. The app goes back to a fresh install.",
                    fontSize = 14.sp, color = Bad)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(confirmAll, { confirmAll = it }, label = { Text("Type DELETE EVERYTHING") },
                        singleLine = true, modifier = Modifier.width(300.dp))
                    Button(onClick = {
                        try {
                            val n = com.swamendu.cckhata.data.Maintenance.wipeEverything(db, who, confirmAll)
                            ok = true; msg = "Deleted " + n + " rows - restart the app"; confirmAll = ""; onChanged()
                        } catch (e: Exception) {
                            ok = false; msg = "Not deleted: " + (e.message ?: e.toString())
                        }
                    }) { Text("Delete everything") }
                }
                if (msg.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    OutcomeLine(msg, ok)
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        ShopCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("Change log", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                if (changes.isEmpty()) {
                    Text("Nothing recorded yet.", fontSize = 14.sp, color = Muted, modifier = Modifier.padding(6.dp))
                }
                changes.forEach { c ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                        Text(c.who.ifBlank { "-" }, fontSize = 14.sp, modifier = Modifier.width(140.dp))
                        Text(c.action, fontSize = 14.sp, color = Muted, modifier = Modifier.width(180.dp))
                        Text(c.detail, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun StockAdjustCard(db: Db, who: String, reload: Int, onChanged: () -> Unit) {
    var model by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    var ok by remember { mutableStateOf(true) }
    val history = remember(reload) { com.swamendu.cckhata.data.StockAdjust.history(db, 10) }

    fun apply(delta: Int) {
        try {
            com.swamendu.cckhata.data.StockAdjust.apply(db, model, delta, reason, who)
            ok = true; msg = (if (delta > 0) "+" else "") + delta + " of " + model + "  ·  " + reason
            reason = ""
            onChanged()
        } catch (e: Exception) {
            ok = false; msg = "Could not adjust: " + (e.message ?: e.toString())
        }
    }

    ShopCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text("Adjust the count", fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text("A miscount is corrected here, never by editing a number. Every change carries a reason and your name.",
                fontSize = 14.sp, color = Muted)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(model, { model = it }, label = { Text("Model") },
                    singleLine = true, modifier = Modifier.width(260.dp))
                com.swamendu.cckhata.data.StockAdjust.REASONS.forEach { r ->
                    OutlinedButton(onClick = { reason = r }) {
                        Text((if (reason == r) "\u25CF " else "") + r, fontSize = 14.sp)
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { apply(-1) }) { Text("\u2212 1", fontSize = 14.sp) }
                Button(onClick = { apply(+1) }) { Text("+ 1", fontSize = 14.sp) }
                if (msg.isNotBlank()) OutcomeLine(msg, ok)
            }
            if (history.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Text("Recent adjustments", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Muted)
                history.forEach { h ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                        Text(h.model, fontSize = 14.sp, modifier = Modifier.width(220.dp))
                        Text((if (h.delta > 0) "+" else "") + h.delta, fontSize = 14.sp,
                            color = if (h.delta > 0) ShopGreen else Bad, modifier = Modifier.width(50.dp))
                        Text(h.reason, fontSize = 14.sp, color = Muted, modifier = Modifier.weight(1f))
                        Text(h.by.ifBlank { "-" }, fontSize = 14.sp, color = Muted, modifier = Modifier.width(120.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun PriceHistoryCard(db: Db, reload: Int) {
    var sku by remember { mutableStateOf("") }
    var shown by remember { mutableStateOf("") }
    val periods = remember(reload, shown) {
        if (shown.isBlank()) emptyList() else com.swamendu.cckhata.data.PriceHistory.history(db, shown)
    }
    val now = remember(reload, shown) {
        if (shown.isBlank()) null else com.swamendu.cckhata.data.PriceHistory.priceOn(db, shown)
    }

    fun inr(p: Long) = com.swamendu.cckhata.domain.Paise(p).format()

    ShopCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text("Price history", fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text("A new price closes the old one the day before. Nothing is overwritten, so an old bill can always be explained.",
                fontSize = 14.sp, color = Muted)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(sku, { sku = it }, label = { Text("Model") },
                    singleLine = true, modifier = Modifier.width(280.dp))
                Button(onClick = { shown = com.swamendu.cckhata.data.PriceList.skuOf(sku) }) { Text("Show history") }
            }
            val p = now
            if (shown.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                if (p == null) {
                    Text("No dated price for $shown.", fontSize = 14.sp, color = Muted)
                } else {
                    Text("In force now:  MOP " + inr(p.mopPaise) + "   Cash " + inr(p.cashPaise) +
                        "   Card " + inr(p.cardPaise) + "   Finance " + inr(p.financePaise),
                        fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Success)
                }
                periods.forEach { h ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                        Text(if (h.open) "open" else "closed", fontSize = 14.sp,
                            color = if (h.open) ShopGreen else Muted, modifier = Modifier.width(60.dp))
                        Text(java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale.ENGLISH)
                            .format(java.util.Date(h.validFrom)), fontSize = 14.sp, modifier = Modifier.width(100.dp))
                        Text(inr(h.mopPaise), fontSize = 14.sp, modifier = Modifier.width(110.dp))
                        Text(inr(h.cashPaise), fontSize = 14.sp, modifier = Modifier.width(110.dp))
                        Text(h.source, fontSize = 14.sp, color = Muted)
                    }
                }
            }
        }
    }
}

@Composable
private fun HsnRateCard(db: Db, reload: Int, onChanged: () -> Unit) {
    var hsn by remember { mutableStateOf("") }
    var rate by remember { mutableStateOf("18") }
    var note by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    var ok by remember { mutableStateOf(true) }
    val current = remember(reload) { com.swamendu.cckhata.data.HsnRates.current(db) }
    val now = remember { System.currentTimeMillis() }
    val unrated = remember(reload) {
        com.swamendu.cckhata.data.HsnRates.unratedCodes(db,
            com.swamendu.cckhata.data.Reports.monthStart(now, -1),
            com.swamendu.cckhata.data.Reports.monthEnd(now))
    }

    ShopCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text("HSN rates", fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text("A rate change closes the old one the day before. A code with no rate on record is listed below - " +
                "those are the ones a return would quietly take the default for.",
                fontSize = 14.sp, color = Muted)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(hsn, { hsn = it }, label = { Text("HSN") },
                    singleLine = true, modifier = Modifier.width(160.dp))
                OutlinedTextField(rate, { rate = it }, label = { Text("GST %") },
                    singleLine = true, modifier = Modifier.width(110.dp))
                OutlinedTextField(note, { note = it }, label = { Text("Note") },
                    singleLine = true, modifier = Modifier.weight(1f))
                Button(onClick = {
                    try {
                        com.swamendu.cckhata.data.HsnRates.setRate(db, hsn, rate.toDoubleOrNull() ?: 18.0,
                            System.currentTimeMillis(), note)
                        ok = true; msg = "Saved " + hsn + " at " + rate + "%"
                        note = ""
                        onChanged()
                    } catch (e: Exception) {
                        ok = false; msg = "Could not save: " + (e.message ?: e.toString())
                    }
                }) { Text("Save rate") }
            }
            if (msg.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                OutcomeLine(msg, ok)
            }
            if (unrated.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text("No rate on record: " + unrated.joinToString(", "), fontSize = 14.sp, color = Warn)
            }
            if (current.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                current.take(12).forEach { r ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                        Text(r.hsn, fontSize = 14.sp, modifier = Modifier.width(140.dp))
                        Text(r.rate.toInt().toString() + "%", fontSize = 14.sp,
                            fontWeight = FontWeight.Bold, modifier = Modifier.width(70.dp))
                        Text(r.note, fontSize = 14.sp, color = Muted, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun PurchaseEntryCard(db: Db, reload: Int, onChanged: () -> Unit) {
    var distributor by remember { mutableStateOf("") }
    var invoiceNo by remember { mutableStateOf("") }
    var model by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("mobile") }
    var hsn by remember { mutableStateOf("") }
    var qty by remember { mutableStateOf("1") }
    var cost by remember { mutableStateOf("") }
    var serials by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    var ok by remember { mutableStateOf(true) }

    ShopCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text("Purchase without a challan", fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text("Stock bought off another dealer, with only a bill. The goods still go on the shelf and the money is still owed.",
                fontSize = 14.sp, color = Muted)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(distributor, { distributor = it }, label = { Text("Bought from") },
                    singleLine = true, modifier = Modifier.weight(1.6f))
                OutlinedTextField(invoiceNo, { invoiceNo = it }, label = { Text("Their invoice no") },
                    singleLine = true, modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(model, { model = it }, label = { Text("Model") },
                    singleLine = true, modifier = Modifier.weight(1.6f))
                OutlinedTextField(category, { category = it }, label = { Text("Category") },
                    singleLine = true, modifier = Modifier.width(130.dp))
                OutlinedTextField(hsn, { hsn = it }, label = { Text("HSN") },
                    singleLine = true, modifier = Modifier.width(130.dp))
                OutlinedTextField(qty, { qty = it }, label = { Text("Qty") },
                    singleLine = true, modifier = Modifier.width(80.dp))
                OutlinedTextField(cost, { cost = it }, label = { Text("Cost each") },
                    singleLine = true, modifier = Modifier.width(130.dp))
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(serials, { serials = it }, label = { Text("Serials, one per line (blank for counted stock)") },
                    modifier = Modifier.weight(1f).height(90.dp))
                Button(onClick = {
                    try {
                        com.swamendu.cckhata.data.Purchases.save(db, com.swamendu.cckhata.data.PurchaseDraft(
                            distributor = distributor, invoiceNo = invoiceNo, branch = "S01",
                            lines = listOf(com.swamendu.cckhata.data.PurchaseLineDraft(
                                model = model, category = category, hsn = hsn,
                                qty = qty.toIntOrNull() ?: 1, costRupees = cost.toDoubleOrNull() ?: 0.0,
                                serials = serials
                            ))
                        ))
                        ok = true; msg = "Bought " + qty + " x " + model + " from " + distributor
                        model = ""; hsn = ""; cost = ""; serials = ""
                        onChanged()
                    } catch (e: Exception) {
                        ok = false; msg = "Could not save: " + (e.message ?: e.toString())
                    }
                }) { Text("Save purchase") }
            }
            if (msg.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                OutcomeLine(msg, ok)
            }
        }
    }
}

@Composable
private fun WarrantyCard(db: Db, reload: Int, onChanged: () -> Unit) {
    var outSerial by remember { mutableStateOf("") }
    var inSerial by remember { mutableStateOf("") }
    var model by remember { mutableStateOf("") }
    var brand by remember { mutableStateOf("") }
    var customer by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var claimNo by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    var ok by remember { mutableStateOf(true) }
    val claims = remember(reload) { com.swamendu.cckhata.data.Warranty.list(db, 10) }

    ShopCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text("Warranty replacement", fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text("A defective unit goes back and a replacement comes in. No bill is raised: stock moves, no revenue, no tax.",
                fontSize = 14.sp, color = Muted)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(outSerial, { outSerial = it }, label = { Text("Defective serial") },
                    singleLine = true, modifier = Modifier.width(230.dp))
                OutlinedTextField(inSerial, { inSerial = it }, label = { Text("Replacement serial (if received)") },
                    singleLine = true, modifier = Modifier.width(260.dp))
                OutlinedTextField(model, { model = it }, label = { Text("Model") },
                    singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(brand, { brand = it }, label = { Text("Brand") },
                    singleLine = true, modifier = Modifier.width(130.dp))
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(customer, { customer = it }, label = { Text("Customer") },
                    singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(phone, { phone = it }, label = { Text("Phone") },
                    singleLine = true, modifier = Modifier.width(160.dp))
                OutlinedTextField(claimNo, { claimNo = it }, label = { Text("Claim no") },
                    singleLine = true, modifier = Modifier.width(160.dp))
                Button(onClick = {
                    try {
                        com.swamendu.cckhata.data.Warranty.claim(db, outSerial = outSerial, outModel = model,
                            inSerial = inSerial, inModel = model, brand = brand, customerName = customer,
                            customerPhone = phone, claimNo = claimNo)
                        ok = true; msg = "Recorded warranty for " + outSerial
                        outSerial = ""; inSerial = ""; claimNo = ""
                        onChanged()
                    } catch (e: Exception) {
                        ok = false; msg = "Could not record: " + (e.message ?: e.toString())
                    }
                }) { Text("Record claim") }
            }
            if (msg.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                OutcomeLine(msg, ok)
            }
            if (claims.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                claims.forEach { c ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                        Text(c.outSerial, fontSize = 14.sp, modifier = Modifier.width(190.dp))
                        Text(if (c.inSerial.isBlank()) "awaiting" else c.inSerial, fontSize = 14.sp,
                            color = if (c.inSerial.isBlank()) Warn else Success, modifier = Modifier.width(190.dp))
                        Text(c.customerName, fontSize = 14.sp, color = Muted, modifier = Modifier.weight(1f))
                        Text(c.claimNo, fontSize = 14.sp, color = Muted, modifier = Modifier.width(120.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun ImportCard(db: Db, onChanged: () -> Unit) {
    var text by remember { mutableStateOf("") }
    var plan by remember { mutableStateOf<com.swamendu.cckhata.data.ImportPlan?>(null) }
    var msg by remember { mutableStateOf("") }
    var ok by remember { mutableStateOf(true) }

    ShopCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text("Import a sales register", fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text("Paste a register from another billing system (CSV or tab separated). " +
                "Nothing is written until you press Import.",
                fontSize = 14.sp, color = Muted)
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(text, { text = it; plan = null },
                label = { Text("Bill Number, Date, Product Name, Product Value, ...") },
                modifier = Modifier.fillMaxWidth().height(110.dp))
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    plan = com.swamendu.cckhata.data.RegisterImport.plan(text)
                }) { Text("Check what was found") }
                Button(onClick = {
                    val p = plan
                    if (p == null || !p.ok) { ok = false; msg = "Check the file first" }
                    else {
                        try {
                            val n = com.swamendu.cckhata.data.RegisterImport.apply(db, p)
                            ok = true; msg = "Imported " + n + " bill(s)"
                            plan = null; text = ""
                            onChanged()
                        } catch (e: Exception) {
                            ok = false; msg = "Could not import: " + (e.message ?: e.toString())
                        }
                    }
                }, enabled = plan?.ok == true) { Text("Import") }
            }
            val p = plan
            if (p != null) {
                Spacer(Modifier.height(8.dp))
                if (!p.ok) {
                    Text(p.error, fontSize = 14.sp, color = Bad)
                    Text("A sales register needs a header row with Bill Number, Product Name and Product Value.",
                        fontSize = 14.sp, color = Muted)
                } else {
                    Text("Found: " + p.bills.size + " bills, " + p.products + " products, " + p.phones + " customers",
                        fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Success)
                    if (p.zeroValue > 0) Text(p.zeroValue.toString() + " row(s) with no value", fontSize = 14.sp, color = Warn)
                    if (p.noBrand > 0) Text(p.noBrand.toString() + " row(s) with no brand - filed as OTHER", fontSize = 14.sp, color = Warn)
                    if (p.duplicateSerials > 0) Text(p.duplicateSerials.toString() + " serial(s) used twice", fontSize = 14.sp, color = Warn)
                    p.bills.take(6).forEach { b ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 1.dp)) {
                            Text(b.inv, fontSize = 14.sp, modifier = Modifier.width(140.dp))
                            Text(b.date, fontSize = 14.sp, modifier = Modifier.width(100.dp))
                            Text(b.name, fontSize = 14.sp, color = Muted, modifier = Modifier.weight(1f))
                            Text(b.lines.size.toString() + " line(s)", fontSize = 14.sp, color = Muted)
                        }
                    }
                }
            }
            if (msg.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                OutcomeLine(msg, ok)
            }
        }
    }
}

@Composable
private fun AutoBackupCard(db: Db) {
    var reload by remember { mutableStateOf(0) }
    fun onChanged() { reload++ }
    var msg by remember { mutableStateOf("") }
    var ok by remember { mutableStateOf(true) }
    var mergeText by remember { mutableStateOf("") }
    var report by remember { mutableStateOf<com.swamendu.cckhata.data.MergeReport?>(null) }
    val root = remember { java.io.File(System.getProperty("user.home"), ".cc-khata") }
    val files = remember(reload, msg) { com.swamendu.cckhata.data.AutoBackup.files(root) }
    val due = remember(reload, msg) { com.swamendu.cckhata.data.AutoBackup.isDue(db) }

    ShopCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text("Automatic backups", fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text("A copy is taken once every twenty hours - not twenty-four, so a shop that opens early " +
                "still gets its copy that morning. The newest seven are kept.",
                fontSize = 14.sp, color = Muted)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    val f = com.swamendu.cckhata.data.AutoBackup.run(db, root)
                    if (f == null) { ok = false; msg = "Could not write the copy" }
                    else { ok = true; msg = "Wrote " + f.name }
                    onChanged()
                }) { Text("Take a copy now") }
                Text(if (due) "A copy is due" else "Up to date", fontSize = 14.sp,
                    color = if (due) Warn else Success,
                    modifier = Modifier.align(androidx.compose.ui.Alignment.CenterVertically))
            }
            if (files.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                files.take(7).forEach { f ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 1.dp)) {
                        Text(f.name, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        Text((f.length() / 1024).toString() + " KB", fontSize = 14.sp, color = Muted)
                    }
                }
            }
            if (msg.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                OutcomeLine(msg, ok)
            }
            Spacer(Modifier.height(12.dp))
            Text("Merge from another PC", fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text("Brings in what this machine does not have and touches nothing it already does. " +
                "Matched on phone number, IMEI and invoice number - never on a row id.",
                fontSize = 14.sp, color = Muted)
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(mergeText, { mergeText = it; report = null },
                label = { Text("Paste the backup text from the other PC") },
                modifier = Modifier.fillMaxWidth().height(90.dp))
            Spacer(Modifier.height(6.dp))
            Button(onClick = {
                val r = com.swamendu.cckhata.data.Merge.fromJson(db, mergeText)
                report = r
                onChanged()
            }) { Text("Merge") }
            val r = report
            if (r != null) {
                Spacer(Modifier.height(6.dp))
                if (!r.ok) Text(r.error, fontSize = 14.sp, color = Bad)
                else Text("Brought in " + r.customers + " customers, " + r.units + " units, " +
                    r.bills + " bills. Left alone: " + r.skipped + ".",
                    fontSize = 14.sp, color = Success)
            }
        }
    }
}

@Composable
private fun PriceDropsCard(db: Db) {
    var sku by remember { mutableStateOf("") }
    var model by remember { mutableStateOf("") }
    var oldDp by remember { mutableStateOf("") }
    var newDp by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    var ok by remember { mutableStateOf(true) }
    var reload by remember { mutableStateOf(0) }
    val drops = remember(reload) { com.swamendu.cckhata.data.PriceDrops.list(db, 10) }
    val total = remember(reload) { com.swamendu.cckhata.data.PriceDrops.totalClaimPaise(db) }

    ShopCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text("Price drops", fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text("When a brand cuts the dealer price, the difference is claimed on the units still on the shelf. " +
                "A rise is not a claim.",
                fontSize = 14.sp, color = Muted)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(sku, { sku = it }, label = { Text("SKU") },
                    singleLine = true, modifier = Modifier.width(150.dp))
                OutlinedTextField(model, { model = it }, label = { Text("Model") },
                    singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(oldDp, { oldDp = it }, label = { Text("Old DP") },
                    singleLine = true, modifier = Modifier.width(110.dp))
                OutlinedTextField(newDp, { newDp = it }, label = { Text("New DP") },
                    singleLine = true, modifier = Modifier.width(110.dp))
                Button(onClick = {
                    try {
                        com.swamendu.cckhata.data.PriceDrops.record(db, sku, model,
                            oldDp.toDoubleOrNull() ?: 0.0, newDp.toDoubleOrNull() ?: 0.0,
                            System.currentTimeMillis())
                        ok = true; msg = "Recorded the drop for " + sku
                        sku = ""; model = ""; oldDp = ""; newDp = ""
                        reload++
                    } catch (e: Exception) {
                        ok = false; msg = "Could not record: " + (e.message ?: e.toString())
                    }
                }) { Text("Record") }
            }
            if (msg.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                OutcomeLine(msg, ok)
            }
            if (drops.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text("To claim: " + com.swamendu.cckhata.domain.Paise(total).format(),
                    fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Success)
                drops.forEach { d ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 1.dp)) {
                        Text(d.sku, fontSize = 14.sp, modifier = Modifier.width(120.dp))
                        Text(com.swamendu.cckhata.domain.Paise(d.oldDpPaise).format() + " to " +
                            com.swamendu.cckhata.domain.Paise(d.newDpPaise).format(),
                            fontSize = 14.sp, color = Muted, modifier = Modifier.weight(1f))
                        Text(d.heldUnits.toInt().toString() + " held", fontSize = 14.sp,
                            color = Muted, modifier = Modifier.width(80.dp))
                        Text(com.swamendu.cckhata.domain.Paise(d.claimPaise).format(), fontSize = 14.sp,
                            fontWeight = FontWeight.Bold, color = Success)
                    }
                }
            }
        }
    }
}

@Composable
/** Not private: a test drives this card's fields to prove the screen is wired up. */
fun CreditNotesCard(db: Db, start: Long, end: Long, onChanged: () -> Unit) {
    var inv by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    var ok by remember { mutableStateOf(true) }
    var reload by remember { mutableStateOf(0) }
    val notes = remember(reload) { com.swamendu.cckhata.data.CreditNotes.list(db, start, end) }
    val cnTaxable = notes.sumOf { it.taxablePaise }
    val cnTax = notes.sumOf { it.taxPaise }

    ShopCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text("Credit notes", fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text("A wrong bill from a filed month needs a credit note, not a cancellation. " +
                "It reverses the bill's exact tax, in the month it is issued.",
                fontSize = 14.sp, color = Muted)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(inv, { inv = it }, label = { Text("Bill number") },
                    singleLine = true,
                    modifier = Modifier.width(220.dp).testTag("cnBill"))
                OutlinedTextField(reason, { reason = it }, label = { Text("Reason") },
                    singleLine = true, modifier = Modifier.weight(1f).testTag("cnReason"))
                Button(onClick = {
                    val r = com.swamendu.cckhata.data.CreditNotes.issue(db, inv, reason, "", "S01")
                    if (r.contains("already") || r.contains("reason") || r.contains("read")) {
                        ok = false; msg = r
                    } else {
                        ok = true; msg = "Issued " + r
                        inv = ""; reason = ""
                        onChanged()
                    }
                    reload++
                }, modifier = Modifier.testTag("cnIssue")) { Text("Issue") }
            }
            if (msg.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                OutcomeLine(msg, ok)
            }
            if (notes.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                notes.forEach { n ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 1.dp)) {
                        Text(n.cnNo, fontSize = 14.sp, modifier = Modifier.width(180.dp))
                        Text(n.billInv, fontSize = 14.sp, color = Muted, modifier = Modifier.width(150.dp))
                        Text(n.reason, fontSize = 14.sp, color = Muted, modifier = Modifier.weight(1f))
                        Text("\u2212" + com.swamendu.cckhata.domain.Paise(n.totalPaise).format(),
                            fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Warn)
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text("Less credit notes: \u2212" + com.swamendu.cckhata.domain.Paise(cnTaxable).format() +
                    " taxable, \u2212" + com.swamendu.cckhata.domain.Paise(cnTax).format() + " tax",
                    fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Warn)
            }
        }
    }
}

/** More than one counter: which outlet bills, and the outlet's own number series. */
@Composable
private fun BranchesCard(db: Db, onChanged: () -> Unit) {
    var reload by remember { mutableStateOf(0) }
    var multi by remember { mutableStateOf(com.swamendu.cckhata.data.Branches.isMultiOutlet(db)) }
    var code by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var gstin by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    var ok by remember { mutableStateOf(true) }
    val branches = remember(reload) { com.swamendu.cckhata.data.Branches.list(db) }
    val active = remember(reload) { com.swamendu.cckhata.data.Branches.active(db) }

    ShopCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Outlets", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Text(if (multi) "This shop bills from more than one counter. Each has its own GSTIN and its own invoice series."
                        else "One outlet. Invoices are numbered " + (active?.code ?: "S01") + "/2627/00001, with no second series.",
                        fontSize = 14.sp, color = Muted)
                }
                androidx.compose.material3.Switch(checked = multi, onCheckedChange = {
                    multi = it
                    com.swamendu.cckhata.data.Branches.setMultiOutlet(db, it)
                    onChanged()
                }, modifier = Modifier.testTag("multiOutlet")
                    .semantics { contentDescription = "This shop bills from more than one counter" })
            }
            if (multi) {
                Spacer(Modifier.height(8.dp))
                branches.forEach { b ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp),
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text(if (b.code == active?.code) "\u2714 " else "   ", fontSize = 14.sp)
                        Text(b.code + " \u00b7 " + b.name, fontSize = 14.sp, modifier = Modifier.weight(1f), maxLines = 1)
                        Text("next " + b.nextSerial, fontSize = 14.sp, color = Muted)
                        if (b.code != active?.code) {
                            OutlinedButton(onClick = {
                                com.swamendu.cckhata.data.Branches.setActive(db, b.code)
                                reload++; onChanged()
                            }, modifier = Modifier.testTag("use" + b.code)) { Text("Bill from this", fontSize = 14.sp) }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(code, { code = it.uppercase().take(4) }, label = { Text("Code") },
                        singleLine = true, modifier = Modifier.width(110.dp).testTag("brCode"))
                    OutlinedTextField(name, { name = it }, label = { Text("Outlet name") },
                        singleLine = true, modifier = Modifier.weight(1f).testTag("brName"))
                    OutlinedTextField(gstin, { gstin = it.uppercase().take(15) }, label = { Text("GSTIN") },
                        singleLine = true, modifier = Modifier.width(190.dp).testTag("brGstin"))
                    Button(onClick = {
                        try {
                            com.swamendu.cckhata.data.Branches.add(db, code, name, gstin,
                                state = gstin.take(2), address = "")
                            ok = true; msg = "Outlet added"
                            code = ""; name = ""; gstin = ""
                            reload++; onChanged()
                        } catch (e: Exception) {
                            ok = false; msg = "Could not add: " + (e.message ?: e.toString())
                        }
                    }, modifier = Modifier.testTag("brAdd")) { Text("Add outlet") }
                }
            }
            if (msg.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                OutcomeLine(msg, ok)
            }
        }
    }
}


/**
 * Which sheet to print. All three carry the same fields in the same order - only the ruling
 * differs, so nothing a GST officer needs goes missing whichever the shop picks.
 */
@Composable
private fun InvoiceTemplateCard(db: Db, onChanged: () -> Unit) {
    var chosen by remember { mutableStateOf(com.swamendu.cckhata.data.InvoiceTemplate.current(db)) }
    ShopCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text("Invoice design", fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text(
                when (chosen) {
                    com.swamendu.cckhata.data.InvoiceTemplate.MODERN ->
                        "Modern: no outer frame, hairline rules, the grand total is the loudest figure."
                    com.swamendu.cckhata.data.InvoiceTemplate.LEDGER ->
                        "Ledger frame: ruled rows run down to the totals, so a two-line bill still looks like a bill book."
                    else -> "Standard: the sheet that matches the Android app line for line."
                },
                fontSize = 14.sp, color = Muted)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    chosen = com.swamendu.cckhata.data.InvoiceTemplate.STANDARD
                    com.swamendu.cckhata.data.InvoiceTemplate.set(db, chosen); onChanged()
                }, enabled = chosen != com.swamendu.cckhata.data.InvoiceTemplate.STANDARD,
                    modifier = Modifier.testTag("tplStandard")) { Text("Standard", fontSize = 14.sp) }
                OutlinedButton(onClick = {
                    chosen = com.swamendu.cckhata.data.InvoiceTemplate.LEDGER
                    com.swamendu.cckhata.data.InvoiceTemplate.set(db, chosen); onChanged()
                }, enabled = chosen != com.swamendu.cckhata.data.InvoiceTemplate.LEDGER,
                    modifier = Modifier.testTag("tplLedger")) { Text("Ledger frame", fontSize = 14.sp) }
                OutlinedButton(onClick = {
                    chosen = com.swamendu.cckhata.data.InvoiceTemplate.MODERN
                    com.swamendu.cckhata.data.InvoiceTemplate.set(db, chosen); onChanged()
                }, enabled = chosen != com.swamendu.cckhata.data.InvoiceTemplate.MODERN,
                    modifier = Modifier.testTag("tplModern")) { Text("Modern", fontSize = 14.sp) }
            }
        }
    }
}

/** Whether the printed bill carries a UPI payment code. */
@Composable
private fun QrSwitchCard(db: Db, onChanged: () -> Unit) {
    var on by remember { mutableStateOf(Qr.isOn(db)) }
    val upi = remember { com.swamendu.cckhata.data.ShopSettings.load(db)?.upi ?: "" }
    ShopCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Payment code on the bill", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Text(
                        when {
                            upi.isBlank() -> "Set a UPI id above first - a code with nothing in it is worse than none."
                            on -> "The invoice carries a UPI code for " + upi + " with the bill's own amount."
                            else -> "The invoice carries no payment code."
                        },
                        fontSize = 14.sp, color = if (upi.isBlank()) Warn else Muted)
                }
                androidx.compose.material3.Switch(
                    checked = on && upi.isNotBlank(),
                    enabled = upi.isNotBlank(),
                    onCheckedChange = { v ->
                        on = v
                        Qr.setOn(db, v)
                        onChanged()
                    },
                    modifier = Modifier.testTag("qrSwitch")
                        .semantics { contentDescription = "Print the UPI payment code on the invoice" })
            }
        }
    }
}

/**
 * Whether the gun's Enter may press a button.
 *
 * On by default. A shop that scans into a field that is not the serial box is safe either way; the
 * switch exists because a counter that finds a guard awkward will otherwise work around it badly.
 */
@Composable
private fun ScanGuardCard(db: Db, onChanged: () -> Unit) {
    var on by remember { mutableStateOf(com.swamendu.cckhata.data.ScanGuardPref.isOn(db)) }
    ShopCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Stop the gun pressing buttons", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Text(
                        if (on) "A scan ends with Enter. While you are not in the IMEI box, that Enter is " +
                                 "swallowed, so it cannot fire Restore, Merge or Cancel by accident."
                        else "Off: the gun's Enter goes wherever focus is - including onto a button.",
                        fontSize = 14.sp, color = if (on) Success else Warn)
                }
                androidx.compose.material3.Switch(
                    checked = on,
                    onCheckedChange = { v ->
                        on = v
                        com.swamendu.cckhata.data.ScanGuardPref.setOn(db, v)
                        onChanged()
                    },
                    modifier = Modifier.testTag("scanGuardSwitch")
                        .semantics { contentDescription = "Stop the barcode gun's Enter from pressing a button" })
            }
        }
    }
}

/** What the brands owe, and how far each claim has got. */
@Composable
private fun ClaimsCard(db: Db, onChanged: () -> Unit) {
    var reload by remember { mutableStateOf(0) }
    var msg by remember { mutableStateOf("") }
    val claims = remember(reload) { com.swamendu.cckhata.data.Schemes.claims(db, 60) }
    val totals = remember(reload) { com.swamendu.cckhata.data.Schemes.claimTotals(db) }

    fun inr(p: Long) = com.swamendu.cckhata.domain.Paise(p).format()

    ShopCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text("Claims", fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text("What the brands owe. Tap a claim to move it along: eligible, then uploaded to the brand, then claimed, then settled.",
                fontSize = 14.sp, color = Muted)
            if (totals.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    com.swamendu.cckhata.data.Schemes.CLAIM_STATES.forEach { st ->
                        val v = totals[st] ?: 0L
                        if (v > 0) Text(st.lowercase().replaceFirstChar { it.uppercase() } + " " + inr(v),
                            fontSize = 14.sp, color = if (st == "SETTLED") ShopGreen else Muted)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            if (claims.isEmpty()) {
                Text("No claims yet - a scheme pays only on the bills that qualify.", fontSize = 14.sp, color = Muted)
            }
            claims.forEach { c ->
                val next = com.swamendu.cckhata.data.Schemes.nextClaimStatus(c.status)
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text(c.inv, fontSize = 14.sp, modifier = Modifier.width(130.dp), maxLines = 1)
                    Text(inr(c.amountPaise), fontSize = 14.sp, modifier = Modifier.width(110.dp))
                    Text(c.status, fontSize = 14.sp,
                        color = if (c.status == "SETTLED") ShopGreen else if (c.status == "CLAIMED") Blue else Muted,
                        modifier = Modifier.weight(1f))
                    if (next != null) {
                        OutlinedButton(onClick = {
                            try {
                                com.swamendu.cckhata.data.Schemes.advanceClaim(db, c.id)
                                msg = c.inv + " is now " + (com.swamendu.cckhata.data.Schemes.nextClaimStatus(c.status) ?: c.status)
                                reload++; onChanged()
                            } catch (e: Exception) {
                                msg = "Could not move it: " + (e.message ?: e.toString())
                            }
                        }, modifier = Modifier.testTag("claim" + c.id)) { Text("Mark " + next.lowercase(), fontSize = 14.sp) }
                    } else {
                        Text("settled", fontSize = 14.sp, color = Success)
                    }
                }
            }
            if (msg.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(msg, fontSize = 14.sp, color = Muted)
            }
        }
    }
}

/** Which distributor supplies which brand, and which brands nobody supplies. */
@Composable
private fun CoverageCard(db: Db, onChanged: () -> Unit) {
    var reload by remember { mutableStateOf(0) }
    var dist by remember { mutableStateOf("") }
    var brand by remember { mutableStateOf("") }
    var cats by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    val all = remember(reload) { com.swamendu.cckhata.data.DistBrands.all(db) }
    val uncovered = remember(reload) { com.swamendu.cckhata.data.DistBrands.uncovered(db) }
    val grouped = all.groupBy { it.first }

    ShopCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text("Distributor coverage", fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text("Which distributor supplies which brand. A brand nobody supplies cannot be received.",
                fontSize = 14.sp, color = Muted)
            Spacer(Modifier.height(8.dp))

            if (grouped.isEmpty()) Text("Nothing recorded yet.", fontSize = 14.sp, color = Muted)
            grouped.forEach { (d, rows) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text(d, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(150.dp))
                    Text(rows.joinToString("  ·  ") { r ->
                        r.second.first() + " " + (if (r.third.isBlank()) "" else "(" + r.third + ")")
                    }, fontSize = 14.sp, color = Muted, modifier = Modifier.weight(1f))
                    rows.forEach { r ->
                        androidx.compose.material3.TextButton(onClick = {
                            com.swamendu.cckhata.data.DistBrands.remove(db, r.first, r.second)
                            reload++; onChanged()
                        }, modifier = Modifier.testTag("covDel" + r.first + r.second)) { Text("x " + r.second, fontSize = 14.sp) }
                    }
                }
            }

            if (uncovered.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text("Nobody supplies: " + uncovered.joinToString(", "), fontSize = 14.sp, color = Warn)
            }

            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(dist, { dist = it }, label = { Text("Distributor") },
                    singleLine = true, modifier = Modifier.weight(1f).testTag("covDist"))
                OutlinedTextField(brand, { brand = it.uppercase() }, label = { Text("Brand") },
                    singleLine = true, modifier = Modifier.width(130.dp).testTag("covBrand"))
                OutlinedTextField(cats, { cats = it }, label = { Text("Categories, comma separated") },
                    singleLine = true, modifier = Modifier.weight(1f).testTag("covCats"))
                Button(onClick = {
                    try {
                        com.swamendu.cckhata.data.DistBrands.setCategories(db, dist, brand,
                            cats.split(",").map { c -> c.trim() }.filter { c -> c.isNotBlank() })
                        msg = "Added " + brand + " for " + dist
                        dist = ""; brand = ""; cats = ""
                        reload++; onChanged()
                    } catch (e: Exception) { msg = "Could not add: " + (e.message ?: e.toString()) }
                }, modifier = Modifier.testTag("covAdd")) { Text("Add") }
            }
            if (msg.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(msg, fontSize = 14.sp, color = Muted)
            }
        }
    }
}


/** Putting the books back in order, when something has left a total that does not add up. */
@Composable
private fun RepairCard(db: Db, onChanged: () -> Unit) {
    var said by remember { mutableStateOf(listOf<com.swamendu.cckhata.data.Repair.Done>()) }
    var msg by remember { mutableStateOf("") }

    ShopCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text("Repair", fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text("For when a restore, a merge or an old version has left a total that does not add up. Each tool says what it changed.",
                fontSize = 14.sp, color = Muted)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    try { said = listOf(com.swamendu.cckhata.data.Repair.customers(db)); onChanged() }
                    catch (e: Exception) { msg = "Could not: " + (e.message ?: e.toString()) }
                }, modifier = Modifier.testTag("repairCustomers")) { Text("Rebuild customers", fontSize = 14.sp) }
                OutlinedButton(onClick = {
                    try { said = listOf(com.swamendu.cckhata.data.Repair.salesDay(db)); onChanged() }
                    catch (e: Exception) { msg = "Could not: " + (e.message ?: e.toString()) }
                }, modifier = Modifier.testTag("repairSalesDay")) { Text("Rebuild daily totals", fontSize = 14.sp) }
                OutlinedButton(onClick = {
                    try { said = listOf(com.swamendu.cckhata.data.Repair.taxFromLines(db)); onChanged() }
                    catch (e: Exception) { msg = "Could not: " + (e.message ?: e.toString()) }
                }, modifier = Modifier.testTag("repairTax")) { Text("Recompute tax", fontSize = 14.sp) }
                OutlinedButton(onClick = {
                    try { said = listOf(com.swamendu.cckhata.data.Repair.challanGst(db)); onChanged() }
                    catch (e: Exception) { msg = "Could not: " + (e.message ?: e.toString()) }
                }, modifier = Modifier.testTag("repairChallanGst")) { Text("GST on old challans", fontSize = 14.sp) }
                Button(onClick = {
                    try { said = com.swamendu.cckhata.data.Repair.all(db); onChanged() }
                    catch (e: Exception) { msg = "Could not: " + (e.message ?: e.toString()) }
                }, modifier = Modifier.testTag("repairAll")) { Text("Repair everything", fontSize = 14.sp) }
            }
            said.forEach { d ->
                Spacer(Modifier.height(4.dp))
                Text(d.tool + ": " + d.note, fontSize = 14.sp,
                    color = if (d.changed > 0) ShopGreen else Muted)
            }
            if (msg.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(msg, fontSize = 14.sp, color = Bad)
            }
        }
    }
}


/** The last time the app fell over, if it ever has. */
@Composable
private fun CrashCard(root: java.io.File) {
    var reload by remember { mutableStateOf(0) }
    val files = remember(reload) { com.swamendu.cckhata.data.CrashLog.files(root) }
    val text = remember(reload) { com.swamendu.cckhata.data.CrashLog.latest(root) }
    var show by remember(reload) { mutableStateOf(false) }

    ShopCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text("Crash reports", fontSize = 15.sp, fontWeight = FontWeight.Bold)
            if (files.isEmpty()) {
                Text("None. Nothing has fallen over on this machine.", fontSize = 14.sp, color = Success)
            } else {
                Text(files.size.toString() + " kept in " + com.swamendu.cckhata.data.CrashLog.dir(root).absolutePath,
                    fontSize = 14.sp, color = Muted)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { show = !show }, modifier = Modifier.testTag("crashShow")) {
                        Text(if (show) "Hide" else "Read the last one", fontSize = 14.sp)
                    }
                    OutlinedButton(onClick = {
                        com.swamendu.cckhata.data.CrashLog.clear(root); reload++
                    }, modifier = Modifier.testTag("crashClear")) { Text("Clear them", fontSize = 14.sp) }
                }
                if (show) {
                    Spacer(Modifier.height(6.dp))
                    Text(text.take(4000), fontSize = 14.sp, color = Ink,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp)
                            .verticalScroll(rememberScrollState()))
                }
            }
        }
    }
}


/** Stock that went back to the distributor: money no longer owed, and a document to say so. */
@Composable
private fun ReturnsCard(db: Db, reload: Int, onChanged: () -> Unit) {
    val notes = remember(reload) { com.swamendu.cckhata.data.DebitNotes.list(db, 8) }
    val total = remember(reload) {
        com.swamendu.cckhata.data.DebitNotes.totalPaise(db, 0L, Long.MAX_VALUE)
    }

    ShopCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Returns to distributors", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Text(
                        if (notes.isEmpty()) "Nothing has gone back. A faulty handset returned to the distributor is recorded here, so the amount comes off what you owe."
                        else com.swamendu.cckhata.domain.Paise(total).format() + " in " + notes.size +
                            " return(s), already taken off the dues above.",
                        fontSize = 14.sp, color = Muted)
                }
            }
            if (notes.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                notes.forEach { n ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text(n.date + "  ·  " + n.model +
                            (if (n.imei.isNotBlank()) "  ·  " + n.imei.takeLast(4) else ""),
                            fontSize = 14.sp, modifier = Modifier.weight(1f), maxLines = 1)
                        Text(n.distributor, fontSize = 14.sp, color = Muted, modifier = Modifier.width(120.dp), maxLines = 1)
                        Text(com.swamendu.cckhata.domain.Paise(n.totalPaise).format(),
                            fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Warn)
                    }
                }
            }
        }
    }
}


/** The whole book as one spreadsheet, for the CA. */
@Composable
private fun WorkbookCard(db: Db) {
    var msg by remember { mutableStateOf("") }
    var ok by remember { mutableStateOf(true) }
    ShopCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text("The whole book", fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text("Every bill, every line with its IMEI, the shelf, the customers, what was received, " +
                "what is owed, the tax and the debit notes - in one workbook.",
                fontSize = 14.sp, color = Muted)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    try {
                        val dir = java.io.File(System.getProperty("user.home"), "Documents" + java.io.File.separator + "cc-khata-books")
                        dir.mkdirs()
                        val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.ENGLISH).format(java.util.Date())
                        val f = java.io.File(dir, "cc-khata-book-" + stamp + ".xlsx")
                        com.swamendu.cckhata.data.Workbook.write(db, f)
                        Share.reveal(f)
                        ok = true; msg = "Written to " + f.absolutePath
                    } catch (e: Exception) { ok = false; msg = "Could not write it: " + (e.message ?: e.toString()) }
                }, modifier = Modifier.testTag("exportBook")) { Text("Export the whole book", fontSize = 14.sp) }
            }
            if (msg.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                OutcomeLine(msg, ok)
            }
        }
    }
}


/** Which year the app is looking through, and which months have gone to the government. */
@Composable
private fun FiledCard(db: Db, reload: Int, onChanged: () -> Unit) {
    var msg by remember { mutableStateOf("") }
    var ok by remember { mutableStateOf(true) }
    val months = remember(reload) { com.swamendu.cckhata.data.Filed.filedMonths(db) }
    val reported = remember(reload) { com.swamendu.cckhata.data.Filed.reportedBills(db) }
    val active = remember(reload) { com.swamendu.cckhata.data.FiscalYear.active(db) }

    ShopCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Filed months", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Text(com.swamendu.cckhata.data.FiscalYear.describe(active) +
                        "  ·  " + reported + " bill(s) in a filed return, frozen",
                        fontSize = 14.sp, color = Muted)
                }
            }
            Spacer(Modifier.height(6.dp))
            if (months.isEmpty()) {
                Text("No month has been marked filed. Once a return is filed, mark the month here and " +
                    "the bills behind it stop moving.", fontSize = 14.sp, color = Muted)
            } else {
                months.take(12).forEach { (ms, label) ->
                    Text(label, fontSize = 14.sp, color = Success)
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    try {
                        val n = com.swamendu.cckhata.data.Filed.markMonth(db, System.currentTimeMillis())
                        ok = true; msg = n.toString() + " bill(s) marked filed for " +
                            com.swamendu.cckhata.data.Filed.monthLabel(System.currentTimeMillis())
                        onChanged()
                    } catch (e: Exception) { ok = false; msg = "Could not: " + (e.message ?: e.toString()) }
                }, modifier = Modifier.testTag("markFiled")) { Text("Mark this month filed", fontSize = 14.sp) }
            }
            if (msg.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                OutcomeLine(msg, ok)
            }
        }
    }
}


/**
 * The period bar, the way Tally's F2 works: From and To, with the presets a shop asks for.
 * Every report on the screen below reads through it.
 */
@Composable
private fun PeriodBar(db: Db, reload: Int, onChanged: () -> Unit) {
    val p = remember(reload) { com.swamendu.cckhata.data.Period.current(db) }
    var show by remember { mutableStateOf(false) }
    var fromText by remember { mutableStateOf(com.swamendu.cckhata.data.Period.iso(p.from)) }
    var toText by remember { mutableStateOf(com.swamendu.cckhata.data.Period.iso(com.swamendu.cckhata.data.Period.addDays(p.to, -1))) }
    var msg by remember { mutableStateOf("") }

    fun apply(f: Long, t: Long) {
        try {
            com.swamendu.cckhata.data.Period.set(db, f, t)
            msg = ""
            onChanged()
        } catch (e: Exception) { msg = e.message ?: "Could not set the period" }
    }

    ShopCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(10.dp)) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text("Showing", fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(60.dp))
                Text(p.label + "   ·   " + p.days + " days   ·   FY " + p.fy,
                    fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                androidx.compose.material3.TextButton(onClick = { show = !show },
                    modifier = Modifier.testTag("periodChange")) {
                    Text(if (show) "done" else "change the dates", fontSize = 14.sp)
                }
            }
            if (show) {
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    @Composable fun preset(label: String, f: Long, t: Long, tag: String) {
                        OutlinedButton(onClick = { apply(f, t) }, modifier = Modifier.testTag(tag)) {
                            Text(label, fontSize = 14.sp)
                        }
                    }
                    val now = System.currentTimeMillis()
                    preset("Today", com.swamendu.cckhata.data.Period.today(now).first,
                        com.swamendu.cckhata.data.Period.today(now).second, "pToday")
                    preset("This month", com.swamendu.cckhata.data.Period.thisMonth(now).first,
                        com.swamendu.cckhata.data.Period.thisMonth(now).second, "pMonth")
                    preset("Last month", com.swamendu.cckhata.data.Period.lastMonth(now).first,
                        com.swamendu.cckhata.data.Period.lastMonth(now).second, "pLastMonth")
                    preset("This FY", com.swamendu.cckhata.data.Period.thisFy(now).first,
                        com.swamendu.cckhata.data.Period.thisFy(now).second, "pFy")
                    preset("Last FY", com.swamendu.cckhata.data.Period.lastFy(now).first,
                        com.swamendu.cckhata.data.Period.lastFy(now).second, "pLastFy")
                    preset("Last 30 days", com.swamendu.cckhata.data.Period.last30(now).first,
                        com.swamendu.cckhata.data.Period.last30(now).second, "p30")
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    OutlinedTextField(fromText, { fromText = it }, label = { Text("From") },
                        singleLine = true, modifier = Modifier.width(160.dp).testTag("periodFrom"))
                    OutlinedTextField(toText, { toText = it }, label = { Text("To") },
                        singleLine = true, modifier = Modifier.width(160.dp).testTag("periodTo"))
                    Button(onClick = {
                        val f = com.swamendu.cckhata.data.Period.parseDate(fromText)
                        val t = com.swamendu.cckhata.data.Period.parseDate(toText)
                        if (f == null || t == null) msg = "Type a date as 2026-12-11, or 11-12-2026"
                        else apply(f, com.swamendu.cckhata.data.Period.addDays(t, 1))
                    }, modifier = Modifier.testTag("periodApply")) { Text("Set", fontSize = 14.sp) }
                }
                if (msg.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(msg, fontSize = 14.sp, color = Bad)
                }
            }
        }
    }
}


/** One file a shop can carry, made without stopping the counter. */
@Composable
private fun PenDriveCard(db: Db) {
    var msg by remember { mutableStateOf("") }
    var ok by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    ShopCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text("A copy on a pen drive", fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text("This book is kept in more than one file while the app is open, so copying " +
                "shop.db by hand loses the latest bills. This writes one file that has everything.",
                fontSize = 14.sp, color = Muted)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(enabled = !busy, onClick = {
                    busy = true
                    scope.launch {
                        val r = withContext(Dispatchers.IO) {
                            val docs = System.getProperty("user.home") + "/Documents/cc-khata-copies"
                            val dir = java.io.File(docs).also { it.mkdirs() }
                            val stamp = java.text.SimpleDateFormat("yyyy-MM-dd-HHmm", java.util.Locale.ENGLISH)
                                .format(java.util.Date())
                            com.swamendu.cckhata.data.PenDrive.snapshot(db, java.io.File(dir, "cc-khata-" + stamp + ".db"))
                        }
                        ok = r.ok
                        msg = com.swamendu.cckhata.data.PenDrive.describe(r)
                        busy = false
                    }
                }, modifier = Modifier.testTag("penCopy")) {
                    Text(if (busy) "writing..." else "Write a copy", fontSize = 14.sp)
                }
            }
            if (msg.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                OutcomeLine(msg, ok)
            }
        }
    }
}

/**
 * The last things that happened, newest first.
 *
 * A crash report says why the window vanished. This says why the shop pressed Print three times and
 * got nothing - which is the question that actually gets asked on a counter.
 */
@Composable
fun TrailCard(db: Db) {
    var tick by remember { mutableStateOf(0) }
    var msg by remember { mutableStateOf("") }
    // the file the shop just wrote, so it can be opened instead of hunted for
    var lastFile by remember { mutableStateOf<java.io.File?>(null) }
    val events = remember(tick) { com.swamendu.cckhata.data.Diag.recent(80) }
    ShopCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Text("What happened", fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text("The last " + events.size + " event(s). A refused print, a bill that would not save, a phone that could not be reached.",
                fontSize = 13.sp, color = Muted)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { tick++ }, modifier = Modifier.testTag("trailRefresh")) { Text("Refresh") }
                Button(onClick = {
                    try {
                        val out = java.io.File(System.getProperty("java.io.tmpdir"), "cc-khata-what-happened.txt")
                        val fmt = java.text.SimpleDateFormat("dd/MM/yy HH:mm", java.util.Locale.ENGLISH)
                        val trail = com.swamendu.cckhata.data.ShopSettings.changes(db, 200)
                            .joinToString("") { e ->
                                fmt.format(java.util.Date(e.ms)) + "  " + e.who + "  " + e.action + "  " + e.detail + "\n"
                            }
                        val n = com.swamendu.cckhata.data.Diag.export(out, "1.0.0", "PP26.13", trail)
                        lastFile = out
                        msg = "Wrote " + n + " event(s) to " + out.absolutePath
                    } catch (e: Exception) {
                        msg = "Could not write the file: " + (e.message ?: e.toString())
                    }
                }, modifier = Modifier.testTag("trailExport")) { Text("Save what happened") }
                OutlinedButton(onClick = {
                    com.swamendu.cckhata.data.Diag.clear(); tick++
                }) { Text("Clear") }
                // a path on screen is not a file anyone can send; open the folder instead
                lastFile?.let { f ->
                    OutlinedButton(
                        onClick = {
                            try {
                                if (java.awt.Desktop.isDesktopSupported()) {
                                    java.awt.Desktop.getDesktop().open(f.absoluteFile.parentFile)
                                } else msg = "This machine cannot open a folder; the file is at " + f.absolutePath
                            } catch (e: Exception) { msg = "Could not open the folder: " + (e.message ?: e.toString()) }
                        },
                        modifier = Modifier.testTag("trailFolder")
                    ) { Text("Show in folder") }
                    OutlinedButton(
                        onClick = {
                            try {
                                val uri = java.net.URI("mailto:?subject=cc%20khata%20diagnostics&body=" +
                                    java.net.URLEncoder.encode(
                                        "The diagnostics file is attached by hand from: " + f.absolutePath, "UTF-8"))
                                java.awt.Desktop.getDesktop().mail(uri)
                            } catch (e: Exception) { msg = "Could not open mail: " + (e.message ?: e.toString()) }
                        },
                        modifier = Modifier.testTag("trailMail")
                    ) { Text("Mail it") }
                }
            }
            if (msg.isNotBlank()) { Spacer(Modifier.height(6.dp)); Text(msg, fontSize = 13.sp) }
            Spacer(Modifier.height(8.dp))
            if (events.isEmpty()) {
                Text("Nothing has been recorded yet.", fontSize = 13.sp, color = Muted)
            } else {
                events.forEach { e ->
                    Text(e.line(), fontSize = 12.sp, color = Ink)
                }
            }
        }
    }
}

/**
 * The brand audit: a rep scans serials, and a manager signs it off.
 *
 * This sits on the same screen as the quantity count, because a shop should not have to remember
 * which of two audits it opened. A rep scans his own brand; a handset of another brand is refused
 * with the reason, and the refusal is kept so the manager can see it was attempted.
 */
@Composable
private fun BrandAuditCard(db: Db, reload: Int, onChanged: () -> Unit) {
    val branch = remember { com.swamendu.cckhata.data.Branches.active(db)?.code ?: "S01" }
    var byName by remember { mutableStateOf("") }
    var auditId by remember { mutableStateOf(0L) }
    var serial by remember { mutableStateOf("") }
    var verifyBy by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }

    val state = remember(reload, auditId) { if (auditId > 0) com.swamendu.cckhata.data.BrandAudit.stateOf(db, auditId) else "" }
    val brand = remember(reload, auditId) { if (auditId > 0) com.swamendu.cckhata.data.BrandAudit.brandOfAudit(db, auditId) else "" }
    val lines = remember(reload, auditId) {
        if (auditId > 0) com.swamendu.cckhata.data.BrandAudit.lines(db, auditId) else emptyList()
    }
    val counts = remember(reload, auditId) {
        if (auditId > 0) com.swamendu.cckhata.data.BrandAudit.summary(db, auditId) else (0 to 0)
    }
    val expected = remember(reload, auditId, brand) {
        if (brand.isNotBlank()) com.swamendu.cckhata.data.BrandAudit.expected(db, branch, brand) else 0
    }

    ShopCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text("Brand audit", fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text("A sales rep audits the brand he is assigned, and no other. A manager signs it off.",
                fontSize = 13.sp, color = Muted)

            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(byName, { byName = it }, label = { Text("Sales rep") },
                    singleLine = true, modifier = Modifier.weight(1f).testTag("baRep"))
                Button(
                    onClick = {
                        try {
                            auditId = com.swamendu.cckhata.data.BrandAudit.start(db, branch, byName.trim())
                            val b = com.swamendu.cckhata.data.BrandAudit.brandOfAudit(db, auditId)
                            msg = "Audit started for " + b
                            onChanged()
                        } catch (e: Exception) { msg = e.message ?: "Could not start" }
                    },
                    modifier = Modifier.testTag("baStart")
                ) { Text("Start") }
            }

            if (auditId > 0L) {
                Spacer(Modifier.height(8.dp))
                val v = remember(reload, auditId) {
                    if (auditId > 0) com.swamendu.cckhata.data.BrandAudit.variance(db, auditId) else null
                }
                Text("Auditing " + brand + "  ·  " + state, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                if (v != null) {
                    Text(v.line() + (if (v.missing > 0) "   ← " + v.missing + " unaccounted" else "   ← nothing missing"),
                        fontSize = 14.sp, color = if (v.missing > 0) Warn else Success)
                }

                if (state == com.swamendu.cckhata.data.BrandAudit.OPEN) {
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(serial, { serial = it.trim() }, label = { Text("Serial / IMEI") },
                            singleLine = true, modifier = Modifier.weight(1f).testTag("baSerial"))
                        Button(
                            onClick = {
                                val r = com.swamendu.cckhata.data.BrandAudit.scan(db, auditId, serial)
                                msg = r.text
                                if (r.ok) serial = ""
                                com.swamendu.cckhata.data.Diag.note("audit",
                                    (if (r.ok) "found " else "refused ") + serial + " on audit " + auditId)
                                onChanged()
                            },
                            modifier = Modifier.testTag("baScan")
                        ) { Text("Scan") }
                    }

                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(verifyBy, { verifyBy = it }, label = { Text("Manager") },
                            singleLine = true, modifier = Modifier.weight(1f).testTag("baManager"))
                        OutlinedTextField(note, { note = it }, label = { Text("Note") },
                            singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                val why = com.swamendu.cckhata.data.BrandAudit.verify(db, auditId, verifyBy.trim(), true, note)
                                msg = why ?: "Verified by " + verifyBy
                                onChanged()
                            },
                            modifier = Modifier.testTag("baVerify")
                        ) { Text("Verify") }
                        OutlinedButton(
                            onClick = {
                                val why = com.swamendu.cckhata.data.BrandAudit.verify(db, auditId, verifyBy.trim(), false, note)
                                msg = why ?: "Disputed by " + verifyBy
                                onChanged()
                            }
                        ) { Text("Dispute") }
                        // an abandoned count must be closable, or two open audits of one shelf sit
                        // beside each other and neither is the truth
                        OutlinedButton(
                            onClick = {
                                val why = com.swamendu.cckhata.data.BrandAudit.close(db, auditId, verifyBy.trim(), note)
                                msg = why ?: "Closed unfinished by " + verifyBy
                                onChanged()
                            },
                            modifier = Modifier.testTag("baClose")
                        ) { Text("Close unfinished") }
                    }
                }

                if (msg.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(msg, fontSize = 14.sp, color = Muted)
                }

                Spacer(Modifier.height(8.dp))
                if (lines.isEmpty()) {
                    Text("Nothing scanned yet.", fontSize = 13.sp, color = Muted)
                } else {
                    lines.takeLast(12).reversed().forEach { l ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                            Text(l.serial, fontSize = 13.sp, modifier = Modifier.weight(1.2f))
                            Text(l.model, fontSize = 13.sp, modifier = Modifier.weight(1.4f))
                            Text(if (l.result == "found") "found" else "refused",
                                fontSize = 13.sp, color = if (l.result == "found") Success else Warn)
                        }
                    }
                }
            }
        }
    }
}

/**
 * What was changed, by whom, and when.
 *
 * The shop already wrote this down - a settings change, a person's brand - but nothing showed it, so
 * the record existed and nobody could read it. A trail no one can open is a trail that answers no
 * question.
 */
@Composable
private fun ChangeLogCard(db: Db) {
    var tick by remember { mutableStateOf(0) }
    val entries = remember(tick) { com.swamendu.cckhata.data.ShopSettings.changes(db, 60) }
    ShopCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Text("What was changed", fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text("Settings and people, as they were altered. Nothing here is ever edited or deleted.",
                fontSize = 13.sp, color = Muted)
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = { tick++ }, modifier = Modifier.testTag("changesRefresh")) { Text("Refresh") }
            Spacer(Modifier.height(8.dp))
            if (entries.isEmpty()) {
                Text("Nothing has been changed yet.", fontSize = 13.sp, color = Muted)
            } else {
                val fmt = java.text.SimpleDateFormat("dd/MM/yy HH:mm", java.util.Locale.ENGLISH)
                entries.forEach { e ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                        Text(fmt.format(java.util.Date(e.ms)), fontSize = 12.sp, color = Muted,
                            modifier = Modifier.width(110.dp))
                        Text(e.who, fontSize = 12.sp, modifier = Modifier.width(120.dp))
                        Text(e.action, fontSize = 12.sp, color = Muted, modifier = Modifier.width(130.dp))
                        Text(e.detail, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}
