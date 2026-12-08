package com.swamendu.cckhata.pc

import com.swamendu.cckhata.data.Db
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket

enum class PrinterMode(val label: String) {
    HTML("Print dialog (any printer)"),
    NETWORK("Network printer (port 9100)"),
    WINDOWS_SHARE("Windows shared printer"),
    FILE("Save the bytes to a file")
}

data class PrinterConfig(
    val mode: PrinterMode = PrinterMode.HTML,
    val target: String = "",
    val width: Int = 48
)

/**
 * Getting the bytes to the paper. Four routes, because a shop's printer is whatever the shop
 * already bought: a thermal roll on the LAN, a shared Windows printer, a plain file, or the
 * ordinary print dialog.
 */
object Printer {

    fun load(db: Db): PrinterConfig {
        fun get(k: String) = db.query("SELECT v FROM meta WHERE k = ?", k).firstOrNull()?.get("v") as? String
        val mode = when (get("printer.mode")) {
            "NETWORK" -> PrinterMode.NETWORK
            "WINDOWS_SHARE" -> PrinterMode.WINDOWS_SHARE
            "FILE" -> PrinterMode.FILE
            else -> PrinterMode.HTML
        }
        val width = (get("printer.width")?.toIntOrNull() ?: 48)
        return PrinterConfig(mode, get("printer.target") ?: "", width)
    }

    fun save(db: Db, cfg: PrinterConfig) {
        db.tx {
            db.update("INSERT OR REPLACE INTO meta(k,v) VALUES('printer.mode',?)", cfg.mode.name)
            db.update("INSERT OR REPLACE INTO meta(k,v) VALUES('printer.target',?)", cfg.target)
            db.update("INSERT OR REPLACE INTO meta(k,v) VALUES('printer.width',?)", cfg.width.toString())
        }
    }

    /** Returns a human sentence for the screen. Throws only when the shop must act. */
    fun send(bytes: ByteArray, cfg: PrinterConfig, inv: String): String {
        val safe = inv.replace("/", "-")
        return when (cfg.mode) {
            PrinterMode.NETWORK -> {
                val (host, port) = parseTarget(cfg.target)
                Socket().use { s ->
                    s.connect(InetSocketAddress(host, port), 4000)
                    s.getOutputStream().write(bytes)
                    s.getOutputStream().flush()
                }
                "Sent " + bytes.size + " bytes to " + host + ":" + port
            }
            PrinterMode.WINDOWS_SHARE -> {
                val f = File(System.getProperty("java.io.tmpdir"), "cckhata-" + safe + ".bin")
                f.writeBytes(bytes)
                val share = cfg.target.trim()
                require(share.isNotEmpty()) { "no shared printer name set" }
                val p = ProcessBuilder("cmd", "/c", "copy", "/b", f.absolutePath, "\\\\localhost\\" + share)
                    .redirectErrorStream(true).start()
                val output = p.inputStream.bufferedReader().readText().trim()
                val done = p.waitFor()
                if (done != 0) throw IllegalStateException("Windows refused the print: " + output)
                "Sent to shared printer " + share
            }
            PrinterMode.FILE -> {
                val f = File(System.getProperty("user.home"), "cckhata-" + safe + ".bin")
                f.writeBytes(bytes)
                "Saved " + bytes.size + " bytes to " + f.absolutePath
            }
            PrinterMode.HTML -> "This mode prints through the dialog, not as raw bytes"
        }
    }

    private fun parseTarget(t: String): Pair<String, Int> {
        val s = t.trim()
        if (s.isEmpty()) throw IllegalStateException("no printer address set")
        val parts = s.split(":")
        val host = parts[0]
        val port = parts.getOrNull(1)?.toIntOrNull() ?: 9100
        return host to port
    }
}
