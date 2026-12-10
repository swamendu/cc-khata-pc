package com.swamendu.cckhata.data

/**
 * Sharing a bill on WhatsApp, ported from the Android share button.
 *
 * The Android app opens `wa.me`; a Windows machine has no WhatsApp intent, so this returns the
 * same link and the screen opens it in the browser, where WhatsApp Web takes over. The message is
 * the same one the phone sends.
 */
object Share {

    fun whatsappUrl(phone: String, message: String): String {
        val digits = phone.filter { it.isDigit() }
        val number = when {
            digits.length == 10 -> "91" + digits
            digits.startsWith("91") && digits.length == 12 -> digits
            digits.isBlank() -> ""
            else -> digits
        }
        return "https://wa.me/" + number + "?text=" + encode(message)
    }

    fun billMessage(customerName: String, shopName: String, inv: String, date: String, total: String, upi: String = ""): String {
        val sb = StringBuilder()
        sb.append("Hello ").append(customerName.ifBlank { "there" }).append(",\n")
        sb.append("Thank you for your purchase at ").append(shopName).append(".\n")
        sb.append("Bill ").append(inv).append(" dated ").append(date).append("\n")
        sb.append("Total: ").append(total).append("\n")
        if (upi.isNotBlank()) sb.append("UPI: ").append(upi).append("\n")
        return sb.toString().trimEnd()
    }

    /** Percent-encoding, so a rupee sign or a newline survives the link. */
    fun encode(s: String): String {
        val sb = StringBuilder()
        for (b in s.toByteArray(Charsets.UTF_8)) {
            val c = b.toInt() and 0xFF
            val ch = c.toChar()
            if (ch.isLetterOrDigit() && c < 128 || ch in "-_.~") sb.append(ch)
            else sb.append('%').append(String.format("%02X", c))
        }
        return sb.toString()
    }
}
