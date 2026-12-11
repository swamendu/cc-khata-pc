package com.swamendu.cckhata.data

import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Collections
import java.util.Date
import java.util.Locale

/**
 * What happened when the app fell over.
 *
 * Ported from `saveCrashReport` and `installCrashLogger`. A crash on a counter used to leave no
 * trace at all: the window vanished and the shop had nothing to send anyone. This writes a file
 * with the time, the version, the thread, what the screens had last failed to read, and the stack.
 *
 * It never swallows the crash - the previous handler still runs, so the app still closes the way
 * it was going to. It only makes sure there is something to read afterwards.
 */
object CrashLog {

    private const val MAX_CHARS = 40_000

    /** What the screens last failed to read, so a crash can be told apart from a bad row. */
    private val notes = Collections.synchronizedMap(LinkedHashMap<String, String>())

    fun note(where: String, message: String) {
        notes[where] = message
        // a screen that fails every second must not grow this without end
        if (notes.size > 40) notes.remove(notes.keys.first())
    }

    fun clearNotes() = notes.clear()

    fun notes(): Map<String, String> = synchronized(notes) { LinkedHashMap(notes) }

    fun dir(root: File): File = File(root, "crash-reports").apply { mkdirs() }

    fun files(root: File): List<File> =
        try { dir(root).listFiles()?.sortedByDescending { it.lastModified() } ?: emptyList() } catch (e: Exception) { emptyList() }

    fun latest(root: File): String = try {
        files(root).firstOrNull()?.readText() ?: ""
    } catch (e: Exception) { "" }

    /** The report, as text. Written to a file and also shown on the diagnostics screen. */
    fun report(
        thread: Thread,
        error: Throwable,
        version: String,
        now: Long = System.currentTimeMillis(),
        extra: String = ""
    ): String {
        val sb = StringBuilder()
        sb.append("cc khata crash report\n")
        sb.append("When: ").append(SimpleDateFormat("dd-MMM-yyyy HH:mm:ss", Locale.ENGLISH).format(Date(now))).append("\n")
        sb.append("Version: ").append(version).append("\n")
        sb.append("Machine: ").append(System.getProperty("os.name")).append(" ")
        sb.append(System.getProperty("os.version")).append(" / Java ")
        sb.append(System.getProperty("java.version")).append("\n")
        sb.append("Thread: ").append(thread.name).append("\n")
        if (extra.isNotBlank()) sb.append(extra).append("\n")

        val n = notes()
        if (n.isNotEmpty()) {
            sb.append("\nWhat the screens last failed to read:\n")
            n.entries.take(12).forEach { sb.append("  ").append(it.key).append(": ").append(it.value).append("\n") }
        }

        val sw = StringWriter()
        error.printStackTrace(PrintWriter(sw))
        sb.append("\n").append(sw.toString())
        return sb.toString().take(MAX_CHARS)
    }

    /** Writes a report and returns the file. */
    fun save(
        root: File,
        thread: Thread,
        error: Throwable,
        version: String,
        now: Long = System.currentTimeMillis(),
        extra: String = ""
    ): File? = try {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ENGLISH).format(Date(now))
        val f = File(dir(root), "crash-" + stamp + ".txt")
        f.writeText(report(thread, error, version, now, extra))
        // keep the newest ten; a shop does not need a hundred copies of the same failure
        files(root).drop(10).forEach { it.delete() }
        f
    } catch (e: Exception) { null }

    /**
     * Catches anything that escapes, writes it down, then lets the previous handler do what it
     * would have done. Installed once, at launch, before the window opens.
     */
    fun install(root: File, version: String): Boolean = try {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try { save(root, thread, error, version) } catch (e: Exception) { }
            previous?.uncaughtException(thread, error)
        }
        true
    } catch (e: Exception) { false }

    fun clear(root: File): Int {
        val n = files(root).size
        files(root).forEach { it.delete() }
        clearNotes()
        return n
    }
}
