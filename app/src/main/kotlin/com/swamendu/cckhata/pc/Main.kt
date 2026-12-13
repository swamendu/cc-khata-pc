package com.swamendu.cckhata.pc

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.window.application
import com.swamendu.cckhata.data.Db
import com.swamendu.cckhata.data.Schema
import java.io.File

const val APP_VERSION = "1.0.0-PP18.2b"

fun dbFile(): File {
    val base = System.getenv("APPDATA")?.let { File(it) }
        ?: File(System.getProperty("user.home"), ".cckhata")
    val dir = File(base, "cc-khata")
    dir.mkdirs()
    return File(dir, "cckhata.db")
}

fun main(args: Array<String>) {
    if (args.contains("--version")) {
        println("cc khata $APP_VERSION")
        return
    }
    if (args.contains("--selftest")) {
        kotlin.system.exitProcess(SelfTest.run())
    }
    if (args.contains("--demo-invoice")) {
        val dir = args.getOrNull(args.indexOf("--demo-invoice") + 1) ?: "demo"
        kotlin.system.exitProcess(Demos.invoice(java.io.File(dir)))
    }
    if (args.contains("--screenshots")) {
        val dir = args.getOrNull(args.indexOf("--screenshots") + 1) ?: "screenshots"
        kotlin.system.exitProcess(Screenshots.renderAll(java.io.File(dir)))
    }
    val file = dbFile()
    // before anything else: if the app falls over, there must be something to read afterwards
    com.swamendu.cckhata.data.CrashLog.install(
        file.absoluteFile.parentFile ?: java.io.File("."), APP_VERSION)
    application {
        val db = remember { Db.open(file.absolutePath).also { Schema.create(it); Schema.migrateToPaise(it) } }
        var user by remember { mutableStateOf<com.swamendu.cckhata.data.UserRow?>(null) }
        Window(
            onCloseRequest = ::exitApplication,
            title = "cc khata $APP_VERSION",
            // 1366x768 is the commonest counter screen, and Windows takes 48 px for the taskbar
            // and 32 for the title bar - leaving 688 px of client height. A window that asks for
            // 800 puts the bottom of every screen, including the bill's pinned total, off the
            // glass on exactly the machine most shops own.
            state = WindowState(size = DpSize(1200.dp, 688.dp))
        ) {
            // and it must not be shrunk below the point where the app stops working
            LaunchedEffect(Unit) { window.minimumSize = java.awt.Dimension(1000, 620) }
            val signedIn = user
            if (signedIn == null) {
                LoginScreen(db, file.absolutePath) { user = it }
            } else if (!com.swamendu.cckhata.data.Onboarding.isSetUp(db)) {
                OnboardingScreen(db) { user = signedIn }
            } else {
                App(db, file.absolutePath, signedIn, onLogout = { user = null })
            }
        }
    }
}
