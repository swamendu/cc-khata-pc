package com.swamendu.cckhata.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The command stream is checkable without a printer. What it looks like on paper is not. */
class EscPosTest {

    private fun sample() = Receipt(
        outletName = "Mobile Mania",
        gstin = "21ABCDE1234F1Z5",
        inv = "S01/2627/00001",
        date = "08/12/2026",
        buyer = "Ramesh",
        buyerPhone = "9820000001",
        buyerGst = "",
        lines = listOf(ReceiptLine("Samsung A57", 1.0, Paise.ofRupees(79999), Paise.ofRupees(79999))),
        taxable = Paise.ofRupees(67796),
        cgst = Paise.ofRupees(6102),
        sgst = Paise.ofRupees(6101),
        igst = Paise.ZERO,
        roundOff = Paise.ZERO,
        total = Paise.ofRupees(79999),
        paid = Paise.ofRupees(79999),
        balance = Paise.ZERO
    )

    @Test fun startsWithInitialiseAndEndsWithCut() {
        val bytes = EscPos.receipt(sample())
        assertEquals(0x1B, bytes[0].toInt() and 0xFF, "ESC")
        assertEquals(0x40, bytes[1].toInt() and 0xFF, "@ initialise")
        assertEquals(0x1D, bytes[bytes.size - 3].toInt() and 0xFF, "GS")
        assertEquals(0x56, bytes[bytes.size - 2].toInt() and 0xFF, "V cut")
        assertEquals(0x00, bytes[bytes.size - 1].toInt() and 0xFF, "full cut")
    }

    @Test fun boldIsTurnedOnAndOff() {
        val bytes = EscPos.receipt(sample())
        val s = String(bytes, Charsets.ISO_8859_1)
        assertTrue(s.contains("\u001B\u0045\u0001"), "bold on is sent")
        assertTrue(s.contains("\u001B\u0045\u0000"), "and turned off again")
    }

    /**
     * Walk the byte stream the way a printer does: ESC and GS commands are not text and do not
     * occupy columns. Stripping control characters instead would leave the command letters
     * ("a", "E", "V") glued to the line and make a correct receipt look too wide.
     */
    private fun printableLines(bytes: ByteArray): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var i = 0
        while (i < bytes.size) {
            val b = bytes[i].toInt() and 0xFF
            when {
                b == 0x1B -> {
                    val cmd = if (i + 1 < bytes.size) bytes[i + 1].toInt() and 0xFF else 0x40
                    i += if (cmd == 0x40) 2 else 3
                }
                b == 0x1D -> i += 3
                b == 0x0A -> { out.add(cur.toString()); cur.clear(); i += 1 }
                b in 0x20..0x7E -> { cur.append(b.toChar()); i += 1 }
                else -> i += 1
            }
        }
        if (cur.isNotEmpty()) out.add(cur.toString())
        return out
    }

    @Test fun everyTextLineFitsThePaper() {
        for (w in listOf(EscPos.W80, EscPos.W58)) {
            for (l in printableLines(EscPos.receipt(sample(), w))) {
                assertTrue(l.length <= w, "line of " + l.length + " does not fit " + w + " columns: " + l)
            }
        }
    }

    @Test fun theInvoiceNumberAndTotalAreOnTheReceipt() {
        val s = String(EscPos.receipt(sample()), Charsets.ISO_8859_1)
        assertTrue(s.contains("S01/2627/00001"), "the invoice number prints")
        assertTrue(s.contains("79,999.00"), "the total prints in paise formatting")
        assertTrue(s.contains("CGST"), "intra-state shows cgst")
        assertTrue(!s.contains("IGST"), "and no igst")
    }

    @Test fun interStatePrintsIgstOnly() {
        val r = sample().copy(igst = Paise.ofRupees(12203), cgst = Paise.ZERO, sgst = Paise.ZERO)
        val s = String(EscPos.receipt(r), Charsets.ISO_8859_1)
        assertTrue(s.contains("IGST"))
        assertTrue(!s.contains("CGST"))
    }

    @Test fun twoColumnsPadToTheWidth() {
        assertEquals(48, EscPos.twoCol("Taxable", "1,000.00", 48).length)
        assertEquals(32, EscPos.twoCol("Taxable", "1,000.00", 32).length)
        assertTrue(EscPos.twoCol("Taxable", "1,000.00", 48).endsWith("1,000.00"))
        assertEquals(48, EscPos.twoCol("x".repeat(60), "9.00", 48).length, "a long label is cut, not wrapped")
    }

    @Test fun aLongNameIsTruncatedNotWrapped() {
        val r = sample().copy(outletName = "A".repeat(80))
        val first = printableLines(EscPos.receipt(r, EscPos.W58)).first { it.contains("AAAA") }
        assertTrue(first.length <= EscPos.W58, "the shop name never breaks the paper width")
        assertTrue(first.endsWith("?"), "a truncated name is marked with the ellipsis the printer can show")
    }
}
