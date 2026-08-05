package com.voidmsg

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.voidmsg.core.domain.repository.SessionRepository
import com.voidmsg.core.domain.usecase.GetLockTimeoutUseCase
import com.voidmsg.core.domain.usecase.LockAppUseCase
import com.voidmsg.feature.onboarding.OnboardingRoutes
import com.voidmsg.feature.unlock.UnlockRoutes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * App-root state: decides the start destination (setup done → tor gate, else
 * onboarding) and owns the background auto-lock timeout logic (architecture 08).
 */
@HiltViewModel
class RootViewModel @Inject constructor(
    private val session: SessionRepository,
    private val getLockTimeout: GetLockTimeoutUseCase,
    private val lockApp: LockAppUseCase,
) : ViewModel() {

    private val _startDestination = MutableStateFlow<String?>(null)
    val startDestination: StateFlow<String?> = _startDestination.asStateFlow()

    private var backgroundedAt: Long = 0L

    init {
        viewModelScope.launch {
            _startDestination.value =
                if (session.isSetupComplete()) UnlockRoutes.TOR_STARTUP else OnboardingRoutes.GRAPH
        }
    }

    fun onBackgrounded() { backgroundedAt = System.currentTimeMillis() }

    /**
     * On return to foreground: if the app is unlocked and was backgrounded longer
     * than the lock timeout, wipe the master key and report that a re-lock is due so
     * the UI can force-navigate to the PIN screen (08, 07 §7.1).
     */
    fun onForegrounded(onRelock: () -> Unit) {
        if (!session.isUnlocked()) return
        viewModelScope.launch {
            val timeoutMs = getLockTimeout().seconds * 1000L
            val elapsed = System.currentTimeMillis() - backgroundedAt
            if (backgroundedAt > 0 && elapsed >= timeoutMs) {
                lockApp()
                onRelock()
            }
        }
    }
}
