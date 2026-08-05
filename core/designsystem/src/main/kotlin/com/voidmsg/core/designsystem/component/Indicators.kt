package com.voidmsg.core.designsystem.component

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.voidmsg.core.designsystem.theme.VoidColors
import com.voidmsg.core.designsystem.theme.VoidText
import com.voidmsg.core.designsystem.theme.VoidType

/** Flat linear progress bar (no radius, no gradient). [progress] in 0..1. */
@Composable
fun VoidProgressBar(progress: Float, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(4.dp)
            .background(VoidColors.BgTertiary),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .fillMaxHeight()
                .background(VoidColors.Accent),
        )
    }
}

/** Online/offline status dot + label (TZ #01 StatusIndicator). */
@Composable
fun StatusIndicator(online: Boolean, label: String, modifier: Modifier = Modifier) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(if (online) VoidColors.StatusOnline else VoidColors.StatusOffline))
        VoidText(label, style = VoidType.CaptionMono, color = if (online) VoidColors.StatusOnline else VoidColors.TextSecondary)
    }
}

/**
 * Animated "..." loader — the ONLY allowed loading affordance (circular spinners
 * are prohibited). Cycles opacity of three dots.
 */
@Composable
fun LoadingDots(label: String = "", modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "dots")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 3f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart),
        label = "phase",
    )
    val dots = ".".repeat(1 + (phase.toInt() % 3))
    VoidText(text = if (label.isEmpty()) dots else "$label$dots", style = VoidType.BodyMono, color = VoidColors.TextSecondary, modifier = modifier)
}
