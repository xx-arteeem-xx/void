package com.voidmsg

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.rememberNavController
import com.voidmsg.core.designsystem.theme.VoidColors
import com.voidmsg.core.designsystem.theme.VoidTheme
import com.voidmsg.feature.unlock.UnlockRoutes
import com.voidmsg.navigation.VoidNavHost
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Single-Activity host (D18, 08). FLAG_SECURE is set before content is drawn and is
 * never removed — it blocks screenshots/recording/recents-thumbnail everywhere at
 * once (07 §7.5).
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var networkBootstrap: NetworkBootstrap

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // FLAG_SECURE blocks screenshots/recents (07 §7.5) in real (release) builds.
        // Debug builds skip it so the screen can be inspected during development.
        val debuggable = applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0
        if (!debuggable) {
            window.setFlags(
                WindowManager.LayoutParams.FLAG_SECURE,
                WindowManager.LayoutParams.FLAG_SECURE,
            )
        }
        // Start Tor foreground service (the tor gate drives TorState → Connected).
        startForegroundService(Intent(this, com.voidmsg.service.TorForegroundService::class.java))
        // Wire transport ↔ data and start the inbound listener when Tor connects.
        networkBootstrap.start()
        setContent { VoidTheme { VoidApp() } }
    }
}

@Composable
private fun VoidApp() {
    val rootViewModel: RootViewModel = hiltViewModel()
    val startDestination by rootViewModel.startDestination.collectAsStateWithLifecycle()
    val navController = rememberNavController()

    // Auto-lock on background timeout (architecture 08). ProcessLifecycleOwner is
    // app-scoped so this fires for real background/foreground, not config changes.
    DisposableEffect(Unit) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> rootViewModel.onBackgrounded()
                Lifecycle.Event.ON_START -> rootViewModel.onForegrounded {
                    navController.navigate(UnlockRoutes.UNLOCK) { popUpTo(0) { inclusive = true } }
                }
                else -> Unit
            }
        }
        ProcessLifecycleOwner.get().lifecycle.addObserver(observer)
        onDispose { ProcessLifecycleOwner.get().lifecycle.removeObserver(observer) }
    }

    val start = startDestination
    if (start == null) {
        Surface(modifier = Modifier.fillMaxSize().background(VoidColors.BgPrimary), color = VoidColors.BgPrimary) {}
    } else {
        VoidNavHost(navController = navController, startDestination = start)
    }
}
