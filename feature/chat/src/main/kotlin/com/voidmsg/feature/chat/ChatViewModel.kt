package com.voidmsg.feature.chat

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.voidmsg.core.common.VoidConstants
import com.voidmsg.core.common.VoidResult
import com.voidmsg.core.domain.model.ConnectionState
import com.voidmsg.core.domain.model.DecryptedText
import com.voidmsg.core.domain.model.EncryptedMessageModel
import com.voidmsg.core.domain.model.TorState
import com.voidmsg.core.domain.usecase.ConnectToPeerUseCase
import com.voidmsg.core.domain.usecase.DecryptMessageUseCase
import com.voidmsg.core.domain.usecase.GetChatSummaryUseCase
import com.voidmsg.core.domain.usecase.GetMessagesUseCase
import com.voidmsg.core.domain.usecase.GetTorStatusUseCase
import com.voidmsg.core.domain.usecase.MarkChatReadUseCase
import com.voidmsg.core.domain.usecase.ObserveConnectionStateUseCase
import com.voidmsg.core.domain.usecase.SendMessageUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Chat screen VM (architecture 03 §3.4/3.6, 04 §4.4/4.5). Owns the per-message 30s
 * decrypt timer in [viewModelScope]. Tapping a message toggles decrypt ↔ re-encrypt.
 * Decrypted plaintext is a [DecryptedText] (CharArray) held only in the map and wiped
 * on expiry/re-encrypt; never persisted or logged.
 */
@HiltViewModel
class ChatViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    getMessages: GetMessagesUseCase,
    observeConnection: ObserveConnectionStateUseCase,
    getTorStatus: GetTorStatusUseCase,
    private val getChatSummary: GetChatSummaryUseCase,
    private val markChatRead: MarkChatReadUseCase,
    private val sendMessage: SendMessageUseCase,
    private val decryptMessage: DecryptMessageUseCase,
    private val connectToPeer: ConnectToPeerUseCase,
) : ViewModel() {

    private val chatIdHex: String = savedStateHandle["chatId"] ?: ""
    private val chatId: ByteArray = chatIdHex.hexToBytes()

    class Decrypted(val text: DecryptedText, val secondsLeft: Int)

    data class MsgView(val model: EncryptedMessageModel, val plaintext: String?, val secondsLeft: Int?)
    data class State(
        val messages: List<MsgView> = emptyList(),
        val connection: ConnectionState = ConnectionState.DISCONNECTED,
        val torFailed: Boolean = false,
        val input: String = "",
        val peerName: String = "",
        val chatName: String = "",
    ) {
        val reconnecting: Boolean get() = connection == ConnectionState.RECONNECTING || torFailed
        val online: Boolean get() = connection == ConnectionState.CONNECTED
    }

    private val _decrypted = MutableStateFlow<Map<String, Decrypted>>(emptyMap())
    private val _input = MutableStateFlow("")
    private val _torFailed = MutableStateFlow(false)
    private val _peer = MutableStateFlow(PeerInfo())
    private val jobs = mutableMapOf<String, Job>()

    @Volatile private var currentConnection = ConnectionState.DISCONNECTED

    private data class PeerInfo(val name: String = "", val chatName: String = "")

    val state: StateFlow<State> = combine(
        getMessages(chatId),
        observeConnection(chatId),
        _decrypted,
        _input,
        _torFailed,
    ) { msgs, conn, dec, input, torFailed ->
        currentConnection = conn
        State(
            messages = msgs.map { m ->
                val d = dec[m.id.toHex()]
                MsgView(m, d?.let { String(it.text.chars) }, d?.secondsLeft)
            },
            connection = conn,
            torFailed = torFailed,
            input = input,
        )
    }.combine(_peer) { s, peer -> s.copy(peerName = peer.name, chatName = peer.chatName) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), State())

    init {
        viewModelScope.launch { connectToPeer(chatId) }
        viewModelScope.launch { getTorStatus().collect { _torFailed.value = it is TorState.Failed } }
        // Clear the unread badge on open, and keep it cleared while the chat stays open.
        viewModelScope.launch { getMessages(chatId).collect { markChatRead(chatId) } }
        loadPeer()
        // peer name / chat name can change after the join ACK — refresh on connect.
        viewModelScope.launch {
            observeConnection(chatId).collect { if (it == ConnectionState.CONNECTED) loadPeer() }
        }
    }

    private fun loadPeer() {
        viewModelScope.launch {
            (getChatSummary(chatId) as? VoidResult.Ok)?.value?.let {
                _peer.value = PeerInfo(it.peerDisplayName, it.name)
            }
        }
    }

    fun setInput(v: String) { _input.value = v }

    fun send() {
        val text = _input.value
        if (text.isBlank() || text.length > VoidConstants.MAX_MESSAGE_LEN) return
        if (currentConnection != ConnectionState.CONNECTED) return // peer offline → cannot send
        _input.value = ""
        viewModelScope.launch { sendMessage(chatId, text.toCharArray()) }
    }

    /** Toggle: encrypted → decrypt; decrypted → re-encrypt immediately. */
    fun toggle(messageIdHex: String) {
        if (_decrypted.value.containsKey(messageIdHex)) reencrypt(messageIdHex) else decrypt(messageIdHex)
    }

    private fun decrypt(messageIdHex: String) {
        viewModelScope.launch {
            when (val r = decryptMessage(messageIdHex.hexToBytes())) {
                is VoidResult.Ok -> startTimer(messageIdHex, r.value)
                is VoidResult.Err -> Unit // locked / failure → stays encrypted
            }
        }
    }

    private fun reencrypt(idHex: String) {
        jobs.remove(idHex)?.cancel()
        expire(idHex)
    }

    private fun startTimer(idHex: String, dt: DecryptedText) {
        val total = (VoidConstants.DECRYPT_TIMEOUT_MS / 1000).toInt()
        _decrypted.update { it + (idHex to Decrypted(dt, total)) }
        jobs[idHex]?.cancel()
        jobs[idHex] = viewModelScope.launch {
            var s = total
            while (s > 0) {
                delay(1000); s--
                _decrypted.update { m -> m[idHex]?.let { m + (idHex to Decrypted(it.text, s)) } ?: m }
            }
            expire(idHex)
        }
    }

    private fun expire(idHex: String) {
        _decrypted.update { m ->
            m[idHex]?.text?.close() // wipe CharArray
            m - idHex
        }
        jobs.remove(idHex)
    }

    override fun onCleared() {
        jobs.values.forEach { it.cancel() }
        _decrypted.value.values.forEach { it.text.close() }
    }
}
