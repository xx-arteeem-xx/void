package com.voidmsg.feature.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.voidmsg.core.common.VoidConstants
import com.voidmsg.core.common.VoidResult
import com.voidmsg.core.domain.model.ConnectionState
import com.voidmsg.core.domain.model.JoinResult
import com.voidmsg.core.domain.usecase.CreateChatUseCase
import com.voidmsg.core.domain.usecase.GetMyAddressUseCase
import com.voidmsg.core.domain.usecase.JoinChatUseCase
import com.voidmsg.core.domain.usecase.ObserveConnectionStateUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Create chat: enter chat name + my display name → generate an 8-digit code (60s) →
 * show my onion + QR(onion) + code. When the peer connects (validates the code), the
 * connection for this chatId flips to CONNECTED and we auto-navigate into the chat.
 */
@HiltViewModel
class CreateChatViewModel @Inject constructor(
    private val createChat: CreateChatUseCase,
    private val getMyAddress: GetMyAddressUseCase,
    private val observeConnection: ObserveConnectionStateUseCase,
) : ViewModel() {

    data class State(
        val chatName: String = "",
        val myName: String = "",
        val generating: Boolean = false,
        val onion: String = "",
        val code: String? = null,
        val secondsLeft: Int = 60,
        val expired: Boolean = false,
        val peerConnectedChatId: String? = null,
        val error: String? = null,
    ) {
        val canGenerate: Boolean get() = chatName.isNotBlank() && myName.isNotBlank() && !generating && code == null
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    fun setChatName(v: String) { _state.value = _state.value.copy(chatName = v) }
    fun setMyName(v: String) { _state.value = _state.value.copy(myName = v) }

    fun generate() {
        val s = _state.value
        if (!s.canGenerate) return
        _state.value = s.copy(generating = true, error = null)
        viewModelScope.launch {
            when (val r = createChat(s.chatName.trim(), s.myName.trim())) {
                is VoidResult.Ok -> {
                    val chatId = r.value.chatId
                    _state.value = _state.value.copy(
                        generating = false,
                        code = r.value.code,
                        onion = getMyAddress() ?: "",
                        secondsLeft = (VoidConstants.CODE_EXPIRY_MS / 1000).toInt(),
                        expired = false,
                    )
                    startCountdown()
                    viewModelScope.launch {
                        observeConnection(chatId).collect { st ->
                            if (st == ConnectionState.CONNECTED) {
                                _state.value = _state.value.copy(peerConnectedChatId = chatId.toHex())
                            }
                        }
                    }
                }
                is VoidResult.Err -> _state.value = _state.value.copy(generating = false, error = "// failed to create chat")
            }
        }
    }

    private fun startCountdown() {
        viewModelScope.launch {
            var s = _state.value.secondsLeft
            // Visual 60s hint; the code stays valid while this screen waits.
            while (s > 0 && _state.value.peerConnectedChatId == null) {
                delay(1000); s--
                _state.value = _state.value.copy(secondsLeft = s)
            }
        }
    }
}

/**
 * Connect to device: enter the peer's onion (or scan QR) + the 8-digit code + my
 * display name → dial the onion and present the code in the handshake.
 */
@HiltViewModel
class JoinChatViewModel @Inject constructor(
    private val joinChat: JoinChatUseCase,
) : ViewModel() {
    enum class Phase { ENTRY, CONNECTING, ERROR }
    data class State(
        val onion: String = "",
        val code: String = "",
        val myName: String = "",
        val phase: Phase = Phase.ENTRY,
        val foundChatIdHex: String? = null,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    val canConnect: Boolean
        get() = _state.value.let { s ->
            s.phase == Phase.ENTRY && s.onion.trim().endsWith(".onion") &&
                s.code.length == 8 && s.code.all { it.isDigit() } && s.myName.isNotBlank()
        }

    fun setOnion(v: String) { _state.value = _state.value.copy(onion = v, phase = Phase.ENTRY) }
    fun setCode(v: String) { _state.value = _state.value.copy(code = v.filter { it.isDigit() }.take(8), phase = Phase.ENTRY) }
    fun setMyName(v: String) { _state.value = _state.value.copy(myName = v, phase = Phase.ENTRY) }

    fun connect() {
        if (!canConnect) return
        val s = _state.value
        _state.value = s.copy(phase = Phase.CONNECTING)
        viewModelScope.launch {
            when (val r = joinChat(s.onion.trim(), s.code, s.myName.trim())) {
                is VoidResult.Ok -> when (val jr = r.value) {
                    is JoinResult.Found -> _state.value = _state.value.copy(phase = Phase.ENTRY, foundChatIdHex = jr.chatId.toHex())
                    else -> _state.value = _state.value.copy(phase = Phase.ERROR)
                }
                is VoidResult.Err -> _state.value = _state.value.copy(phase = Phase.ERROR)
            }
        }
    }

    fun reset() { _state.value = State() }
}
