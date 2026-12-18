package com.swamendu.cckhata.pc

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/**
 * The pairing code as a square a phone camera can read.
 *
 * Separate from `Qr`, which draws the UPI code a customer scans to pay. This one is scanned by the
 * shop's own phone at setup, and it carries the hub's address and fingerprint rather than a payment
 * instruction. Error correction is M: enough to survive a phone held at an angle over a counter
 * lamp, without growing the code past what a cheap lens can resolve.
 */
@Composable
fun PairQrCanvas(text: String, side: Int = 200) {
    val modules = remember(text) {
        try {
            val hints = HashMap<EncodeHintType, Any>()
            hints[EncodeHintType.ERROR_CORRECTION] = ErrorCorrectionLevel.M
            hints[EncodeHintType.MARGIN] = 1
            QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, hints)
        } catch (e: Exception) { null }
    }
    val m = modules ?: return
    Canvas(Modifier.size(side.dp)) {
        val cell = this.size.minDimension / m.width
        drawRect(Color.White, Offset.Zero, this.size)
        for (y in 0 until m.height) {
            for (x in 0 until m.width) {
                if (m.get(x, y)) {
                    drawRect(Color.Black, Offset(x * cell, y * cell), Size(cell + 0.5f, cell + 0.5f))
                }
            }
        }
    }
}
