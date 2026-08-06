package com.voidmsg.core.domain.usecase

import com.voidmsg.core.common.VoidResult
import com.voidmsg.core.domain.model.ChatCreation
import com.voidmsg.core.domain.model.ChatSummary
import com.voidmsg.core.domain.model.JoinResult
import com.voidmsg.core.domain.repository.ChatRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

/** Create a 1:1 chat: generates chat_id + K_sym, announces code in Tor DHT (04 §4.3). */
class CreateChatUseCase @Inject constructor(
    private val chats: ChatRepository,
) {
    suspend operator fun invoke(chatName: String, myDisplayName: String): VoidResult<ChatCreation> =
        chats.createChat(chatName, myDisplayName)
}

/** Join a chat: connect to the peer's onion, present the 8-digit code + my name (03 §3.5b). */
class JoinChatUseCase @Inject constructor(
    private val chats: ChatRepository,
) {
    suspend operator fun invoke(peerOnion: String, code: String, myDisplayName: String): VoidResult<JoinResult> =
        chats.joinChat(peerOnion, code, myDisplayName)
}

/** Delete a chat: send/queue CHAT_DELETE, remove rows, VACUUM (04 §4.6). */
class DeleteChatUseCase @Inject constructor(
    private val chats: ChatRepository,
) {
    suspend operator fun invoke(chatId: ByteArray): VoidResult<Unit> = chats.deleteChat(chatId)
}

/** Reactive chat list with decrypted names + aggregated online status. */
class GetChatListUseCase @Inject constructor(
    private val chats: ChatRepository,
) {
    operator fun invoke(): Flow<List<ChatSummary>> = chats.getChatListFlow()
}

/** One chat's summary (name, peer name) — used by the chat screen header + labels. */
class GetChatSummaryUseCase @Inject constructor(
    private val chats: ChatRepository,
) {
    suspend operator fun invoke(chatId: ByteArray): com.voidmsg.core.common.VoidResult<ChatSummary> =
        chats.getChatSummary(chatId)
}

class MarkChatReadUseCase @Inject constructor(
    private val chats: ChatRepository,
) {
    suspend operator fun invoke(chatId: ByteArray) = chats.markChatRead(chatId)
}
