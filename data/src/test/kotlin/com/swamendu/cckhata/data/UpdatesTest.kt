package com.swamendu.cckhata.data

import com.swamendu.cckhata.domain.UpdateDecision
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UpdatesTest {

    private val json = """{"version":"1.0.1-PP5.3","url":"https://example.com/cc-khata-pc.exe",
                          "notes":"fixes the printer","mandatory":false}"""

    @Test fun aManifestIsRead() {
        val m = Updates.parse(json)
        assertEquals("1.0.1-PP5.3", m?.version)
        assertEquals("https://example.com/cc-khata-pc.exe", m?.url)
        assertEquals("fixes the printer", m?.notes)
        assertEquals(false, m?.mandatory)
    }

    @Test fun aNewerBuildIsOffered() {
        val c = Updates.check("1.0.0-PP5.2", json)
        assertEquals(UpdateDecision.AVAILABLE, c.decision)
        assertTrue(c.manifest != null)
    }

    @Test fun theSameBuildIsNot() {
        assertEquals(UpdateDecision.UP_TO_DATE, Updates.check("1.0.1-PP5.3", json).decision)
    }

    @Test fun rubbishIsUnreadableNotAnUpdate() {
        assertNull(Updates.parse("not json"))
        assertNull(Updates.parse("""{"version":"1.0.1"}"""), "a manifest with no url is useless")
        assertEquals(UpdateDecision.UNREADABLE, Updates.check("1.0.0", "not json").decision)
    }

    @Test fun theAddressIsRemembered() {
        val f = java.io.File.createTempFile("cckhata-updates", ".db")
        val db = Db.open(f.absolutePath)
        try {
            Schema.create(db)
            assertEquals("", Updates.url(db), "nothing configured yet")
            Updates.setUrl(db, " https://example.com/manifest.json ")
            assertEquals("https://example.com/manifest.json", Updates.url(db))
        } finally {
            db.close()
            f.delete()
            java.io.File(f.absolutePath + "-wal").delete()
            java.io.File(f.absolutePath + "-shm").delete()
        }
    }
}
