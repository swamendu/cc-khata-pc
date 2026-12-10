package com.swamendu.cckhata.data

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The payment code switch: off unless the shop has said otherwise. */
class QrSwitchTest {

    private val file: File = File.createTempFile("cckhata-qr", ".db")

    @AfterTest fun cleanUp() {
        file.delete()
        File(file.absolutePath + "-wal").delete()
        File(file.absolutePath + "-shm").delete()
    }

    private fun open(upi: String): Db {
        val db = Db.open(file.absolutePath)
        Schema.create(db)
        Schema.migrateToPaise(db)
        db.update("INSERT INTO branches(code,name,state,series,nextSerial,gstin,upi) VALUES('S01','M','21','S01',1,'21X',?)", upi)
        return db
    }

    @Test fun aShopWithNoUpiIdHasNoCodeAndTheSwitchIsOff() {
        val db = open("")
        try {
            assertFalse(InvoiceQr.isOn(db), "nothing to encode, so nothing is on")
            InvoiceQr.setOn(db, true)
            assertFalse(InvoiceQr.effective(db), "with no UPI id the code cannot be shown, whatever the switch says")
        } finally { db.close() }
    }

    @Test fun aShopWithAUpiIdStartsWithTheCodeOn() {
        val db = open("mobilemania@okhdfcbank")
        try {
            assertTrue(InvoiceQr.isOn(db), "a shop that typed a UPI id gets the code until it says otherwise")
        } finally { db.close() }
    }

    @Test fun theSwitchStaysOffOnceTurnedOff() {
        val db = open("mobilemania@okhdfcbank")
        try {
            assertTrue(InvoiceQr.isOn(db))
            InvoiceQr.setOn(db, false)
            assertFalse(InvoiceQr.isOn(db), "the shop's choice outranks the default")
            InvoiceQr.setOn(db, true)
            assertTrue(InvoiceQr.isOn(db), "and it can be turned back on")
        } finally { db.close() }
    }
}
