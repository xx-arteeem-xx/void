package com.voidmsg.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import com.voidmsg.core.designsystem.theme.VoidColors
import com.voidmsg.core.designsystem.theme.VoidDimens
import com.voidmsg.core.designsystem.theme.VoidText
import com.voidmsg.core.designsystem.theme.VoidType

/**
 * Single-line text input (TZ #01). Tertiary background, 1dp border that turns
 * accent on focus, mono text, secondary placeholder. Height 48dp, radius ≤ 2dp.
 */
@Composable
fun VoidInput(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    singleLine: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Text,
    enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val borderColor = if (focused) VoidColors.BorderFocus else VoidColors.Border

    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        enabled = enabled,
        singleLine = singleLine,
        interactionSource = interaction,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        textStyle = VoidType.BodyMono.copy(color = VoidColors.TextPrimary),
        cursorBrush = SolidColor(VoidColors.Accent),
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = VoidDimens.InputHeight)
            .border(VoidDimens.BorderWidth, borderColor, VoidDimens.Shape)
            .background(VoidColors.BgTertiary, VoidDimens.Shape),
        decorationBox = { inner ->
            Box(modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp)) {
                if (value.isEmpty() && placeholder.isNotEmpty()) {
                    VoidText(placeholder, style = VoidType.BodyMono, color = VoidColors.TextSecondary)
                }
                inner()
            }
        },
    )
}
