package com.voidmsg.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.voidmsg.core.designsystem.theme.VoidColors
import com.voidmsg.core.designsystem.theme.VoidDimens
import com.voidmsg.core.designsystem.theme.VoidText
import com.voidmsg.core.designsystem.theme.VoidType

/** Delivery state of an outgoing message, shown in its meta line. */
enum class MessageStatus { NONE, SENDING, DELIVERED, FAILED }

/**
 * A message block (TZ #01 MessageBlock). Outgoing = right-aligned on secondary bg;
 * incoming = left-aligned on tertiary bg (clear who sent what). ENCRYPTED shows mono
 * hex; DECRYPTED shows plaintext (Inter) with an accent border + countdown. Tapping
 * toggles: encrypted → decrypt, decrypted → re-encrypt. No bubbles, no avatars.
 */
@Composable
fun MessageBlock(
    encryptedHex: String,
    outgoing: Boolean,
    senderName: String,
    modifier: Modifier = Modifier,
    decryptedText: String? = null,
    secondsLeft: Int? = null,
    status: MessageStatus = MessageStatus.NONE,
    timestamp: String = "",
    onTap: () -> Unit = {},
) {
    val decrypted = decryptedText != null
    val borderColor = if (decrypted) VoidColors.Accent else VoidColors.Border
    val bg = if (outgoing) VoidColors.BgSecondary else VoidColors.BgTertiary

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (outgoing) Arrangement.End else Arrangement.Start,
    ) {
        Column(
            modifier = modifier
                .fillMaxWidth(0.82f)
                .border(VoidDimens.BorderWidth, borderColor, VoidDimens.Shape)
                .background(bg, VoidDimens.Shape)
                .clickable(onClick = onTap)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (decrypted) {
                VoidText(decryptedText!!, style = VoidType.MessagePlain, color = VoidColors.TextPrimary)
            } else {
                VoidText(encryptedHex, style = VoidType.MessageEncrypt, color = VoidColors.TextSecondary)
            }
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val meta = buildString {
                    append(senderName.ifBlank { if (outgoing) "you" else "peer" })
                    if (timestamp.isNotEmpty()) append(" · $timestamp")
                    if (decrypted && secondsLeft != null) append(" · ${secondsLeft}s")
                }
                VoidText(
                    meta,
                    style = VoidType.MicroMono,
                    color = if (outgoing) VoidColors.AccentDim else VoidColors.TextDisabled,
                    modifier = Modifier.weight(1f),
                )
                when (status) {
                    MessageStatus.SENDING -> VoidText("sending…", style = VoidType.MicroMono, color = VoidColors.TextDisabled)
                    MessageStatus.DELIVERED -> VoidText("✓", style = VoidType.MicroMono, color = VoidColors.AccentDim)
                    MessageStatus.FAILED -> VoidText("✗ failed", style = VoidType.MicroMono, color = VoidColors.Error)
                    MessageStatus.NONE -> Unit
                }
            }
        }
    }
}
