package com.voidmsg.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.voidmsg.core.designsystem.theme.VoidColors
import com.voidmsg.core.designsystem.theme.VoidDimens
import com.voidmsg.core.designsystem.theme.VoidText
import com.voidmsg.core.designsystem.theme.VoidType

/** Bordered panel on secondary/tertiary background — the Card primitive (TZ #01). */
@Composable
fun VoidCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .border(VoidDimens.BorderWidth, VoidColors.Border, VoidDimens.Shape)
            .background(VoidColors.BgSecondary, VoidDimens.Shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(VoidDimens.ScreenPadding),
        content = content,
    )
}

/**
 * Top bar (48dp) with three variants via optional slots: back arrow, title, and an
 * optional trailing action. No elevation. (TZ #01 TopBar 3 variants.)
 */
@Composable
fun VoidTopBar(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    trailingText: String? = null,
    onTrailing: (() -> Unit)? = null,
    subtitle: String? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(VoidDimens.TopBarHeight)
            .padding(horizontal = VoidDimens.ScreenPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (onBack != null) {
            Box(modifier = Modifier.size(24.dp).clickable(onClick = onBack), contentAlignment = Alignment.Center) {
                VoidText("<", style = VoidType.Heading, color = VoidColors.Accent)
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            VoidText(title, style = VoidType.Heading, color = VoidColors.TextPrimary, maxLines = 1)
            if (subtitle != null) {
                Text3Dot(subtitle)
            }
        }
        if (trailingText != null && onTrailing != null) {
            VoidText(trailingText, style = VoidType.CaptionMono, color = VoidColors.Accent, modifier = Modifier.clickable(onClick = onTrailing))
        }
    }
}

@Composable
private fun Text3Dot(text: String) {
    androidx.compose.material3.Text(
        text = text,
        style = VoidType.MicroMono,
        color = VoidColors.TextSecondary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}
