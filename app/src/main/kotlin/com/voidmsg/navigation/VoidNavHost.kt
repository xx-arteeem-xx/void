package com.voidmsg.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import com.voidmsg.feature.chat.ChatRoutes
import com.voidmsg.feature.chat.chatDestination
import com.voidmsg.feature.chat.chatSettingsDestination
import com.voidmsg.feature.chat.createChatDestination
import com.voidmsg.feature.chat.joinChatDestination
import com.voidmsg.feature.chatlist.ChatListRoutes
import com.voidmsg.feature.chatlist.chatListDestination
import com.voidmsg.feature.chatlist.newChatDestination
import com.voidmsg.feature.onboarding.OnboardingRoutes
import com.voidmsg.feature.onboarding.onboardingGraph
import com.voidmsg.feature.settings.SettingsRoutes
import com.voidmsg.feature.settings.settingsDestination
import com.voidmsg.feature.unlock.UnlockRoutes
import com.voidmsg.feature.unlock.torStartupDestination
import com.voidmsg.feature.unlock.unlockDestination

/**
 * The single NavHost assembling every feature graph (architecture 08). Back-stack
 * manipulations follow doc 08: after onboarding/tor/unlock the previous stage is
 * popped so Back never returns to a completed gate.
 */
@Composable
fun VoidNavHost(navController: NavHostController, startDestination: String) {
    NavHost(navController = navController, startDestination = startDestination) {
        onboardingGraph(navController, onFinished = {
            navController.navigate(UnlockRoutes.TOR_STARTUP) {
                popUpTo(OnboardingRoutes.GRAPH) { inclusive = true }
            }
        })

        torStartupDestination(onConnected = {
            navController.navigate(UnlockRoutes.UNLOCK) {
                popUpTo(UnlockRoutes.TOR_STARTUP) { inclusive = true }
            }
        })

        unlockDestination(onUnlocked = {
            navController.navigate(ChatListRoutes.CHAT_LIST) {
                popUpTo(UnlockRoutes.UNLOCK) { inclusive = true }
            }
        })

        chatListDestination(
            onOpenChat = { id -> navController.navigate(ChatRoutes.chat(id)) },
            onNewChat = { navController.navigate(ChatListRoutes.NEW_CHAT) },
            onSettings = { navController.navigate(SettingsRoutes.APP_SETTINGS) },
        )

        newChatDestination(
            onCreate = { navController.navigate(ChatRoutes.CREATE_CHAT) },
            onJoin = { navController.navigate(ChatRoutes.JOIN_CHAT) },
            onBack = { navController.popBackStack() },
        )

        createChatDestination(
            onPeerConnected = { id ->
                navController.navigate(ChatRoutes.chat(id)) {
                    popUpTo(ChatListRoutes.CHAT_LIST) { inclusive = false }
                }
            },
            onBack = { navController.popBackStack() },
        )

        joinChatDestination(
            onFound = { id ->
                navController.navigate(ChatRoutes.chat(id)) {
                    popUpTo(ChatListRoutes.CHAT_LIST) { inclusive = false }
                }
            },
            onBack = { navController.popBackStack() },
        )

        chatDestination(
            onSettings = { id -> navController.navigate(ChatRoutes.chatSettings(id)) },
            onBack = { navController.popBackStack() },
        )

        chatSettingsDestination(
            onBack = { navController.popBackStack() },
            onDeleted = { navController.popBackStack(ChatListRoutes.CHAT_LIST, inclusive = false) },
        )

        settingsDestination(
            onBack = { navController.popBackStack() },
            onLocked = {
                navController.navigate(UnlockRoutes.UNLOCK) { popUpTo(0) { inclusive = true } }
            },
        )
    }
}
