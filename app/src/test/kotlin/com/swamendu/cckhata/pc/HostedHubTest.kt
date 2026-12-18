package com.swamendu.cckhata.pc

import com.swamendu.cckhata.data.Db
import com.swamendu.cckhata.data.HubMode
import com.swamendu.cckhata.data.Schema
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * A hosted hub refuses to pretend.
 *
 * Every one of these failures would otherwise reach a shopkeeper as "the phone cannot connect",
 * with no clue why. Each is named at the moment it happens instead.
 */
class HostedHubTest {

    private val root: File = File.createTempFile("cckhata-hosted", "").also { it.delete(); it.mkdirs() }
    private var db: Db? = null
    private var hub: Hub? = null

    @AfterTest fun cleanUp() {
        hub?.stop(); db?.close(); root.deleteRecursively()
    }

    private fun open(): Db {
        val d = Db.open(File(root, "shop.db").absolutePath)
        Schema.create(d); Schema.migrateToPaise(d)
        db = d
        return d
    }

    private fun say(why: String): String {
        try { hub!!.startHosted(HubMode.Config(HubMode.HOSTED, "shop.example.in", 18821, why), "pw") }
        catch (e: Exception) { return e.message ?: "" }
        return ""
    }

    @Test fun aMissingCertificateFileIsNamed() {
        hub = Hub(open())
        val m = say(File(root, "not-here.p12").absolutePath)
        assertTrue(m.contains("not at"), "the message did not name the missing file: " + m)
    }

    @Test fun aMissingPasswordIsNamed() {
        hub = Hub(open())
        val f = File(root, "k.p12"); f.writeBytes(byteArrayOf(1, 2, 3))
        var m = ""
        try { hub!!.startHosted(HubMode.Config(HubMode.HOSTED, "shop.example.in", 18822, f.absolutePath), null) }
        catch (e: Exception) { m = e.message ?: "" }
        assertTrue(m.contains("CCKHATA_KEYSTORE_PASSWORD"), "the message did not say which variable to set: " + m)
    }

    @Test fun aFileThatIsNotACertificateIsNamed() {
        hub = Hub(open())
        val f = File(root, "junk.p12"); f.writeBytes(byteArrayOf(9, 9, 9, 9))
        var m = ""
        try { hub!!.startHosted(HubMode.Config(HubMode.HOSTED, "shop.example.in", 18823, f.absolutePath), "pw") }
        catch (e: Exception) { m = e.message ?: "" }
        assertTrue(m.contains("could not be opened"), "the message did not say the file was unreadable: " + m)
    }

    @Test fun aHalfConfiguredHubIsRefusedBeforeItStarts() {
        hub = Hub(open())
        var m = ""
        try { hub!!.startHosted(HubMode.Config(HubMode.HOSTED, "", 18824, "/k.p12"), "pw") }
        catch (e: Exception) { m = e.message ?: "" }
        assertTrue(m.contains("name"), "a nameless hosted hub was not refused by name: " + m)
    }
}
