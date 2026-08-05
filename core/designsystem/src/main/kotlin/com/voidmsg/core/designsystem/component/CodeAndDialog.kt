package com.voidmsg.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.voidmsg.core.designsystem.theme.VoidColors
import com.voidmsg.core.designsystem.theme.VoidDimens
import com.voidmsg.core.designsystem.theme.VoidText
import com.voidmsg.core.designsystem.theme.VoidType

/**
 * 8-digit code display (4+4), each digit in its own box. In entry mode the active
 * box gets an accent border (TZ #01 screens 09/10 CodeBlock).
 */
@Composable
fun CodeBlock(
    digits: String,
    modifier: Modifier = Modifier,
    activeIndex: Int = -1,
    dimmed: Boolean = false,
) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(8) { i ->
            if (i == 4) Box(modifier = Modifier.size(width = 8.dp, height = 1.dp))
            val ch = digits.getOrNull(i)?.toString() ?: ""
            val active = i == activeIndex
            Box(
                modifier = Modifier
                    .size(width = 34.dp, height = 44.dp)
                    .border(VoidDimens.BorderWidth, if (active) VoidColors.BorderFocus else VoidColors.Border, VoidDimens.Shape)
                    .background(VoidColors.BgTertiary, VoidDimens.Shape),
                contentAlignment = Alignment.Center,
            ) {
                VoidText(ch, style = VoidType.Display, color = if (dimmed) VoidColors.TextSecondary else VoidColors.TextPrimary)
            }
        }
    }
}

/**
 * Modal confirmation dialog (TZ #01 — modal, not bottom sheet). Used for every
 * destructive action (e.g. delete chat). No elevation; a bordered panel over a scrim.
 */
@Composable
fun VoidDialog(
    title: String,
    message: String,
    confirmText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = true,
) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .border(VoidDimens.BorderWidth, VoidColors.Border, VoidDimens.Shape)
                .background(VoidColors.BgSecondary, VoidDimens.Shape)
                .padding(VoidDimens.ScreenPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            VoidText(title, style = VoidType.Heading, color = VoidColors.TextPrimary)
            VoidText(message, style = VoidType.BodyMono, color = VoidColors.TextSecondary)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(modifier = Modifier.weight(1f)) {
                    VoidButton(text = "CANCEL", onClick = onDismiss, variant = VoidButtonVariant.Ghost)
                }
                Box(modifier = Modifier.weight(1f)) {
                    VoidButton(
                        text = confirmText,
                        onClick = onConfirm,
                        variant = if (destructive) VoidButtonVariant.Secondary else VoidButtonVariant.Primary,
                    )
                }
            }
        }
    }
}

/** Full-screen scrim helper (150ms fade handled by caller/AnimatedVisibility). */
@Composable
fun Scrim(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize().background(Color(0xCC000000)).clickable(onClick = onClick))
}
