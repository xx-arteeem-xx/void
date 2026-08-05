package com.voidmsg.feature.chat

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import androidx.compose.ui.graphics.Color as ComposeColor

/**
 * Renders [text] as a QR code (used to carry ONLY the onion — the code is shared
 * separately). Standard dark-on-light for reliable scanning, boxed on light bg.
 */
@Composable
fun QrImage(text: String, modifier: Modifier = Modifier, size: Dp = 200.dp) {
    val bitmap = remember(text) { generateQr(text, 640) }
    if (bitmap != null) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = "QR",
            modifier = modifier.background(ComposeColor(0xFFE8E8E8)).padding(8.dp).size(size),
        )
    }
}

private fun generateQr(text: String, px: Int): Bitmap? = runCatching {
    val hints = mapOf(EncodeHintType.MARGIN to 1)
    val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, px, px, hints)
    val fg = android.graphics.Color.rgb(0x0A, 0x0A, 0x0A)
    val bg = android.graphics.Color.rgb(0xE8, 0xE8, 0xE8)
    val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
    for (x in 0 until px) for (y in 0 until px) bmp.setPixel(x, y, if (matrix[x, y]) fg else bg)
    bmp
}.getOrNull()
