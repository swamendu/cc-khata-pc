package com.swamendu.cckhata.data

import java.io.File
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Collections
import java.util.Date
import java.util.Locale

/**
 * What happened, in the shop's own words.
 *
 * A crash file answers "why did it close". It does not answer the question a shopkeeper actually
 * asks: *"it did not print, and I pressed it three times"*. Nothing is a crash there - the app kept
 * running, and nothing was written down.
 *
 * This keeps a short trail of ordinary events: a bill that failed to save, a print that was refused,
 * a phone that could not be reached, a scanner that read nothing. It is written to a file as it
 * happens, so it survives the app being killed, and it is capped, so it cannot fill a disk.
 */
object Diag {

    data class Event(val ms: Long, val kind: String, val text: String) {
        fun line(): String =
            SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.ENGLISH).format(Date(ms)) + "  " + kind + "  " + text
    }

    private const val MAX = 400
    private val ring = Collections.synchronizedList(ArrayDeque<Event>())

    @Volatile private var logFile: File? = null

    /** Called once at start-up: from here on every event also reaches the disk. */
    fun install(root: File) {
        val dir = File(root, "diagnostics").apply { mkdirs() }
        logFile = File(dir, "events.log")
        note("app", "started")
    }

    fun note(kind: String, text: String) {
        val e = Event(System.currentTimeMillis(), kind, text.replace('\n', ' '))
        ring.add(e)
        while (ring.size > MAX) ring.removeAt(0)
        try {
            logFile?.appendText(e.line() + "\n")
        } catch (ignored: Exception) {
            // a full disk must not become a second failure
        }
    }

    /** Most recent first: the last thing that happened is the thing being asked about. */
    fun recent(n: Int = 120): List<Event> = synchronized(ring) { ring.toList() }.takeLast(n).reversed()

    fun count(): Int = ring.size

    fun clear() {
        ring.clear()
        try { logFile?.writeText("") } catch (ignored: Exception) { }
    }

    /**
     * Writes everything a person would need into one file, so it can be mailed without asking the
     * shop to find four different folders.
     */
    fun export(to: File, version: String, stage: String): Int {
        val sb = StringBuilder()
        sb.appendLine("cc khata diagnostics")
        sb.appendLine("version: " + version + "  stage: " + stage)
        sb.appendLine("written: " + SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.ENGLISH).format(Date()))
        sb.appendLine("machine: " + System.getProperty("os.name") + " " + System.getProperty("os.version"))
        sb.appendLine("java: " + System.getProperty("java.version"))
        sb.appendLine()
        sb.appendLine("--- last events ---")
        val all = synchronized(ring) { ring.toList() }
        if (all.isEmpty()) sb.appendLine("(nothing recorded)") else all.forEach { sb.appendLine(it.line()) }
        to.parentFile?.mkdirs()
        to.writeText(sb.toString())
        return all.size
    }
}
