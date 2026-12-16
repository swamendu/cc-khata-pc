package com.swamendu.cckhata.pc

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import com.swamendu.cckhata.data.Db
import com.swamendu.cckhata.data.Onboarding
import com.swamendu.cckhata.data.Schema
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test

/**
 * The shop setup screen, driven the way a shopkeeper drives it.
 *
 * This exists because of a real report: on PP19.8b the button saved the shop and then left the app
 * sitting on the same screen, so the only way out was to close it and reopen it. The save was never
 * the problem - the screen had no reason to redraw.
 *
 * The test proves the two halves the fix depends on: the button writes the shop, and it tells the
 * caller it is done. Without the second, the caller can never leave.
 */
@OptIn(ExperimentalTestApi::class)
class SetupScreenUiTest {

    private val file: File = File.createTempFile("cckhata-setup", ".db")

    @AfterTest fun cleanUp() {
        file.delete()
        File(file.absolutePath + "-wal").delete()
        File(file.absolutePath + "-shm").delete()
    }

    private fun open(): Db {
        val db = Db.open(file.absolutePath)
        Schema.create(db)
        Schema.migrateToPaise(db)
        return db            // deliberately no branch: this is a shop that has not been set up
    }

    @Test fun theButtonSavesTheShopAndSaysItIsDone() = runComposeUiTest {
        val db = open()
        try {
            var doneCalled = 0
            if (Onboarding.isSetUp(db)) error("the fixture must start unset up")

            setContent { OnboardingScreen(db) { doneCalled++ } }

            onNodeWithTag("setupName").performTextInput("TEST SHOP")
            onNodeWithTag("setupAddress").performTextInput("BIDANASI, CUTTACK")
            onNodeWithTag("setupGstin").performTextInput("29AAACH7409R1ZX")
            onNodeWithTag("setupPrefix").performTextInput("MCR")
            onNodeWithTag("setupSave").performClick()
            waitForIdle()

            if (doneCalled != 1) error("the screen never told its caller it was done: " + doneCalled)
            if (!Onboarding.isSetUp(db)) error("the shop was not written")
            val shop = Onboarding.shop(db) ?: error("no shop after setup")
            if (shop.name != "TEST SHOP") error("the name saved was " + shop.name)
            if (shop.state != "29") error("the State came out as " + shop.state)
        } finally { db.close() }
    }

    @Test fun aGstinWithTheWrongCheckDigitIsRefusedAndNothingIsSaved() = runComposeUiTest {
        val db = open()
        try {
            setContent { OnboardingScreen(db) { } }

            onNodeWithTag("setupName").performTextInput("TEST SHOP")
            onNodeWithTag("setupAddress").performTextInput("CUTTACK")
            // last character changed from X to Y: fifteen characters, right State, wrong check digit
            onNodeWithTag("setupGstin").performTextInput("29AAACH7409R1ZY")
            onNodeWithTag("setupPrefix").performTextInput("MCR")
            onNodeWithTag("setupSave").performClick()
            waitForIdle()

            if (Onboarding.isSetUp(db)) error("a GSTIN with a wrong check digit was accepted")
        } finally { db.close() }
    }
}
