package com.voidmsg.feature.chat

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.voidmsg.core.designsystem.component.LoadingDots
import com.voidmsg.core.designsystem.component.VoidButton
import com.voidmsg.core.designsystem.component.VoidButtonVariant
import com.voidmsg.core.designsystem.component.VoidInput
import com.voidmsg.core.designsystem.component.VoidProgressBar
import com.voidmsg.core.designsystem.component.VoidTopBar
import com.voidmsg.core.designsystem.theme.VoidColors
import com.voidmsg.core.designsystem.theme.VoidDimens
import com.voidmsg.core.designsystem.theme.VoidText
import com.voidmsg.core.designsystem.theme.VoidType

@Composable
fun CreateChatScreen(onPeerConnected: (String) -> Unit, onBack: () -> Unit, vm: CreateChatViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(state.peerConnectedChatId) { state.peerConnectedChatId?.let(onPeerConnected) }

    Column(modifier = Modifier.fillMaxSize().background(VoidColors.BgPrimary)) {
        VoidTopBar(title = "> CREATE CHAT", onBack = onBack, modifier = Modifier.background(VoidColors.BgSecondary))
        Column(modifier = Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (state.code == null) {
                VoidText("// chat name", style = VoidType.CaptionMono, color = VoidColors.TextSecondary)
                VoidInput(value = state.chatName, onValueChange = vm::setChatName, placeholder = "e.g. work")
                VoidText("// your name in this chat", style = VoidType.CaptionMono, color = VoidColors.TextSecondary)
                VoidInput(value = state.myName, onValueChange = vm::setMyName, placeholder = "e.g. alice")
                Spacer(Modifier.height(8.dp))
                VoidButton("GENERATE CODE", onClick = vm::generate, variant = VoidButtonVariant.Primary, enabled = state.canGenerate)
                if (state.error != null) VoidText(state.error!!, style = VoidType.CaptionMono, color = VoidColors.Error)
            } else {
                VoidText("// share your address (QR) + the code below", style = VoidType.CaptionMono, color = VoidColors.TextSecondary)
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    QrImage(text = state.onion)
                }
                Column(
                    modifier = Modifier.fillMaxWidth().border(VoidDimens.BorderWidth, VoidColors.Border).background(VoidColors.BgTertiary).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    VoidText("// onion", style = VoidType.MicroMono, color = VoidColors.TextDisabled)
                    VoidText(state.onion.ifEmpty { "…" }, style = VoidType.MessageEncrypt, color = VoidColors.Accent)
                    VoidText(if (copied) "// copied!" else "COPY", style = VoidType.CaptionMono, color = VoidColors.Accent,
                        modifier = Modifier.clickable { clipboard.setText(AnnotatedString(state.onion)); copied = true })
                }
                Column(
                    modifier = Modifier.fillMaxWidth().border(VoidDimens.BorderWidth, VoidColors.BorderFocus).background(VoidColors.BgTertiary).padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    VoidText("// code (share separately)", style = VoidType.MicroMono, color = VoidColors.TextDisabled)
                    VoidText(spaced(state.code!!), style = VoidType.Display, color = VoidColors.Accent)
                }
                if (state.expired) {
                    VoidText("// code expired — go back and create again", style = VoidType.CaptionMono, color = VoidColors.Error)
                } else {
                    VoidProgressBar(progress = state.secondsLeft / 60f)
                    VoidText("// waiting for peer · ${state.secondsLeft}s", style = VoidType.CaptionMono, color = VoidColors.TextSecondary)
                }
            }
        }
    }
}

@Composable
fun JoinChatScreen(onFound: (String) -> Unit, onBack: () -> Unit, vm: JoinChatViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.foundChatIdHex) { state.foundChatIdHex?.let(onFound) }

    val scanLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
        result.contents?.let { vm.setOnion(it.trim()) }
    }

    Column(modifier = Modifier.fillMaxSize().background(VoidColors.BgPrimary)) {
        VoidTopBar(title = "> CONNECT TO DEVICE", onBack = onBack, modifier = Modifier.background(VoidColors.BgSecondary))
        Column(modifier = Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            VoidText("// peer onion address", style = VoidType.CaptionMono, color = VoidColors.TextSecondary)
            VoidInput(value = state.onion, onValueChange = vm::setOnion, placeholder = "xxxxxxxx…onion", singleLine = false)
            Box(modifier = Modifier.height(48.dp)) {
                VoidButton("SCAN QR", onClick = {
                    scanLauncher.launch(ScanOptions().setOrientationLocked(false).setPrompt("scan onion QR").setBeepEnabled(false))
                }, variant = VoidButtonVariant.Secondary)
            }
            VoidText("// 8-digit code", style = VoidType.CaptionMono, color = VoidColors.TextSecondary)
            VoidInput(value = state.code, onValueChange = vm::setCode, placeholder = "12345678", keyboardType = KeyboardType.Number)
            VoidText("// your name in this chat", style = VoidType.CaptionMono, color = VoidColors.TextSecondary)
            VoidInput(value = state.myName, onValueChange = vm::setMyName, placeholder = "e.g. bob")
            Spacer(Modifier.height(8.dp))
            when (state.phase) {
                JoinChatViewModel.Phase.CONNECTING -> LoadingDots(label = "// connecting over tor")
                JoinChatViewModel.Phase.ERROR -> VoidText("// connect failed — check onion + code", style = VoidType.CaptionMono, color = VoidColors.Error)
                else -> {}
            }
            VoidButton("CONNECT", onClick = vm::connect, variant = VoidButtonVariant.Primary, enabled = vm.canConnect)
        }
    }
}

private fun spaced(code: String): String = if (code.length == 8) "${code.take(4)} ${code.drop(4)}" else code
