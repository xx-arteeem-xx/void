package com.voidmsg.feature.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.hilt.navigation.compose.hiltViewModel
import com.voidmsg.core.designsystem.component.Numpad
import com.voidmsg.core.designsystem.component.PinDots
import com.voidmsg.core.designsystem.component.VoidButton
import com.voidmsg.core.designsystem.component.VoidButtonVariant
import com.voidmsg.core.designsystem.theme.VoidColors
import com.voidmsg.core.designsystem.theme.VoidDimens
import com.voidmsg.core.designsystem.theme.VoidText
import com.voidmsg.core.designsystem.theme.VoidType

@Composable
fun WelcomeScreen(onInitialize: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().background(VoidColors.BgPrimary).padding(horizontal = 16.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.weight(1f))
        VoidText("> VOID_", style = VoidType.Brand, color = VoidColors.Accent)
        Spacer(Modifier.height(8.dp))
        VoidText("// no servers. no accounts. no traces.", style = VoidType.CaptionMono, color = VoidColors.TextSecondary)
        Spacer(Modifier.height(48.dp))
        VoidButton("INITIALIZE", onClick = onInitialize, variant = VoidButtonVariant.Secondary)
        Spacer(Modifier.weight(1f))
        VoidText("v1.0.0", style = VoidType.CaptionMono, color = VoidColors.TextSecondary)
    }
}

@Composable
fun KeyGenScreen(onContinue: () -> Unit, vm: KeyGenViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.start() }

    Column(
        modifier = Modifier.fillMaxSize().background(VoidColors.BgPrimary).verticalScroll(rememberScrollState()).padding(16.dp),
    ) {
        VoidText("> GENERATING MASTER KEY", style = VoidType.Heading)
        Spacer(Modifier.height(16.dp))
        VoidText(
            "Your master key is being generated on this device. It never leaves your device. It cannot be recovered if lost.",
            style = VoidType.MessagePlain, color = VoidColors.TextSecondary,
        )
        Spacer(Modifier.height(24.dp))
        Column(
            modifier = Modifier.fillMaxWidth().border(VoidDimens.BorderWidth, VoidColors.Border).background(VoidColors.BgTertiary).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            state.rows.forEachIndexed { i, row ->
                val color = if (state.complete) VoidColors.TextDisabled else VoidColors.TextSecondary
                VoidText(row, style = VoidType.MessageEncrypt, color = color, maxLines = 1)
            }
        }
        Spacer(Modifier.height(24.dp))
        if (state.error != null) {
            VoidText(state.error!!, style = VoidType.BodyMono, color = VoidColors.Error)
        } else if (state.complete) {
            VoidText("> key generated [OK]", style = VoidType.BodyMono, color = VoidColors.Accent)
            Spacer(Modifier.height(24.dp))
            VoidButton("CONTINUE", onClick = onContinue, variant = VoidButtonVariant.Secondary)
        } else {
            VoidText("> awaiting initialization_", style = VoidType.BodyMono, color = VoidColors.TextSecondary)
        }
    }
}

@Composable
fun PinSetupScreen(onDone: () -> Unit, vm: PinSetupViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.success) { if (state.success) onDone() }

    Column(modifier = Modifier.fillMaxSize().background(VoidColors.BgPrimary)) {
        Column(modifier = Modifier.padding(16.dp)) {
            val header = if (state.phase == PinSetupViewModel.Phase.ENTRY) "> SET PIN" else "> CONFIRM PIN"
            VoidText(header, style = VoidType.Heading)
            Spacer(Modifier.height(6.dp))
            VoidText("// this protects access to your device", style = VoidType.CaptionMono, color = VoidColors.TextSecondary)
            Spacer(Modifier.height(36.dp))
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                PinDots(filled = state.count, error = state.error)
            }
            Spacer(Modifier.height(20.dp))
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                when {
                    state.error -> VoidText("// pin mismatch. try again.", style = VoidType.CaptionMono, color = VoidColors.Error)
                    state.success -> VoidText("// pin set [OK]", style = VoidType.CaptionMono, color = VoidColors.Accent)
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Numpad(onDigit = vm::onDigit, onBackspace = vm::onBackspace)
    }
}

@Composable
fun SetupCompleteScreen(onOpen: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().background(VoidColors.BgPrimary).padding(horizontal = 16.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.weight(1f))
        VoidText("[OK]", style = VoidType.Brand.copy(), color = VoidColors.Accent)
        Spacer(Modifier.height(8.dp))
        VoidText("> system initialized", style = VoidType.Heading)
        Spacer(Modifier.height(24.dp))
        StatusRow("master key:", "generated ✓", VoidColors.Accent)
        StatusRow("pin protection:", "active ✓", VoidColors.Accent)
        StatusRow("tor network:", "on first use", VoidColors.TextSecondary)
        Spacer(Modifier.height(48.dp))
        VoidButton("OPEN VOID", onClick = onOpen, variant = VoidButtonVariant.Secondary)
        Spacer(Modifier.weight(1f))
    }
}

@Composable
private fun StatusRow(label: String, value: String, valueColor: androidx.compose.ui.graphics.Color) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        VoidText(label, style = VoidType.BodyMono, color = VoidColors.TextSecondary)
        VoidText(value, style = VoidType.BodyMono, color = valueColor)
    }
}
