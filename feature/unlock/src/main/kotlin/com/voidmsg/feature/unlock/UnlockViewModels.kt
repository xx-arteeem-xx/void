package com.voidmsg.feature.unlock

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.voidmsg.core.common.VoidResult
import com.voidmsg.core.domain.model.TorState
import com.voidmsg.core.domain.model.UnlockResult
import com.voidmsg.core.domain.usecase.GetTorStatusUseCase
import com.voidmsg.core.domain.usecase.RestartTorUseCase
import com.voidmsg.core.domain.usecase.UnlockWithPinUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Screen 05 — PIN unlock. Drives the DEFAULT/ERROR/COOLDOWN/LOCKED design states. */
@HiltViewModel
class PinUnlockViewModel @Inject constructor(
    private val unlockWithPin: UnlockWithPinUseCase,
) : ViewModel() {

    data class State(
        val count: Int = 0,
        val validating: Boolean = false,
        val attemptsLeft: Int? = null,
        val cooldownSeconds: Int = 0,
        val locked: Boolean = false,
        val unlocked: Boolean = false,
    ) {
        val error: Boolean get() = attemptsLeft != null || cooldownSeconds > 0
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val buffer = StringBuilder()

    fun onDigit(d: Int) {
        val s = _state.value
        if (s.locked || s.validating || s.cooldownSeconds > 0 || buffer.length >= 4) return
        buffer.append(d)
        _state.value = s.copy(count = buffer.length, attemptsLeft = null)
        if (buffer.length == 4) submit()
    }

    fun onBackspace() {
        if (buffer.isNotEmpty()) buffer.deleteCharAt(buffer.length - 1)
        _state.value = _state.value.copy(count = buffer.length)
    }

    private fun submit() {
        val pin = buffer.toString().toCharArray()
        buffer.clear()
        _state.value = _state.value.copy(validating = true, count = 4)
        viewModelScope.launch {
            when (val r = unlockWithPin(pin)) {
                is VoidResult.Err -> _state.value = _state.value.copy(validating = false, count = 0, attemptsLeft = null)
                is VoidResult.Ok -> when (val u = r.value) {
                    is UnlockResult.Success -> _state.value = _state.value.copy(validating = false, unlocked = true)
                    is UnlockResult.WrongPin -> _state.value = _state.value.copy(validating = false, count = 0, attemptsLeft = u.attemptsLeft)
                    is UnlockResult.Cooldown -> startCooldown(u.remainingSeconds)
                    is UnlockResult.PermanentlyLocked -> _state.value = _state.value.copy(validating = false, locked = true, count = 0)
                }
            }
        }
    }

    private fun startCooldown(seconds: Int) {
        _state.value = _state.value.copy(validating = false, count = 0, attemptsLeft = null, cooldownSeconds = seconds)
        viewModelScope.launch {
            var s = seconds
            while (s > 0) {
                delay(1000)
                s--
                _state.value = _state.value.copy(cooldownSeconds = s)
            }
        }
    }
}

/** Screen 14 — Tor bootstrap gate before unlock (architecture 03 §3.1, 08). */
@HiltViewModel
class TorStartupViewModel @Inject constructor(
    getTorStatus: GetTorStatusUseCase,
    private val restartTor: RestartTorUseCase,
) : ViewModel() {

    data class State(
        val progress: Int = 0,
        val message: String = "starting",
        val failed: Boolean = false,
        val connected: Boolean = false,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            getTorStatus().collect { tor ->
                _state.value = when (tor) {
                    is TorState.Stopped -> _state.value.copy(message = "stopped")
                    is TorState.Starting -> _state.value.copy(message = "starting", failed = false)
                    is TorState.Bootstrapping -> _state.value.copy(progress = tor.progress, message = tor.message, failed = false)
                    is TorState.Connected -> _state.value.copy(progress = 100, connected = true)
                    is TorState.Failed -> _state.value.copy(failed = true, message = tor.reason)
                }
            }
        }
    }

    fun retry() {
        _state.value = _state.value.copy(failed = false, progress = 0, message = "starting")
        viewModelScope.launch { restartTor() }
    }
}
