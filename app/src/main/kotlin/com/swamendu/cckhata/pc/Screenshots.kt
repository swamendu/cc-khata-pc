package com.swamendu.cckhata.pc

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.swamendu.cckhata.data.Db
import com.swamendu.cckhata.data.Schema
import com.swamendu.cckhata.data.UserRow
import com.swamendu.cckhata.domain.Role
import java.io.File

/**
 * Renders every screen to a PNG without a window and without a desktop.
 *
 * Compose draws into a Skia surface offscreen, so the pictures are of the real composables with
 * real data in a real database - not mock-ups. This is how the UI can be looked at in CI, where
 * there is no display to photograph.
 */
object Screenshots {

    @OptIn(ExperimentalComposeUiApi::class)
    private fun shot(file: File, height: Int = 820,
                     content: @androidx.compose.runtime.Composable () -> Unit): Boolean = try {
        val scene = ImageComposeScene(width = 1280, height = height, density = Density(1f), content = content)
        try {
            val image = scene.render(1_000_000_000L)
            val data = image.encodeToData() ?: return false
            file.writeBytes(data.bytes)
            println("  wrote " + file.name + "  " + file.length() + " bytes")
            true
        } finally {
            scene.close()
        }
    } catch (e: Throwable) {
        println("  FAIL  " + file.name + ": " + (e.message ?: e.toString()))
        e.printStackTrace()
        false
    }

    fun renderAll(dir: File): Int {
        dir.mkdirs()
        val dbFile = File.createTempFile("cckhata-shots", ".db")
        val db = Db.open(dbFile.absolutePath)
        Schema.create(db)
        Schema.migrateToPaise(db)
        Repo.seedSample(db)
        val user = UserRow(1, "Ramesh", Role.OWNER, true)

        var ok = 0
        var total = 0
        fun go(name: String, body: @androidx.compose.runtime.Composable () -> Unit) {
            total++
            if (shot(File(dir, name), content = body)) ok++
        }

        go("00-login.png") { LoginScreen(db) { } }
        go("01-dashboard.png") { App(db, dbFile.absolutePath, user, {}, Screen.Dashboard) }
        go("02-new-bill.png") { App(db, dbFile.absolutePath, user, {}, Screen.Bill) }
        go("03a-reports.png") { App(db, dbFile.absolutePath, user, {}, Screen.Reports) }
        go("03b-report.png") { App(db, dbFile.absolutePath, user, {}, Screen.Report) }
        go("03-bills.png") { App(db, dbFile.absolutePath, user, {}, Screen.Bills) }
        go("03c-ledger.png") { App(db, dbFile.absolutePath, user, {}, Screen.Ledger) }
        go("04-margin.png") { App(db, dbFile.absolutePath, user, {}, Screen.Margin) }
        go("05-gstr1.png") { App(db, dbFile.absolutePath, user, {}, Screen.Gst) }
        go("06-stock.png") { App(db, dbFile.absolutePath, user, {}, Screen.Stock) }
        go("07-receive.png") { App(db, dbFile.absolutePath, user, {}, Screen.Grn) }
        go("06a-serial.png") { App(db, dbFile.absolutePath, user, {}, Screen.Serial) }
        go("06b-catalogue.png") { App(db, dbFile.absolutePath, user, {}, Screen.Master) }
        go("07b-purchases.png") { App(db, dbFile.absolutePath, user, {}, Screen.Purchases) }
        go("08-schemes.png") { App(db, dbFile.absolutePath, user, {}, Screen.Schemes) }
        go("08b-pricelist.png") { App(db, dbFile.absolutePath, user, {}, Screen.PriceList) }
        go("08c-finance.png") { App(db, dbFile.absolutePath, user, {}, Screen.Finance) }
        go("09-tradein.png") { App(db, dbFile.absolutePath, user, {}, Screen.TradeIn) }
        go("10-audit.png") { App(db, dbFile.absolutePath, user, {}, Screen.Audit) }
        go("11-customers.png") { App(db, dbFile.absolutePath, user, {}, Screen.Customers) }
        go("12-backup.png") { App(db, dbFile.absolutePath, user, {}, Screen.Backup) }
        // the same screen with room to spare: if the overlap goes away, it was never a layout
        // mistake but the window running out of height
        go("12c-backup-alone.png") { backupScreenAlone(db) }
        total++
        if (shot(File(dir, "12d-backup-alone-tall.png"), height = 1500) { backupScreenAlone(db) }) ok++
        total++
        if (shot(File(dir, "12b-backup-tall.png"), height = 1500) {
                App(db, dbFile.absolutePath, user, {}, Screen.Backup)
            }) ok++
        go("13-hub.png") { App(db, dbFile.absolutePath, user, {}, Screen.Server) }
        go("14-people.png") { App(db, dbFile.absolutePath, user, {}, Screen.Users) }
        go("14b-settings.png") { App(db, dbFile.absolutePath, user, {}, Screen.Shop) }
        go("15-printer.png") { App(db, dbFile.absolutePath, user, {}, Screen.Settings) }
        go("15b-diagnostics.png") { App(db, dbFile.absolutePath, user, {}, Screen.Developer) }
        go("16-about.png") { App(db, dbFile.absolutePath, user, {}, Screen.About) }

        db.close()
        dbFile.delete()
        File(dbFile.absolutePath + "-wal").delete()
        File(dbFile.absolutePath + "-shm").delete()
        println("")
        println("rendered " + ok + " of " + total + " screens into " + dir.absolutePath)
        return if (ok == total) 0 else 1
    }
}
