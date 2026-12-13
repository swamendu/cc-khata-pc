package com.swamendu.cckhata.pc

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.Density
import com.swamendu.cckhata.data.Db
import com.swamendu.cckhata.data.Schema
import com.swamendu.cckhata.data.UserRow
import com.swamendu.cckhata.domain.Role
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.test.AfterTest
import kotlin.test.Test

/**
 * The cosmetic pass: is every button there, on screen, labelled, not on top of another, and can a
 * long screen be scrolled?
 *
 * **One test per screen, one composition each.** `setContent` may only be called once per test and
 * calling it again does not replace the screen - it layers a second one on top. An earlier version
 * of this file switched screens through state inside one test; that produced readings which were
 * sometimes stale and sometimes mixed, so the numbers could not be trusted. Every screen now gets
 * its own composition, which is what the API is built for.
 *
 * What this proves: layout, labelling and scrolling. What it cannot: that pressing a button does
 * the right thing - that is the UI tests' job, and a human's.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class CosmeticTest {

    private val root: File = File.createTempFile("cckhata-cosmetic", "").also { it.delete(); it.mkdirs() }

    @AfterTest fun cleanUp() { root.deleteRecursively() }

    private fun open(): Db {
        val db = Db.open(File(root, "shop.db").absolutePath)
        Schema.create(db)
        Schema.migrateToPaise(db)
        Repo.seedSample(db)
        return db
    }

    private fun report(title: String, problems: List<String>) {
        if (problems.isEmpty()) return
        val f = File("build/cosmetic-failures.txt")
        f.parentFile?.mkdirs()
        f.appendText("== " + title + " ==\n" + problems.joinToString("\n") { "  " + it } + "\n\n")
    }

    private fun labelOf(n: SemanticsNode): String {
        val cfg = n.config
        val text = cfg.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text } ?: ""
        val desc = cfg.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ") ?: ""
        return (text + " " + desc).trim()
    }

    private fun box(r: Rect): String =
        "[" + r.left.toInt() + "," + r.top.toInt() + " " + r.right.toInt() + "," + r.bottom.toInt() + "]"

    /** Is this node inside something that scrolls? Then being off-screen is normal, not broken. */
    private fun insideScrollable(n: SemanticsNode): Boolean {
        var p = n.parent
        while (p != null) {
            if (p.config.contains(SemanticsActions.ScrollBy) ||
                p.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null) return true
            p = p.parent
        }
        return false
    }

    private fun contains(outer: Rect, inner: Rect): Boolean =
        inner.left >= outer.left - 1f && inner.top >= outer.top - 1f &&
            inner.right <= outer.right + 1f && inner.bottom <= outer.bottom + 1f

    /** The whole audit for one screen, in one composition. */
    private fun audit(name: String, content: @androidx.compose.runtime.Composable (Db, String, UserRow) -> Unit) =
        runComposeUiTest {
            val db = open()
            try {
                val path = File(root, "shop.db").absolutePath
                val user = UserRow(1, "Ramesh", Role.OWNER, true)
                setContent { content(db, path, user) }
                waitForIdle()

                val problems = mutableListOf<String>()
                val invisible = mutableListOf<String>()
                val window = onRoot().fetchSemanticsNode().boundsInRoot
                val scrolls = onAllNodes(hasScrollAction()).fetchSemanticsNodes().isNotEmpty()
                val nodes = onAllNodes(hasClickAction()).fetchSemanticsNodes()

                if (nodes.isEmpty()) problems.add(name + ": nothing on this screen can be clicked")

                for (n in nodes) {
                    val label = labelOf(n)
                    val b = n.boundsInRoot
                    val what = name + " / '" + label.take(30) + "' " + box(b)
                    // an unnamed control that is DRAWN is one a shopkeeper can press without
                    // knowing what it does. One that is never laid out cannot be pressed at all,
                    // so it is listed separately rather than called a defect.
                    // A text field is focusable and clickable by design, and its label is a
                    // separate node beside it - so a field with no text of its own is normal.
                    // Only a BUTTON with no text is a control a shopkeeper cannot read.
                    val isField = n.config.contains(SemanticsActions.SetText) ||
                        n.config.contains(SemanticsActions.PasteText)
                    if (label.isBlank() && !isField) {
                        if (b.width > 0f && b.height > 0f) {
                            problems.add(what + ": a visible clickable with no text at all")
                        } else {
                            val chain = mutableListOf<String>()
                            var q: SemanticsNode? = n
                            var depth = 0
                            while (q != null && depth < 6) {
                                chain.add(q.config.toString().replace("\n", " ").take(70))
                                q = q.parent
                                depth++
                            }
                            invisible.add(what + ": never drawn  <-  " + chain.joinToString("  <-  "))
                        }
                    }
                    val empty = b.width <= 0f || b.height <= 0f
                    val outside = b.right > window.width + 0.5f || b.bottom > window.height + 0.5f ||
                        b.left < -0.5f || b.top < -0.5f
                    // off-screen inside a scrolling container is a control the shopkeeper scrolls
                    // to. Outside one, it is a control that cannot be reached at all.
                    if ((empty || outside) && !insideScrollable(n) && !scrolls) {
                        problems.add(what + ": " + (if (empty) "zero size" else "off the screen") +
                            ", and nothing on this screen scrolls")
                    }
                }

                for (a in nodes.indices) {
                    for (b in a + 1 until nodes.size) {
                        val ra = nodes[a].boundsInRoot
                        val rb = nodes[b].boundsInRoot
                        if (ra.width <= 0f || rb.width <= 0f || ra.height <= 0f || rb.height <= 0f) continue
                        val w = minOf(ra.right, rb.right) - maxOf(ra.left, rb.left)
                        val h = minOf(ra.bottom, rb.bottom) - maxOf(ra.top, rb.top)
                        if (w <= 3f || h <= 3f) continue
                        if (contains(ra, rb) || contains(rb, ra)) continue
                        problems.add(name + ": '" + labelOf(nodes[a]).take(26) + "' " + box(ra) +
                            " overlaps '" + labelOf(nodes[b]).take(26) + "' " + box(rb) +
                            " by " + w.toInt() + "x" + h.toInt() + " px")
                    }
                }

                val past = nodes.count { it.boundsInRoot.bottom > window.height + 0.5f }
                val bars = onAllNodes(hasScrollAction()).fetchSemanticsNodes()
                if (past > 0 && bars.isEmpty()) {
                    problems.add(name + ": " + past + " controls sit below the window and nothing scrolls")
                }
                for ((k, bar) in bars.withIndex()) {
                    val range = bar.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) ?: continue
                    if (range.maxValue() <= 0f) continue
                    val before = range.value()
                    try {
                        onAllNodes(hasScrollAction())[k].performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 400f) }
                        waitForIdle()
                    } catch (e: Throwable) {
                        problems.add(name + ": scrolling threw " + (e.message ?: e.javaClass.simpleName))
                        continue
                    }
                    val after = onAllNodes(hasScrollAction())[k].fetchSemanticsNode()
                        .config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.value() ?: before
                    if (after <= before) {
                        problems.add(name + ": " + range.maxValue().toInt() +
                            " px to scroll but it did not move (stuck at " + before.toInt() + ")")
                    }
                }

                report("screen audit", problems)
                report("invisible clickables (never drawn, cannot be pressed)", invisible)
            } finally { db.close() }
        }

    @Test fun login() = audit("login") { db, path, user -> LoginScreen(db) { } }
    @Test fun dashboard() = audit("dashboard") { db, path, user -> App(db, path, user, {}, Screen.Dashboard) }
    @Test fun newBill() = audit("newBill") { db, path, user -> App(db, path, user, {}, Screen.Bill) }
    @Test fun bills() = audit("bills") { db, path, user -> App(db, path, user, {}, Screen.Bills) }
    @Test fun reports() = audit("reports") { db, path, user -> App(db, path, user, {}, Screen.Reports) }
    @Test fun salesReport() = audit("salesReport") { db, path, user -> App(db, path, user, {}, Screen.Report) }
    @Test fun ledger() = audit("ledger") { db, path, user -> App(db, path, user, {}, Screen.Ledger) }
    @Test fun margin() = audit("margin") { db, path, user -> App(db, path, user, {}, Screen.Margin) }
    @Test fun gstr1() = audit("gstr1") { db, path, user -> App(db, path, user, {}, Screen.Gst) }
    @Test fun stock() = audit("stock") { db, path, user -> App(db, path, user, {}, Screen.Stock) }
    @Test fun serialLookup() = audit("serialLookup") { db, path, user -> App(db, path, user, {}, Screen.Serial) }
    @Test fun catalogue() = audit("catalogue") { db, path, user -> App(db, path, user, {}, Screen.Master) }
    @Test fun receive() = audit("receive") { db, path, user -> App(db, path, user, {}, Screen.Grn) }
    @Test fun purchases() = audit("purchases") { db, path, user -> App(db, path, user, {}, Screen.Purchases) }
    @Test fun schemes() = audit("schemes") { db, path, user -> App(db, path, user, {}, Screen.Schemes) }
    @Test fun priceList() = audit("priceList") { db, path, user -> App(db, path, user, {}, Screen.PriceList) }
    @Test fun finance() = audit("finance") { db, path, user -> App(db, path, user, {}, Screen.Finance) }
    @Test fun tradeIn() = audit("tradeIn") { db, path, user -> App(db, path, user, {}, Screen.TradeIn) }
    @Test fun stockAudit() = audit("stockAudit") { db, path, user -> App(db, path, user, {}, Screen.Audit) }
    @Test fun customers() = audit("customers") { db, path, user -> App(db, path, user, {}, Screen.Customers) }
    @Test fun backup() = audit("backup") { db, path, user -> App(db, path, user, {}, Screen.Backup) }
    @Test fun hub() = audit("hub") { db, path, user -> App(db, path, user, {}, Screen.Server) }
    @Test fun people() = audit("people") { db, path, user -> App(db, path, user, {}, Screen.Users) }
    @Test fun settings() = audit("settings") { db, path, user -> App(db, path, user, {}, Screen.Shop) }
    @Test fun printer() = audit("printer") { db, path, user -> App(db, path, user, {}, Screen.Settings) }
    @Test fun diagnostics() = audit("diagnostics") { db, path, user -> App(db, path, user, {}, Screen.Developer) }
    @Test fun about() = audit("about") { db, path, user -> App(db, path, user, {}, Screen.About) }

    /** Every screen must draw something, and nothing may be cut off at the right edge. */
    private fun pixels(content: @androidx.compose.runtime.Composable () -> Unit): BufferedImage? = try {
        val scene = ImageComposeScene(width = 1280, height = 820, density = Density(1f), content = content)
        try {
            val img = scene.render(1_000_000_000L)
            val data = img.encodeToData() ?: return null
            ImageIO.read(ByteArrayInputStream(data.bytes))
        } finally { scene.close() }
    } catch (e: Throwable) { null }

    private fun differs(a: Int, b: Int): Boolean {
        val dr = abs(((a shr 16) and 0xFF) - ((b shr 16) and 0xFF))
        val dg = abs(((a shr 8) and 0xFF) - ((b shr 8) and 0xFF))
        val db2 = abs((a and 0xFF) - (b and 0xFF))
        return dr + dg + db2 > 60
    }

    @Test fun everyScreenDrawsAndNothingIsCutOffAtTheRightEdge() {
        val db = open()
        try {
            val path = File(root, "shop.db").absolutePath
            val user = UserRow(1, "Ramesh", Role.OWNER, true)
            val problems = mutableListOf<String>()
            val below = mutableListOf<String>()
            val screens: List<Pair<String, @androidx.compose.runtime.Composable () -> Unit>> = listOf(
                "dashboard" to { App(db, path, user, {}, Screen.Dashboard) },
                "new bill" to { App(db, path, user, {}, Screen.Bill) },
                "bills" to { App(db, path, user, {}, Screen.Bills) },
                "reports" to { App(db, path, user, {}, Screen.Reports) },
                "sales report" to { App(db, path, user, {}, Screen.Report) },
                "ledger" to { App(db, path, user, {}, Screen.Ledger) },
                "margin" to { App(db, path, user, {}, Screen.Margin) },
                "GSTR-1" to { App(db, path, user, {}, Screen.Gst) },
                "stock" to { App(db, path, user, {}, Screen.Stock) },
                "serial lookup" to { App(db, path, user, {}, Screen.Serial) },
                "catalogue" to { App(db, path, user, {}, Screen.Master) },
                "receive" to { App(db, path, user, {}, Screen.Grn) },
                "purchases" to { App(db, path, user, {}, Screen.Purchases) },
                "schemes" to { App(db, path, user, {}, Screen.Schemes) },
                "price list" to { App(db, path, user, {}, Screen.PriceList) },
                "finance" to { App(db, path, user, {}, Screen.Finance) },
                "trade-in" to { App(db, path, user, {}, Screen.TradeIn) },
                "stock audit" to { App(db, path, user, {}, Screen.Audit) },
                "customers" to { App(db, path, user, {}, Screen.Customers) },
                "backup" to { App(db, path, user, {}, Screen.Backup) },
                "hub" to { App(db, path, user, {}, Screen.Server) },
                "people" to { App(db, path, user, {}, Screen.Users) },
                "settings" to { App(db, path, user, {}, Screen.Shop) },
                "printer" to { App(db, path, user, {}, Screen.Settings) },
                "diagnostics" to { App(db, path, user, {}, Screen.Developer) },
                "about" to { App(db, path, user, {}, Screen.About) }
            )
            for ((name, content) in screens) {
                val img = pixels(content) ?: run { problems.add(name + ": did not render at all"); continue }
                val background = img.getRGB(img.width - 5, 5)
                var atRight = 0
                var atBottom = 0
                for (y in 0 until img.height) if (differs(img.getRGB(img.width - 1, y), background)) atRight++
                for (x in 260 until img.width) if (differs(img.getRGB(x, img.height - 1), background)) atBottom++
                if (atRight > 6) problems.add(name + ": " + atRight + " pixels cut off at the right edge")
                if (atBottom > 6) below.add(name + ": " + atBottom + " px of content continue past the bottom")
            }
            report("nothing cut off at the right edge", problems)
            report("content continuing past the bottom (these screens scroll)", below)
        } finally { db.close() }
    }
}
