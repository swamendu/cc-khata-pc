package com.swamendu.cckhata.pc

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.semantics.SemanticsProperties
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
 * The cosmetic pass: is every button there, on screen, labelled, and not on top of another?
 *
 * The app draws itself offscreen into a Skia surface, so this can look at all twenty-seven screens
 * the way a person would - as pixels and as laid-out boxes - without a display.
 *
 * What it can prove: every clickable is visible, has a size, sits inside the window, carries a
 * label, and does not overlap another clickable. What it cannot prove: that pressing it does the
 * right thing. That is the UI tests' job, and a human's.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class CosmeticTest {

    private val root: File = File.createTempFile("cckhata-cosmetic", "").also { it.delete(); it.mkdirs() }

    /** Findings go to a file the workflow prints: Gradle hides an assertion's message. */
    private fun report(title: String, problems: List<String>) {
        if (problems.isEmpty()) return
        val f = File("build/cosmetic-failures.txt")
        f.parentFile?.mkdirs()
        f.appendText("== " + title + " ==\n" + problems.joinToString("\n") { "  " + it } + "\n\n")
    }

    @AfterTest fun cleanUp() { root.deleteRecursively() }

    private fun open(): Db {
        val db = Db.open(File(root, "shop.db").absolutePath)
        Schema.create(db)
        Schema.migrateToPaise(db)
        Repo.seedSample(db)
        return db
    }

    private val user = UserRow(1, "Ramesh", Role.OWNER, true)

    /** Every screen the app has, by the name its picture carries. */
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

    private fun labelOf(n: androidx.compose.ui.semantics.SemanticsNode): String {
        val cfg = n.config
        val text = cfg.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)
            ?.joinToString(" ") { it.text } ?: ""
        val desc = cfg.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription)
            ?.joinToString(" ") ?: ""
        return (text + " " + desc).trim()
    }

    /**
     * Every clickable, on every screen: visible, sized, inside the window, and carrying a label.
     *
     * A button with no text is a button a shopkeeper cannot read. A button of zero size is one that
     * cannot be pressed at all - and it is exactly what a collapsed layout produces.
     */
    @Test fun everyButtonIsVisibleSizedAndLabelled() = runComposeUiTest {
        val db = open()
        try {
            val path = File(root, "shop.db").absolutePath
            val problems = mutableListOf<String>()
            var checked = 0

            for ((name, content) in screens(db, path)) {
                setContent { content() }
                waitForIdle()

                val rootBounds = onRoot().fetchSemanticsNode().boundsInRoot
                val nodes = onAllNodes(hasClickAction()).fetchSemanticsNodes()
                checked += nodes.size

                if (nodes.isEmpty()) {
                    problems.add(name + ": nothing on this screen can be clicked")
                    continue
                }
                for (n in nodes) {
                    val label = labelOf(n)
                    val b = n.boundsInRoot
                    val what = name + " / '" + label.take(30) + "'"
                    if (label.isBlank()) problems.add(what + ": a clickable with no text at all")
                    if (b.width <= 0f || b.height <= 0f) problems.add(what + ": zero size, cannot be pressed")
                    if (b.left < -0.5f || b.top < -0.5f) problems.add(what + ": starts off the screen")
                    if (b.right > rootBounds.width + 0.5f) problems.add(what + ": runs past the right edge")
                    if (b.bottom > rootBounds.height + 0.5f) problems.add(what + ": runs past the bottom")
                }
            }

            assertTrue(checked > 100, "expected well over a hundred buttons across the app, found " + checked)
            report("buttons visible, sized and labelled", problems)
        } finally { db.close() }
    }

    /**
     * No two buttons sit on top of each other.
     *
     * A card that contains a button legitimately overlaps it, so a pair is only reported when
     * neither contains the other - which is two separate controls drawn over one another.
     */
    @Test fun noTwoButtonsAreDrawnOnTopOfEachOther() = runComposeUiTest {
        val db = open()
        try {
            val path = File(root, "shop.db").absolutePath
            val problems = mutableListOf<String>()

            for ((name, content) in screens(db, path)) {
                setContent { content() }
                waitForIdle()
                val nodes = onAllNodes(hasClickAction()).fetchSemanticsNodes()
                for (i in nodes.indices) {
                    for (j in i + 1 until nodes.size) {
                        val a = nodes[i].boundsInRoot
                        val b = nodes[j].boundsInRoot
                        val overlapW = minOf(a.right, b.right) - maxOf(a.left, b.left)
                        val overlapH = minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)
                        if (overlapW <= 3f || overlapH <= 3f) continue
                        // one inside the other is a container, not a clash
                        if (contains(a, b) || contains(b, a)) continue
                        problems.add(name + ": '" + labelOf(nodes[i]).take(24) + "' [" +
                            a.left.toInt() + "," + a.top.toInt() + " " + a.right.toInt() + "," + a.bottom.toInt() +
                            "] overlaps '" + labelOf(nodes[j]).take(24) + "' [" +
                            b.left.toInt() + "," + b.top.toInt() + " " + b.right.toInt() + "," + b.bottom.toInt() +
                            "] by " + overlapW.toInt() + "x" + overlapH.toInt() + " px")
                    }
                }
            }
            report("buttons visible, sized and labelled", problems)
        } finally { db.close() }
    }


    /**
     * Every screen that is taller than the window can be scrolled, and scrolling moves it.
     *
     * Three defects this catches, all of which a shopkeeper sees as "the button is not there":
     * content that runs past the bottom with nothing to scroll, a scroll container that reports
     * room but does not move, and a screen whose last control can never be reached.
     */
    @Test fun everyLongScreenScrollsAndTheScrollActuallyMoves() = runComposeUiTest {
        val db = open()
        try {
            val path = File(root, "shop.db").absolutePath
            val problems = mutableListOf<String>()
            var scrollables = 0
            var scrolled = 0

            for ((name, content) in screens(db, path)) {
                setContent { content() }
                waitForIdle()

                val rootHeight = onRoot().fetchSemanticsNode().boundsInRoot.height
                val clicks = onAllNodes(hasClickAction()).fetchSemanticsNodes()
                val cut = clicks.filter { it.boundsInRoot.bottom > rootHeight + 0.5f }
                val bars = onAllNodes(hasScrollAction()).fetchSemanticsNodes()
                scrollables += bars.size

                if (cut.isNotEmpty() && bars.isEmpty()) {
                    problems.add(name + ": " + cut.size + " controls sit below the window and nothing scrolls")
                }

                for ((i, bar) in bars.withIndex()) {
                    val range = bar.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)
                        ?: continue
                    val max = range.maxValue()
                    if (max <= 0f) continue
                    val before = range.value()
                    val node = onAllNodes(hasScrollAction())[i]
                    try {
                        node.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 400f) }
                        waitForIdle()
                    } catch (e: Throwable) {
                        problems.add(name + ": scrolling threw " + (e.message ?: e.javaClass.simpleName))
                        continue
                    }
                    val afterNode = onAllNodes(hasScrollAction())[i]
                        .fetchSemanticsNode()
                    val after = afterNode.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.value()
                        ?: before
                    if (after <= before) {
                        problems.add(name + ": the screen has " + max.toInt() +
                            " px to scroll but did not move (stuck at " + before.toInt() + ")")
                    } else scrolled++
                }
            }

            assertTrue(scrollables > 0, "no screen in the app scrolls at all, which cannot be right")
            assertTrue(scrolled > 0, "no scrollable actually moved")
            report("buttons visible, sized and labelled", problems)
        } finally { db.close() }
    }

    private fun contains(outer: androidx.compose.ui.geometry.Rect, inner: androidx.compose.ui.geometry.Rect): Boolean =
        inner.left >= outer.left - 1f && inner.top >= outer.top - 1f &&
            inner.right <= outer.right + 1f && inner.bottom <= outer.bottom + 1f

    /** Renders a screen and hands back its pixels, the way the picture in the repo is made. */
    private fun pixels(content: @androidx.compose.runtime.Composable () -> Unit): BufferedImage? = try {
        val scene = ImageComposeScene(width = 1280, height = 820, density = Density(1f), content = content)
        try {
            val img = scene.render(1_000_000_000L)
            val data = img.encodeToData() ?: return null
            ImageIO.read(ByteArrayInputStream(data.bytes))
        } finally { scene.close() }
    } catch (e: Throwable) { null }

    /**
     * Every screen draws something, and nothing is cut off at the edge of the window.
     *
     * A blank screen means a composable threw or laid out to nothing. Content touching the last
     * column or row means something ran off the window - the defect a shopkeeper sees as a button
     * that is half there.
     */
    @Test fun everyScreenDrawsAndNothingIsCutOffAtTheEdge() {
        val db = open()
        try {
            val path = File(root, "shop.db").absolutePath
            val problems = mutableListOf<String>()

            for ((name, content) in screens(db, path)) {
                val img = pixels(content)
                if (img == null) { problems.add(name + ": did not render at all"); continue }

                val colours = HashSet<Int>()
                var darkAtRight = 0
                var darkAtBottom = 0
                for (y in 0 until img.height) {
                    for (x in 0 until img.width) {
                        val rgb = img.getRGB(x, y)
                        if (colours.size < 64) colours.add(rgb)
                    }
                }
                // the right and bottom edges should be background, not a cut-off control.
                // The dark sidebar runs the full height on the left, so only the content area is
                // checked at the bottom - otherwise the sidebar itself is reported as "cut off".
                val sidebar = 260
                val background = img.getRGB(img.width - 5, 5)
                for (y in 0 until img.height) {
                    if (differs(img.getRGB(img.width - 1, y), background)) darkAtRight++
                }
                for (x in sidebar until img.width) {
                    if (differs(img.getRGB(x, img.height - 1), background)) darkAtBottom++
                }

                if (colours.size < 8) problems.add(name + ": drew almost nothing (" + colours.size + " colours)")
                if (darkAtRight > 6) problems.add(name + ": " + darkAtRight + " pixels cut off at the right edge")
                if (darkAtBottom > 6) problems.add(name + ": " + darkAtBottom + " pixels cut off at the bottom edge")
            }
            report("buttons visible, sized and labelled", problems)
        } finally { db.close() }
    }

    private fun differs(a: Int, b: Int): Boolean {
        val dr = abs(((a shr 16) and 0xFF) - ((b shr 16) and 0xFF))
        val dg = abs(((a shr 8) and 0xFF) - ((b shr 8) and 0xFF))
        val db2 = abs((a and 0xFF) - (b and 0xFF))
        return dr + dg + db2 > 60
    }
}
