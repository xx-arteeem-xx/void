package com.voidmsg.core.designsystem.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.voidmsg.core.designsystem.theme.VoidColors

/**
 * Header connectivity indicators (TZ additions): hand-drawn wifi / vpn / tor glyphs so
 * we don't pull material-icons-extended. Colour carries the state:
 *  - wifi: green (up) / red (down)
 *  - vpn:  green (on) / grey (off)
 *  - tor:  Tor-purple (connected) / grey (not)
 */
@Composable
fun NetIndicators(
    internet: Boolean,
    vpn: Boolean,
    torConnected: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        WifiIcon(if (internet) VoidColors.StatusOnline else VoidColors.Error)
        VpnIcon(if (vpn) VoidColors.StatusOnline else VoidColors.StatusOffline)
        TorIcon(if (torConnected) VoidColors.TorPurple else VoidColors.StatusOffline)
    }
}

@Composable
fun WifiIcon(color: Color, modifier: Modifier = Modifier.size(18.dp)) {
    Canvas(modifier) {
        val w = size.width
        val cx = w / 2f
        val cy = size.height * 0.82f
        val stroke = Stroke(width = w * 0.09f, cap = StrokeCap.Round)
        for (r in listOf(w * 0.42f, w * 0.28f, w * 0.15f)) {
            drawArc(
                color = color,
                startAngle = 225f,
                sweepAngle = 90f,
                useCenter = false,
                topLeft = Offset(cx - r, cy - r),
                size = Size(r * 2, r * 2),
                style = stroke,
            )
        }
        drawCircle(color = color, radius = w * 0.05f, center = Offset(cx, cy))
    }
}

@Composable
fun VpnIcon(color: Color, modifier: Modifier = Modifier.size(18.dp)) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val p = Path().apply {
            moveTo(w * 0.5f, h * 0.08f)
            lineTo(w * 0.86f, h * 0.24f)
            lineTo(w * 0.86f, h * 0.52f)
            cubicTo(w * 0.86f, h * 0.74f, w * 0.70f, h * 0.86f, w * 0.5f, h * 0.94f)
            cubicTo(w * 0.30f, h * 0.86f, w * 0.14f, h * 0.74f, w * 0.14f, h * 0.52f)
            lineTo(w * 0.14f, h * 0.24f)
            close()
        }
        drawPath(p, color)
    }
}

@Composable
fun TorIcon(color: Color, modifier: Modifier = Modifier.size(18.dp)) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        // onion bulb
        drawOval(color = color, topLeft = Offset(w * 0.20f, h * 0.30f), size = Size(w * 0.60f, h * 0.64f))
        // sprout / stem
        drawLine(
            color = color,
            start = Offset(w * 0.5f, h * 0.30f),
            end = Offset(w * 0.5f, h * 0.06f),
            strokeWidth = w * 0.09f,
            cap = StrokeCap.Round,
        )
    }
}
