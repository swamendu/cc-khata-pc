package com.swamendu.cckhata.pc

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

const val APP_VERSION = "1.0.0-PP13.3b"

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
            state = WindowState(size = DpSize(1200.dp, 800.dp))
        ) {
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
