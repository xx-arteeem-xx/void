package com.voidmsg.feature.unlock

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable

/** Startup gate routes (architecture 08): tor_startup → unlock. */
object UnlockRoutes {
    const val TOR_STARTUP = "tor_startup"
    const val UNLOCK = "unlock"
}

fun NavGraphBuilder.torStartupDestination(onConnected: () -> Unit) {
    composable(UnlockRoutes.TOR_STARTUP) { TorStartupScreen(onConnected = onConnected) }
}

fun NavGraphBuilder.unlockDestination(onUnlocked: () -> Unit) {
    composable(UnlockRoutes.UNLOCK) { PinUnlockScreen(onUnlocked = onUnlocked) }
}
