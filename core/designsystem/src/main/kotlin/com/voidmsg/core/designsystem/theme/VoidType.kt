@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)

package com.voidmsg.core.designsystem.theme

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.voidmsg.core.designsystem.R

private fun jbMono(weight: Int) = Font(
    R.font.jetbrains_mono_variable,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

private fun inter(weight: Int) = Font(
    R.font.inter_variable,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

/** JetBrains Mono — the default face for everything except decrypted plaintext. */
val FontMono = FontFamily(jbMono(400), jbMono(500), jbMono(600), jbMono(700))

/** Inter — ONLY for decrypted message text (design rule). */
val FontPlain = FontFamily(inter(400), inter(500), inter(600), inter(700))

/**
 * VOID type scale (design tokens, TZ #01). Mono everywhere; Inter reserved for
 * decrypted plaintext (`MessagePlain`).
 */
object VoidType {
    val Brand = TextStyle(fontFamily = FontMono, fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = 38.sp, letterSpacing = 0.04.em)
    val Display = TextStyle(fontFamily = FontMono, fontWeight = FontWeight.Medium, fontSize = 24.sp, lineHeight = 32.sp)
    val Heading = TextStyle(fontFamily = FontMono, fontWeight = FontWeight.Medium, fontSize = 18.sp, lineHeight = 24.sp)
    val BodyMono = TextStyle(fontFamily = FontMono, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp)
    val CaptionMono = TextStyle(fontFamily = FontMono, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp)
    val MicroMono = TextStyle(fontFamily = FontMono, fontWeight = FontWeight.Normal, fontSize = 10.sp, lineHeight = 14.sp)
    val MessagePlain = TextStyle(fontFamily = FontPlain, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp)
    val MessageEncrypt = TextStyle(fontFamily = FontMono, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 18.sp)
    val Button = TextStyle(fontFamily = FontMono, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.08.em)
}
