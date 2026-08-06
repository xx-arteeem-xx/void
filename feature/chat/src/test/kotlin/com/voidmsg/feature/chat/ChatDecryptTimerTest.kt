package com.voidmsg.feature.chat

import androidx.lifecycle.SavedStateHandle
import com.voidmsg.core.common.VoidResult
import com.voidmsg.core.domain.model.ConnectionState
import com.voidmsg.core.domain.model.DecryptedText
import com.voidmsg.core.domain.model.DeliveryStatus
import com.voidmsg.core.domain.model.EncryptedMessageModel
import com.voidmsg.core.domain.model.MessageDirection
import com.voidmsg.core.domain.model.TorState
import com.voidmsg.core.domain.repository.ConnectionRepository
import com.voidmsg.core.domain.repository.MessageRepository
import com.voidmsg.core.domain.repository.TorRepository
import com.voidmsg.core.domain.usecase.ConnectToPeerUseCase
import com.voidmsg.core.domain.usecase.DecryptMessageUseCase
import com.voidmsg.core.domain.usecase.GetMessagesUseCase
import com.voidmsg.core.domain.usecase.GetTorStatusUseCase
import com.voidmsg.core.domain.usecase.ObserveConnectionStateUseCase
import com.voidmsg.core.domain.usecase.SendMessageUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The acceptance-critical 30s decrypt timer (architecture 03 §3.6): a decrypted
 * message reverts to encrypted after DECRYPT_TIMEOUT and its plaintext is wiped.
 * Uses virtual time + hand-written fakes (no device, no mock lib).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatDecryptTimerTest {

    private val idHex = "00112233445566778899aabbccddeeff"

    private val message = EncryptedMessageModel(
        id = idHex.hexToBytes(),
        chatId = idHex.hexToBytes(),
        direction = MessageDirection.IN,
        encryptedHex = "deadbeef",
        timestamp = 1_000L,
        deliveryStatus = DeliveryStatus.DELIVERED,
    )

    private val messageRepo = object : MessageRepository {
        override fun getMessagesFlow(chatId: ByteArray): Flow<List<EncryptedMessageModel>> = flowOf(listOf(message))
        override suspend fun sendMessage(chatId: ByteArray, plaintext: CharArray): VoidResult<ByteArray> = VoidResult.Ok(ByteArray(16))
        override suspend fun decryptMessage(messageId: ByteArray): VoidResult<DecryptedText> = VoidResult.Ok(DecryptedText("hello".toCharArray()))
    }
    private val connRepo = object : ConnectionRepository {
        override fun observeConnectionState(chatId: ByteArray): Flow<ConnectionState> = flowOf(ConnectionState.CONNECTED)
        override suspend fun connect(chatId: ByteArray): VoidResult<Unit> = VoidResult.Ok(Unit)
        override suspend fun disconnect(chatId: ByteArray): VoidResult<Unit> = VoidResult.Ok(Unit)
    }
    private val torRepo = object : TorRepository {
        override fun observeTorState(): Flow<TorState> = flowOf(TorState.Connected)
        override suspend fun restart(): VoidResult<Unit> = VoidResult.Ok(Unit)
        override fun getOnionAddress(): String? = null
    }
    private val chatRepo = object : com.voidmsg.core.domain.repository.ChatRepository {
        override fun getChatListFlow() = flowOf(emptyList<com.voidmsg.core.domain.model.ChatSummary>())
        override suspend fun createChat(chatName: String, myDisplayName: String) =
            VoidResult.Err(com.voidmsg.core.common.VoidError.DbError(com.voidmsg.core.common.VoidError.DbError.Type.WriteFailed))
        override suspend fun joinChat(peerOnion: String, code: String, myDisplayName: String) =
            VoidResult.Err(com.voidmsg.core.common.VoidError.DbError(com.voidmsg.core.common.VoidError.DbError.Type.WriteFailed))
        override suspend fun deleteChat(chatId: ByteArray) = VoidResult.Ok(Unit)
        override suspend fun getChatSummary(chatId: ByteArray) = VoidResult.Ok(
            com.voidmsg.core.domain.model.ChatSummary(chatId, "chat", "peer", "", null, ConnectionState.CONNECTED),
        )
        override suspend fun markChatRead(chatId: ByteArray) {}
    }

    private fun buildVm() = ChatViewModel(
        savedStateHandle = SavedStateHandle(mapOf("chatId" to idHex)),
        getMessages = GetMessagesUseCase(messageRepo),
        observeConnection = ObserveConnectionStateUseCase(connRepo),
        getTorStatus = GetTorStatusUseCase(torRepo),
        getChatSummary = com.voidmsg.core.domain.usecase.GetChatSummaryUseCase(chatRepo),
        markChatRead = com.voidmsg.core.domain.usecase.MarkChatReadUseCase(chatRepo),
        sendMessage = SendMessageUseCase(messageRepo),
        decryptMessage = DecryptMessageUseCase(messageRepo),
        connectToPeer = ConnectToPeerUseCase(connRepo),
    )

    @BeforeTest fun setup() { Dispatchers.setMain(StandardTestDispatcher()) }
    @AfterTest fun teardown() { Dispatchers.resetMain() }

    @Test
    fun `decrypted message reverts to encrypted after 30s and wipes plaintext`() = runTest {
        val vm = buildVm()
        backgroundScope.launch { vm.state.collect { } } // drive the WhileSubscribed combine
        advanceUntilIdle()

        // default: encrypted (no plaintext)
        assertNull(vm.state.value.messages.first().plaintext)

        vm.toggle(idHex)
        runCurrent() // run the decrypt, but do NOT advance the 30s timer
        assertEquals("hello", vm.state.value.messages.first().plaintext, "plaintext visible after decrypt")
        assertEquals(30, vm.state.value.messages.first().secondsLeft)

        advanceTimeBy(31_000)
        runCurrent()
        assertNull(vm.state.value.messages.first().plaintext, "plaintext gone after 30s (re-encrypted)")
    }
}
