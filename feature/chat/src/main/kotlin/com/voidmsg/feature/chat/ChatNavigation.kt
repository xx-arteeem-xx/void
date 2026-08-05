package com.voidmsg.feature.chat

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument

/**
 * Chat-flow destinations (architecture 08). chatId (and the ephemeral pairing code)
 * are route args; no secrets. Each destination takes explicit navigation callbacks
 * so the feature stays free of the app's NavController.
 */
fun NavGraphBuilder.createChatDestination(onPeerConnected: (String) -> Unit, onBack: () -> Unit) {
    composable(ChatRoutes.CREATE_CHAT) { CreateChatScreen(onPeerConnected = onPeerConnected, onBack = onBack) }
}

fun NavGraphBuilder.joinChatDestination(onFound: (String) -> Unit, onBack: () -> Unit) {
    composable(ChatRoutes.JOIN_CHAT) { JoinChatScreen(onFound = onFound, onBack = onBack) }
}

fun NavGraphBuilder.chatDestination(onSettings: (String) -> Unit, onBack: () -> Unit) {
    composable(
        ChatRoutes.CHAT,
        arguments = listOf(navArgument("chatId") { type = NavType.StringType }),
    ) { entry ->
        ChatScreen(onSettings = onSettings, onBack = onBack, chatIdHex = entry.arguments?.getString("chatId") ?: "")
    }
}

fun NavGraphBuilder.chatSettingsDestination(onBack: () -> Unit, onDeleted: () -> Unit) {
    composable(
        ChatRoutes.CHAT_SETTINGS,
        arguments = listOf(navArgument("chatId") { type = NavType.StringType }),
    ) { ChatSettingsScreen(onBack = onBack, onDeleted = onDeleted) }
}
