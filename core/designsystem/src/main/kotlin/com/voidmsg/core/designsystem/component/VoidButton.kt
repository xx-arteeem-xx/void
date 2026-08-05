package com.voidmsg.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import com.voidmsg.core.designsystem.theme.VoidColors
import com.voidmsg.core.designsystem.theme.VoidDimens
import com.voidmsg.core.designsystem.theme.VoidText
import com.voidmsg.core.designsystem.theme.VoidType

enum class VoidButtonVariant { Primary, Secondary, Ghost }

/**
 * The 3-variant button (TZ #01). Primary = filled accent on dark text; Secondary =
 * 1dp accent outline, accent text; Ghost = text only. No elevation, no gradient,
 * radius ≤ 2dp — all enforced by construction.
 */
@Composable
fun VoidButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: VoidButtonVariant = VoidButtonVariant.Secondary,
    enabled: Boolean = true,
) {
    val bg: Color
    val fg: Color
    val borderColor: Color?
    when (variant) {
        VoidButtonVariant.Primary -> {
            bg = if (enabled) VoidColors.Accent else VoidColors.AccentDim
            fg = VoidColors.OnAccent
            borderColor = null
        }
        VoidButtonVariant.Secondary -> {
            bg = Color.Transparent
            fg = if (enabled) VoidColors.Accent else VoidColors.TextSecondary
            borderColor = if (enabled) VoidColors.Accent else VoidColors.Border
        }
        VoidButtonVariant.Ghost -> {
            bg = Color.Transparent
            fg = if (enabled) VoidColors.TextSecondary else VoidColors.TextDisabled
            borderColor = null
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(VoidDimens.ButtonHeight)
            .then(if (borderColor != null) Modifier.border(VoidDimens.BorderWidth, borderColor, VoidDimens.Shape) else Modifier)
            .background(bg, VoidDimens.Shape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        VoidText(text = text, style = VoidType.Button, color = fg, maxLines = 1)
    }
}
