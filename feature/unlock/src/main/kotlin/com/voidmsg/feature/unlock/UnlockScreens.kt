package com.voidmsg.feature.unlock

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.LaunchedEffect
import com.voidmsg.core.designsystem.component.LoadingDots
import com.voidmsg.core.designsystem.component.Numpad
import com.voidmsg.core.designsystem.component.PinDots
import com.voidmsg.core.designsystem.component.VoidButton
import com.voidmsg.core.designsystem.component.VoidButtonVariant
import com.voidmsg.core.designsystem.component.VoidProgressBar
import com.voidmsg.core.designsystem.theme.VoidColors
import com.voidmsg.core.designsystem.theme.VoidText
import com.voidmsg.core.designsystem.theme.VoidType

@Composable
fun PinUnlockScreen(onUnlocked: () -> Unit, vm: PinUnlockViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.unlocked) { if (state.unlocked) onUnlocked() }

    Column(modifier = Modifier.fillMaxSize().background(VoidColors.BgPrimary)) {
        Column(modifier = Modifier.fillMaxWidth().padding(top = 32.dp, start = 16.dp, end = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            VoidText("> VOID_", style = VoidType.Display, color = VoidColors.Accent)
            Spacer(Modifier.height(6.dp))
            VoidText("// unlock to continue", style = VoidType.CaptionMono, color = VoidColors.TextSecondary)
            Spacer(Modifier.height(32.dp))
            if (!state.locked) {
                PinDots(filled = state.count, error = state.error)
            }
            Spacer(Modifier.height(20.dp))
            Box(modifier = Modifier.fillMaxWidth().height(48.dp), contentAlignment = Alignment.Center) {
                when {
                    state.locked -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        VoidText("// device locked", style = VoidType.BodyMono, color = VoidColors.Error)
                        VoidText("// data on this device is inaccessible", style = VoidType.CaptionMono, color = VoidColors.Error)
                    }
                    state.cooldownSeconds > 0 -> VoidText("// locked · try again in ${state.cooldownSeconds}s", style = VoidType.CaptionMono, color = VoidColors.Error)
                    state.attemptsLeft != null -> VoidText("// invalid pin · ${state.attemptsLeft} attempts remaining", style = VoidType.CaptionMono, color = VoidColors.Error)
                    state.validating -> LoadingDots(label = "// verifying")
                }
            }
        }
        Spacer(Modifier.weight(1f))
        // LOCKED removes the numpad entirely (design: absent, not disabled)
        if (!state.locked) {
            Numpad(onDigit = vm::onDigit, onBackspace = vm::onBackspace, enabled = state.cooldownSeconds == 0 && !state.validating)
        }
    }
}

@Composable
fun TorStartupScreen(onConnected: () -> Unit, vm: TorStartupViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.connected) { if (state.connected) onConnected() }

    Column(
        modifier = Modifier.fillMaxSize().background(VoidColors.BgPrimary).padding(24.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        VoidText("> CONNECTING TO TOR", style = VoidType.Heading)
        Spacer(Modifier.height(24.dp))
        VoidProgressBar(progress = state.progress / 100f)
        Spacer(Modifier.height(12.dp))
        if (state.failed) {
            VoidText("// bootstrap failed: ${state.message}", style = VoidType.CaptionMono, color = VoidColors.Error)
            Spacer(Modifier.height(24.dp))
            VoidButton("RETRY", onClick = vm::retry, variant = VoidButtonVariant.Secondary)
        } else {
            VoidText("// ${state.message} · ${state.progress}%", style = VoidType.CaptionMono, color = VoidColors.TextSecondary)
        }
    }
}
