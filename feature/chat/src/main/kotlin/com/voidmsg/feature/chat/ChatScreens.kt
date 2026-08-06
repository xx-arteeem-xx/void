package com.voidmsg.feature.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.voidmsg.core.designsystem.component.MessageBlock
import com.voidmsg.core.designsystem.component.MessageStatus
import com.voidmsg.core.designsystem.component.VoidButton
import com.voidmsg.core.designsystem.component.VoidButtonVariant
import com.voidmsg.core.designsystem.component.VoidDialog
import com.voidmsg.core.designsystem.component.VoidInput
import com.voidmsg.core.designsystem.component.VoidTopBar
import com.voidmsg.core.designsystem.theme.VoidColors
import com.voidmsg.core.designsystem.theme.VoidText
import com.voidmsg.core.designsystem.theme.VoidType
import com.voidmsg.core.domain.model.DeliveryStatus
import com.voidmsg.core.domain.model.MessageDirection
import com.voidmsg.core.domain.usecase.DeleteChatUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

@Composable
fun ChatScreen(onSettings: (String) -> Unit, onBack: () -> Unit, chatIdHex: String, vm: ChatViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()

    Column(modifier = Modifier.fillMaxSize().background(VoidColors.BgPrimary)) {
        VoidTopBar(
            title = "> " + state.chatName.ifBlank { "chat" },
            subtitle = if (state.online) "// online · ${state.peerName.ifBlank { "peer" }}" else "// offline",
            onBack = onBack,
            trailingText = "⚙",
            onTrailing = { onSettings(chatIdHex) },
            modifier = Modifier.background(VoidColors.BgSecondary),
        )
        if (state.reconnecting) {
            Box(modifier = Modifier.fillMaxWidth().background(VoidColors.BgTertiary).padding(8.dp), contentAlignment = Alignment.Center) {
                VoidText("// reconnecting…", style = VoidType.CaptionMono, color = VoidColors.Error)
            }
        }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp),
            reverseLayout = true,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(state.messages.reversed(), key = { it.model.id.toHex() }) { mv ->
                val outgoing = mv.model.direction == MessageDirection.OUT
                MessageBlock(
                    encryptedHex = mv.model.encryptedHex.take(96),
                    outgoing = outgoing,
                    senderName = if (outgoing) "you" else state.peerName.ifBlank { "peer" },
                    decryptedText = mv.plaintext,
                    secondsLeft = mv.secondsLeft,
                    status = if (!outgoing) MessageStatus.NONE else when (mv.model.deliveryStatus) {
                        DeliveryStatus.PENDING -> MessageStatus.SENDING
                        DeliveryStatus.DELIVERED -> MessageStatus.DELIVERED
                        DeliveryStatus.FAILED -> MessageStatus.FAILED
                    },
                    onTap = { vm.toggle(mv.model.id.toHex()) },
                )
            }
        }
        // input bar — sending is only possible while the peer is online (connected)
        Row(
            modifier = Modifier.fillMaxWidth().background(VoidColors.BgSecondary).padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(modifier = Modifier.weight(1f)) {
                VoidInput(
                    value = state.input,
                    onValueChange = vm::setInput,
                    placeholder = if (state.online) "// message" else "// peer offline",
                    enabled = state.online,
                )
            }
            Box(modifier = Modifier.width(88.dp).height(48.dp)) {
                VoidButton("SEND", onClick = vm::send, variant = VoidButtonVariant.Secondary, enabled = state.online && state.input.isNotBlank())
            }
        }
    }
}

@HiltViewModel
class ChatSettingsViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val deleteChat: DeleteChatUseCase,
) : ViewModel() {
    private val chatId: ByteArray = (savedStateHandle.get<String>("chatId") ?: "").hexToBytes()
    fun delete(onDone: () -> Unit) {
        viewModelScope.launch { deleteChat(chatId); onDone() }
    }
}

@Composable
fun ChatSettingsScreen(onBack: () -> Unit, onDeleted: () -> Unit, vm: ChatSettingsViewModel = hiltViewModel()) {
    var showDialog by remember { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxSize().background(VoidColors.BgPrimary)) {
        VoidTopBar(title = "> CHAT SETTINGS", onBack = onBack, modifier = Modifier.background(VoidColors.BgSecondary))
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            VoidText("// destructive", style = VoidType.MicroMono, color = VoidColors.TextDisabled)
            VoidButton("DELETE FOREVER", onClick = { showDialog = true }, variant = VoidButtonVariant.Secondary)
        }
    }
    if (showDialog) {
        VoidDialog(
            title = "> DELETE CHAT",
            message = "// this permanently deletes the chat and all messages on this device.",
            confirmText = "DELETE",
            onConfirm = { showDialog = false; vm.delete(onDeleted) },
            onDismiss = { showDialog = false },
        )
    }
}
