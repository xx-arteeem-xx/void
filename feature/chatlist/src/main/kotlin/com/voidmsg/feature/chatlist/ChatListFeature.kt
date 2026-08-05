package com.voidmsg.feature.chatlist

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.voidmsg.core.designsystem.component.StatusIndicator
import com.voidmsg.core.designsystem.component.VoidButton
import com.voidmsg.core.designsystem.component.VoidButtonVariant
import com.voidmsg.core.designsystem.component.VoidCard
import com.voidmsg.core.designsystem.component.VoidTopBar
import com.voidmsg.core.designsystem.theme.VoidColors
import com.voidmsg.core.designsystem.theme.VoidText
import com.voidmsg.core.designsystem.theme.VoidType
import com.voidmsg.core.domain.model.ChatSummary
import com.voidmsg.core.domain.model.ConnectionState
import com.voidmsg.core.domain.usecase.GetChatListUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

object ChatListRoutes {
    const val CHAT_LIST = "chat_list"
    const val NEW_CHAT = "new_chat"
}

private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

@HiltViewModel
class ChatListViewModel @Inject constructor(
    getChatList: GetChatListUseCase,
) : ViewModel() {
    val chats: StateFlow<List<ChatSummary>> =
        getChatList().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
}

@Composable
fun ChatListScreen(
    onOpenChat: (String) -> Unit,
    onNewChat: () -> Unit,
    onSettings: () -> Unit,
    vm: ChatListViewModel = hiltViewModel(),
) {
    val chats by vm.chats.collectAsStateWithLifecycle()
    Box(modifier = Modifier.fillMaxSize().background(VoidColors.BgPrimary)) {
        Column(modifier = Modifier.fillMaxSize()) {
            VoidTopBar(title = "> VOID", trailingText = "⚙", onTrailing = onSettings, modifier = Modifier.background(VoidColors.BgSecondary))
            if (chats.isEmpty()) {
                Column(modifier = Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    VoidText("> no chats_", style = VoidType.Heading, color = VoidColors.TextSecondary)
                    Spacer(Modifier.height(8.dp))
                    VoidText("// create a new chat or connect using a code", style = VoidType.CaptionMono, color = VoidColors.TextDisabled)
                }
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize().padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(chats, key = { it.id.toHex() }) { chat -> ChatRow(chat) { onOpenChat(chat.id.toHex()) } }
                }
            }
        }
        Box(modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp).width(150.dp)) {
            VoidButton("+ NEW CHAT", onClick = onNewChat, variant = VoidButtonVariant.Secondary)
        }
    }
}

@Composable
private fun ChatRow(chat: ChatSummary, onClick: () -> Unit) {
    VoidCard(onClick = onClick) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                VoidText(chat.name.ifEmpty { "•••" }, style = VoidType.BodyMono, color = VoidColors.TextPrimary, maxLines = 1)
                VoidText("// with: ${chat.peerDisplayName.ifEmpty { "unknown" }}", style = VoidType.CaptionMono, color = VoidColors.TextSecondary, maxLines = 1)
            }
            val online = chat.connectionState == ConnectionState.CONNECTED
            StatusIndicator(online = online, label = if (online) "active" else "offline")
        }
    }
}

@Composable
fun NewChatScreen(onCreate: () -> Unit, onJoin: () -> Unit, onBack: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize().background(VoidColors.BgPrimary)) {
        VoidTopBar(title = "> NEW CHAT", onBack = onBack, modifier = Modifier.background(VoidColors.BgSecondary))
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            VoidCard(onClick = onCreate) {
                VoidText("CREATE CHAT", style = VoidType.BodyMono, color = VoidColors.Accent)
                VoidText("// set your name, get a code + show your address", style = VoidType.CaptionMono, color = VoidColors.TextSecondary)
            }
            VoidCard(onClick = onJoin) {
                VoidText("CONNECT TO DEVICE", style = VoidType.BodyMono, color = VoidColors.Accent)
                VoidText("// enter peer onion + 8-digit code", style = VoidType.CaptionMono, color = VoidColors.TextSecondary)
            }
        }
    }
}

fun NavGraphBuilder.chatListDestination(onOpenChat: (String) -> Unit, onNewChat: () -> Unit, onSettings: () -> Unit) {
    composable(ChatListRoutes.CHAT_LIST) { ChatListScreen(onOpenChat, onNewChat, onSettings) }
}

fun NavGraphBuilder.newChatDestination(onCreate: () -> Unit, onJoin: () -> Unit, onBack: () -> Unit) {
    composable(ChatListRoutes.NEW_CHAT) { NewChatScreen(onCreate, onJoin, onBack) }
}
