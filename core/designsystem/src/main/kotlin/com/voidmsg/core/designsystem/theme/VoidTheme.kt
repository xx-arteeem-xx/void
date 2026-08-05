package com.voidmsg.core.designsystem.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle

/**
 * VOID is a single, deliberately dark theme (no light variant). We layer the exact
 * palette + mono type over a minimal Material3 scheme (so material components that
 * leak through still read on-brand) and default all text to mono/TextPrimary.
 */
private val VoidColorScheme = darkColorScheme(
    primary = VoidColors.Accent,
    onPrimary = VoidColors.OnAccent,
    background = VoidColors.BgPrimary,
    onBackground = VoidColors.TextPrimary,
    surface = VoidColors.BgSecondary,
    onSurface = VoidColors.TextPrimary,
    error = VoidColors.Error,
    outline = VoidColors.Border,
)

@Composable
fun VoidTheme(content: @Composable () -> Unit) {
    @Suppress("UNUSED_EXPRESSION") isSystemInDarkTheme() // VOID is always dark
    MaterialTheme(colorScheme = VoidColorScheme) {
        CompositionLocalProvider(LocalContentColor provides VoidColors.TextPrimary) {
            content()
        }
    }
}

/** Full-screen dark background matching COLOR_BG_PRIMARY, for every screen root. */
@Composable
fun VoidScreenBackground(content: @Composable () -> Unit) {
    androidx.compose.foundation.layout.Box(
        modifier = Modifier.fillMaxSize().background(VoidColors.BgPrimary),
    ) { content() }
}

/** Convenience mono text with VOID defaults. */
@Composable
fun VoidText(
    text: String,
    style: TextStyle = VoidType.BodyMono,
    color: Color = VoidColors.TextPrimary,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
) {
    Text(text = text, style = style, color = color, modifier = modifier, maxLines = maxLines)
}
