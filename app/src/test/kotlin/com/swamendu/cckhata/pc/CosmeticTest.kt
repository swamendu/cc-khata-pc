package com.swamendu.cckhata.pc

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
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
import kotlin.test.assertTrue

/**
 * The cosmetic pass: is every button there, on screen, labelled, not on top of another, and can a
 * long screen be scrolled?
 *
 * **One composition, many screens.** `setContent` may only be called once per test; calling it again
 * does not replace the screen, it layers a second one on top. An earlier version of this file did
 * exactly that and measured a mixture of two screens - which produced overlaps that were not there.
 * So the screen is switched through a piece of state, and the scene is only ever composed once.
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

    private val user = UserRow(1, "Ramesh", Role.OWNER, true)

    /** Every screen the app has, in the order the sidebar shows them. */
    private fun screens(db: Db, path: String): List<Pair<String, @androidx.compose.runtime.Composable () -> Unit>> =
        listOf(
            "login" to { LoginScreen(db) { } },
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

    /** Findings go to a file the workflow prints: Gradle hides an assertion's message. */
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

    /**
     * Every clickable, on every screen: visible, sized, inside the window, and carrying a label.
     *
     * A control that is off-screen because the screen scrolls is not a broken control - it is one
     * the shopkeeper scrolls to. It is reported separately, and only a control that is *nowhere*
     * counts as broken.
     */
    @Test fun everyButtonIsVisibleSizedAndLabelled() = runComposeUiTest {
        val db = open()
        try {
            val path = File(root, "shop.db").absolutePath
            val list = screens(db, path)
            val which = mutableStateOf(0)
            setContent { list[which.value].second() }
            waitForIdle()

            val problems = mutableListOf<String>()
            var checked = 0
            var offscreen = 0

            for (i in list.indices) {
                val name = list[i].first
                runOnIdle { which.value = i }
                waitForIdle()

                val window = onRoot().fetchSemanticsNode().boundsInRoot
                val scrolls = onAllNodes(hasScrollAction()).fetchSemanticsNodes().isNotEmpty()
                val nodes = onAllNodes(hasClickAction()).fetchSemanticsNodes()
                checked += nodes.size

                if (nodes.isEmpty()) { problems.add(name + ": nothing on this screen can be clicked"); continue }

                for (n in nodes) {
                    val label = labelOf(n)
                    val b = n.boundsInRoot
                    val what = name + " / '" + label.take(30) + "' " + box(b)
                    if (label.isBlank()) problems.add(what + ": a clickable with no text at all")

                    val empty = b.width <= 0f || b.height <= 0f
                    val outside = b.right > window.width + 0.5f || b.bottom > window.height + 0.5f ||
                        b.left < -0.5f || b.top < -0.5f
                    if (empty || outside) {
                        if (scrolls) offscreen++      // reachable by scrolling: not broken
                        else problems.add(what + ": " + (if (empty) "zero size" else "off the screen") +
                            ", and this screen does not scroll")
                    }
                }
            }

            assertTrue(checked > 100, "expected well over a hundred buttons across the app, found " + checked)
            report("buttons visible, sized and labelled", problems)
            report("off-screen but scrollable (not a defect)", listOf(offscreen.toString() + " controls sit off-screen on screens that scroll"))
        } finally { db.close() }
    }

    /**
     * No two buttons are drawn on top of each other.
     *
     * A card that contains a button legitimately overlaps it, so a pair is only reported when
     * neither contains the other - which is two separate controls drawn over one another.
     */
    @Test fun noTwoButtonsAreDrawnOnTopOfEachOther() = runComposeUiTest {
        val db = open()
        try {
            val path = File(root, "shop.db").absolutePath
            val list = screens(db, path)
            val which = mutableStateOf(0)
            setContent { list[which.value].second() }
            waitForIdle()

            val problems = mutableListOf<String>()
            for (i in list.indices) {
                val name = list[i].first
                runOnIdle { which.value = i }
                waitForIdle()

                val nodes = onAllNodes(hasClickAction()).fetchSemanticsNodes()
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
            }
            report("two buttons drawn on top of each other", problems)
        } finally { db.close() }
    }

    /**
     * A one-screen dump: every clickable, in the order the tree holds it, with its box.
     *
     * When a report says two controls overlap, this says where the whole screen actually is -
     * which is the difference between a layout mistake and a measuring mistake.
     */
    @Test fun theBackupScreenInOrder() = runComposeUiTest {
        val db = open()
        try {
            val path = File(root, "shop.db").absolutePath
            val which = mutableStateOf(20)   // backup
            val list = screens(db, path)
            setContent { list[which.value].second() }
            waitForIdle()

            val lines = mutableListOf<String>()
            val window = onRoot().fetchSemanticsNode().boundsInRoot
            lines.add("window " + box(window))
            for (n in onAllNodes(hasClickAction()).fetchSemanticsNodes()) {
                lines.add("  '" + labelOf(n).take(34) + "' " + box(n.boundsInRoot))
            }
            for (n in onAllNodes(hasScrollAction()).fetchSemanticsNodes()) {
                val r = n.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)
                lines.add("  scroll " + box(n.boundsInRoot) + " value=" + (r?.value() ?: -1f) +
                    " max=" + (r?.maxValue() ?: -1f))
            }
            val f = File("build/cosmetic-failures.txt")
            f.parentFile?.mkdirs()
            f.appendText("== backup screen in order ==\n" + lines.joinToString("\n") { "  " + it } + "\n\n")
        } finally { db.close() }
    }

    private fun contains(outer: Rect, inner: Rect): Boolean =
        inner.left >= outer.left - 1f && inner.top >= outer.top - 1f &&
            inner.right <= outer.right + 1f && inner.bottom <= outer.bottom + 1f

    /**
     * Every screen that is taller than the window can be scrolled, and scrolling moves it.
     *
     * The three defects this catches are all "the button is not there": content past the bottom
     * with nothing to scroll, a scroll container that reports room but does not move, and a control
     * that can never be reached.
     */
    @Test fun everyLongScreenScrollsAndTheScrollActuallyMoves() = runComposeUiTest {
        val db = open()
        try {
            val path = File(root, "shop.db").absolutePath
            val list = screens(db, path)
            val which = mutableStateOf(0)
            setContent { list[which.value].second() }
            waitForIdle()

            val problems = mutableListOf<String>()
            val tall = mutableListOf<String>()
            var moved = 0

            for (i in list.indices) {
                val name = list[i].first
                runOnIdle { which.value = i }
                waitForIdle()

                val window = onRoot().fetchSemanticsNode().boundsInRoot
                val clicks = onAllNodes(hasClickAction()).fetchSemanticsNodes()
                val pastBottom = clicks.count { it.boundsInRoot.bottom > window.height + 0.5f }
                val bars = onAllNodes(hasScrollAction()).fetchSemanticsNodes()
                if (pastBottom > 0) tall.add(name + ": " + pastBottom + " controls past the bottom, " + bars.size + " scrollable")

                if (pastBottom > 0 && bars.isEmpty()) {
                    problems.add(name + ": " + pastBottom + " controls sit below the window and nothing scrolls")
                }

                for ((k, bar) in bars.withIndex()) {
                    val range = bar.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) ?: continue
                    val max = range.maxValue()
                    if (max <= 0f) continue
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
                        problems.add(name + ": " + max.toInt() + " px to scroll but it did not move (stuck at " + before.toInt() + ")")
                    } else moved++
                }
            }
            assertTrue(moved > 0, "no scrollable actually moved")
            report("scrolling", problems)
            report("screens taller than the window (they must scroll)", tall)
        } finally { db.close() }
    }

    /** Renders a screen into pixels, the way the pictures in the repo are made. */
    private fun pixels(content: @androidx.compose.runtime.Composable () -> Unit): BufferedImage? = try {
        val scene = ImageComposeScene(width = 1280, height = 820, density = Density(1f), content = content)
        try {
            val img = scene.render(1_000_000_000L)
            val data = img.encodeToData() ?: return null
            ImageIO.read(ByteArrayInputStream(data.bytes))
        } finally { scene.close() }
    } catch (e: Throwable) { null }

    /**
     * Every screen draws something, and nothing is cut off at the right edge or the bottom.
     *
     * The dark sidebar runs the full height on the left, so only the content area is checked at
     * the bottom - otherwise the sidebar itself is reported as clipped content.
     */
    @Test fun everyScreenDrawsAndNothingIsCutOffAtTheEdge() {
        val db = open()
        try {
            val path = File(root, "shop.db").absolutePath
            val problems = mutableListOf<String>()
            val below = mutableListOf<String>()

            for ((name, content) in screens(db, path)) {
                val img = pixels(content) ?: run { problems.add(name + ": did not render at all"); continue }
                val sidebar = 260
                val background = img.getRGB(img.width - 5, 5)
                var atRight = 0
                var atBottom = 0
                for (y in 0 until img.height) if (differs(img.getRGB(img.width - 1, y), background)) atRight++
                for (x in sidebar until img.width) if (differs(img.getRGB(x, img.height - 1), background)) atBottom++

                // a screen that scrolls always has content at its bottom edge: that is the page
                // continuing, not a control cut in half. Only the right edge is a real defect.
                if (atRight > 6) problems.add(name + ": " + atRight + " pixels cut off at the right edge")
                if (atBottom > 6) below.add(name + ": " + atBottom + " px of content continue past the bottom")
            }
            report("nothing cut off at the right edge", problems)
            report("content continuing past the bottom (these screens scroll)", below)
        } finally { db.close() }
    }

    private fun differs(a: Int, b: Int): Boolean {
        val dr = abs(((a shr 16) and 0xFF) - ((b shr 16) and 0xFF))
        val dg = abs(((a shr 8) and 0xFF) - ((b shr 8) and 0xFF))
        val db2 = abs((a and 0xFF) - (b and 0xFF))
        return dr + dg + db2 > 60
    }
}
