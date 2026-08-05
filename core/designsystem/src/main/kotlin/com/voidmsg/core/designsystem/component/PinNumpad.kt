package com.voidmsg.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.voidmsg.core.designsystem.theme.VoidColors
import com.voidmsg.core.designsystem.theme.VoidDimens
import com.voidmsg.core.designsystem.theme.VoidText
import com.voidmsg.core.designsystem.theme.VoidType

/**
 * Four PIN dots (TZ #01 PinCircle, 24dp). Filled = accent; empty = 1dp border;
 * error = 1dp error border. The circle is the sole exception to the ≤2dp radius rule.
 */
@Composable
fun PinDots(filled: Int, total: Int = 4, error: Boolean = false, modifier: Modifier = Modifier) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        repeat(total) { i ->
            val on = i < filled && !error
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .then(
                        when {
                            error -> Modifier.border(VoidDimens.BorderWidth, VoidColors.Error, CircleShape)
                            on -> Modifier.background(VoidColors.Accent, CircleShape)
                            else -> Modifier.border(VoidDimens.BorderWidth, VoidColors.Border, CircleShape)
                        },
                    ),
            )
        }
    }
}

/**
 * Universal numeric keypad (TZ #01), shared by PIN + code entry. Full-width 3-column
 * grid, 72dp-tall keys on secondary bg separated by 1dp border-colored gaps, mono
 * glyphs (20sp/500). Bottom-left blank, bottom-right backspace. When [enabled] is
 * false the keys render disabled (cooldown) and do not fire.
 */
@Composable
fun Numpad(
    onDigit: (Int) -> Unit,
    onBackspace: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Column(
        modifier = modifier.fillMaxWidth().background(VoidColors.Border),
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        listOf(listOf(1, 2, 3), listOf(4, 5, 6), listOf(7, 8, 9)).forEach { row ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                row.forEach { d -> NumKey(d.toString(), enabled) { onDigit(d) } }
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(1.dp)) {
            Box(modifier = Modifier.weight(1f).height(VoidDimens.NumpadKeySize).background(VoidColors.BgPrimary))
            NumKey("0", enabled) { onDigit(0) }
            NumKey("⌫", enabled) { onBackspace() }
        }
    }
}

@Composable
private fun RowScope.NumKey(label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .weight(1f)
            .height(VoidDimens.NumpadKeySize)
            .background(VoidColors.BgSecondary)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        VoidText(label, style = VoidType.Display, color = if (enabled) VoidColors.TextPrimary else VoidColors.TextDisabled)
    }
}
