package com.voidmsg.feature.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.voidmsg.core.common.SecureMemory
import com.voidmsg.core.common.VoidResult
import com.voidmsg.core.domain.usecase.GenerateMasterKeyUseCase
import com.voidmsg.core.domain.usecase.SetupPinUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.random.Random

/** Screen 02 — key generation with the /dev/urandom-style hex animation. */
@HiltViewModel
class KeyGenViewModel @Inject constructor(
    private val generateMasterKey: GenerateMasterKeyUseCase,
) : ViewModel() {

    data class State(val rows: List<String> = randomRows(), val complete: Boolean = false, val error: String? = null)

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    fun start() {
        if (_state.value.complete) return
        viewModelScope.launch {
            // simulate entropy gathering: randomize rows for ~1.5s at 50ms
            repeat(30) {
                _state.value = _state.value.copy(rows = randomRows())
                delay(50)
            }
            when (val r = generateMasterKey()) {
                is VoidResult.Ok -> _state.value = _state.value.copy(rows = randomRows(), complete = true)
                is VoidResult.Err -> _state.value = _state.value.copy(error = "// entropy failure")
            }
        }
    }

    companion object {
        private fun randomRows(): List<String> = List(6) {
            (0 until 8).joinToString(" ") { "%02x%02x".format(Random.nextInt(256), Random.nextInt(256)) }
        }
    }
}

/** Screen 03 — PIN setup: ENTRY → CONFIRM, mismatch → error + reset. */
@HiltViewModel
class PinSetupViewModel @Inject constructor(
    private val setupPin: SetupPinUseCase,
) : ViewModel() {

    enum class Phase { ENTRY, CONFIRM }
    data class State(
        val phase: Phase = Phase.ENTRY,
        val count: Int = 0,
        val error: Boolean = false,
        val success: Boolean = false,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private var first: CharArray? = null
    private val buffer = StringBuilder()

    fun onDigit(d: Int) {
        val s = _state.value
        if (s.success || buffer.length >= 4) return
        buffer.append(d)
        _state.value = s.copy(count = buffer.length, error = false)
        if (buffer.length == 4) onFourEntered()
    }

    fun onBackspace() {
        if (buffer.isNotEmpty()) buffer.deleteCharAt(buffer.length - 1)
        _state.value = _state.value.copy(count = buffer.length, error = false)
    }

    private fun onFourEntered() {
        when (_state.value.phase) {
            Phase.ENTRY -> {
                first = buffer.toString().toCharArray()
                buffer.clear()
                _state.value = _state.value.copy(phase = Phase.CONFIRM, count = 0)
            }
            Phase.CONFIRM -> {
                val confirm = buffer.toString().toCharArray()
                val same = first?.let { it.contentEquals(confirm) } ?: false
                buffer.clear()
                if (same) {
                    viewModelScope.launch {
                        val pin = first!!.copyOf()
                        when (setupPin(pin)) {
                            is VoidResult.Ok -> _state.value = _state.value.copy(success = true, count = 0)
                            is VoidResult.Err -> resetToEntry()
                        }
                        clearFirst()
                    }
                } else {
                    SecureMemory.wipe(confirm)
                    clearFirst()
                    _state.value = State(phase = Phase.ENTRY, count = 0, error = true)
                }
            }
        }
    }

    private fun resetToEntry() {
        clearFirst()
        _state.value = State(phase = Phase.ENTRY, count = 0, error = true)
    }

    private fun clearFirst() {
        first?.let { SecureMemory.wipe(it) }
        first = null
    }

    override fun onCleared() {
        clearFirst()
    }
}
