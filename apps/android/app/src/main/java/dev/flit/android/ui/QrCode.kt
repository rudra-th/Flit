package dev.flit.android.ui

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/**
 * The pixels of a QR code for [text], dark on white with a quiet zone.
 *
 * The contrast is fixed rather than themed: a camera reads it, and a dark
 * panel colour behind the modules would make it unscannable in one of the two
 * themes. Returns null when the text cannot be encoded, leaving the visible
 * address as the fallback.
 */
internal fun qrPixels(text: String, sizePx: Int): IntArray? {
    if (text.isEmpty() || sizePx <= 0) return null
    return try {
        val matrix = QRCodeWriter().encode(
            text,
            BarcodeFormat.QR_CODE,
            sizePx,
            sizePx,
            mapOf(
                EncodeHintType.MARGIN to 2,
                EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
                EncodeHintType.CHARACTER_SET to "UTF-8",
            ),
        )
        val dark = 0xFF0B1210.toInt()
        val light = 0xFFFFFFFF.toInt()
        IntArray(sizePx * sizePx) { index ->
            val x = index % sizePx
            val y = index / sizePx
            if (matrix[x, y]) dark else light
        }
    } catch (_: Exception) {
        null
    }
}

/** A QR code ready for Compose, or null when [qrPixels] could not encode it. */
internal fun qrImageBitmap(text: String, sizePx: Int): ImageBitmap? {
    val pixels = qrPixels(text, sizePx) ?: return null
    return try {
        Bitmap.createBitmap(pixels, sizePx, sizePx, Bitmap.Config.ARGB_8888)
            .asImageBitmap()
    } catch (_: Exception) {
        null
    }
}
