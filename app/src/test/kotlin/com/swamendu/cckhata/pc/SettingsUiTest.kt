package com.swamendu.cckhata.pc

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import com.swamendu.cckhata.data.Db
import com.swamendu.cckhata.data.Schema
import com.swamendu.cckhata.data.ShopSettings
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The settings screen, typed into: what the shopkeeper types is what the shop becomes. */
@OptIn(ExperimentalTestApi::class)
class SettingsUiTest {

    private val file: File = File.createTempFile("cckhata-set", ".db")

    @AfterTest fun cleanUp() {
        file.delete()
        File(file.absolutePath + "-wal").delete()
        File(file.absolutePath + "-shm").delete()
    }

    private fun open(): Db {
        val db = Db.open(file.absolutePath)
        Schema.create(db)
        Schema.migrateToPaise(db)
        db.update("INSERT INTO branches(code,name,state,series,nextSerial,gstin) VALUES('S01','Old Name','21','S01',1,'21ABCDE1234F1Z5')")
        return db
    }

    @Test fun theShopNameTypedIsTheShopNameSaved() = runComposeUiTest {
        val db = open()
        try {
            setContent { ShopSettingsScreen(db, 0, "owner") { } }

            onNodeWithTag("shopName").performTextClearance()
            onNodeWithTag("shopName").performTextInput("Mobile Mania")
            onNodeWithTag("shopSave").performClick()
            waitForIdle()

            val shop = ShopSettings.load(db)
            assertEquals("Mobile Mania", shop?.name, "the name on the screen is the name in the books")
        } finally { db.close() }
    }

    @Test fun aChangeIsRecordedInTheLog() = runComposeUiTest {
        val db = open()
        try {
            setContent { ShopSettingsScreen(db, 0, "owner") { } }

            onNodeWithTag("shopName").performTextClearance()
            onNodeWithTag("shopName").performTextInput("Mobile Mania")
            onNodeWithTag("shopSave").performClick()
            waitForIdle()

            val n = (db.query("SELECT COUNT(*) AS n FROM change_log").firstOrNull()?.get("n") as? Number)?.toInt() ?: 0
            assertTrue(n > 0, "a settings change leaves a record of who changed it")
        } finally { db.close() }
    }

    @Test fun savingTheSameThingAgainChangesNothing() = runComposeUiTest {
        val db = open()
        try {
            setContent { ShopSettingsScreen(db, 0, "owner") { } }
            onNodeWithTag("shopName").performTextClearance()
            onNodeWithTag("shopName").performTextInput("Mobile Mania")
            onNodeWithTag("shopSave").performClick()
            waitForIdle()
            val afterFirst = (db.query("SELECT COUNT(*) AS n FROM change_log").firstOrNull()?.get("n") as? Number)?.toInt() ?: 0

            onNodeWithTag("shopSave").performClick()
            waitForIdle()
            val afterSecond = (db.query("SELECT COUNT(*) AS n FROM change_log").firstOrNull()?.get("n") as? Number)?.toInt() ?: 0

            assertEquals(afterFirst, afterSecond, "nothing changed, so nothing is logged")
        } finally { db.close() }
    }
}
