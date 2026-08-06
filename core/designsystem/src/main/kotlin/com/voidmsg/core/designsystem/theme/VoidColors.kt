package com.voidmsg.core.designsystem.theme

import androidx.compose.ui.graphics.Color

/**
 * The complete VOID palette (design tokens, TZ #01 / design-system colors.css).
 * These are the ONLY colors allowed anywhere in the UI — the prohibitions forbid
 * any color outside this set, plus no gradients/shadows.
 */
object VoidColors {
    val BgPrimary = Color(0xFF0A0A0A)
    val BgSecondary = Color(0xFF111111)
    val BgTertiary = Color(0xFF1A1A1A)
    val Border = Color(0xFF2A2A2A)
    val BorderFocus = Color(0xFFFCD34D)
    val TextPrimary = Color(0xFFE8E8E8)
    val TextSecondary = Color(0xFF555555)
    val TextDisabled = Color(0xFF2E2E2E)
    val Accent = Color(0xFFFCD34D)
    val AccentDim = Color(0xFF7A6422)
    val StatusOnline = Color(0xFF22CC66)
    val StatusOffline = Color(0xFF3A3A3A)
    val Error = Color(0xFFCC3333)
    val TorPurple = Color(0xFF7D4698) // Tor brand purple — the Tor indicator when connected

    // on-accent foreground (buttons filled with accent) = bg primary
    val OnAccent = BgPrimary
}
