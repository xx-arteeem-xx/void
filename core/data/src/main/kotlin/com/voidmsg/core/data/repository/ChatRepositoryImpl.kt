package com.voidmsg.core.data.repository

import com.voidmsg.core.common.DispatcherProvider
import com.voidmsg.core.common.VoidError
import com.voidmsg.core.common.VoidResult
import com.voidmsg.core.crypto.CryptoEngine
import com.voidmsg.core.data.crypto.FieldCrypto
import com.voidmsg.core.database.dao.ChatDao
import com.voidmsg.core.database.dao.ChatPeerDao
import com.voidmsg.core.database.dao.MessageDao
import com.voidmsg.core.database.dao.PendingCommandDao
import com.voidmsg.core.database.entity.ChatEntity
import com.voidmsg.core.database.entity.PendingCommandEntity
import com.voidmsg.core.domain.model.ChatCreation
import com.voidmsg.core.domain.model.ChatSummary
import com.voidmsg.core.domain.model.ConnectionState
import com.voidmsg.core.domain.model.JoinResult
import com.voidmsg.core.domain.repository.ChatRepository
import com.voidmsg.core.network.ConnectionManager
import com.voidmsg.core.network.ConnectionStatus
import com.voidmsg.core.tor.TorManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Chat repository — the field-encryption boundary for chat names / K_sym / peer
 * display names (architecture 04 §4.3/4.6, 05). Names are decrypted only in memory
 * for the list. The DHT announce / handshake are device-side (INTEGRATION).
 */
@Singleton
class ChatRepositoryImpl @Inject constructor(
    private val chatDao: ChatDao,
    private val chatPeerDao: ChatPeerDao,
    private val messageDao: MessageDao,
    private val pendingCommandDao: PendingCommandDao,
    private val fieldCrypto: FieldCrypto,
    private val crypto: CryptoEngine,
    private val connectionManager: ConnectionManager,
    private val codeRegistry: com.voidmsg.core.data.network.CodeRegistry,
    private val torManager: TorManager,
    private val dispatchers: DispatcherProvider,
) : ChatRepository {

    private companion object {
        const val CMD_CHAT_DELETE = 0x22
    }

    override fun getChatListFlow(): Flow<List<ChatSummary>> =
        combine(chatDao.getAllFlow(), connectionManager.allStates) { chats, states ->
            chats.map { it.toSummary(states[it.id.toHex()]) }
        }

    private suspend fun ChatEntity.toSummary(status: ConnectionStatus?): ChatSummary {
        val peer = chatPeerDao.getPeer(id)
        val name = fieldCrypto.decrypt(enc_name)?.let { String(it, Charsets.UTF_8) } ?: ""
        val display = peer?.let { fieldCrypto.decrypt(it.enc_display_name)?.let { b -> String(b, Charsets.UTF_8) } } ?: ""
        return ChatSummary(
            id = id,
            name = name,
            peerDisplayName = display,
            peerOnion = peer?.peer_onion_address ?: "",
            lastMessageAt = last_message_at,
            connectionState = status?.toDomain() ?: ConnectionState.DISCONNECTED,
            unreadCount = unread_count,
        )
    }

    override suspend fun createChat(chatName: String, myDisplayName: String): VoidResult<ChatCreation> = try {
        val chatId = crypto.generateUUID()
        val kSym = crypto.generateSecureRandom(32)
        val encName = fieldCrypto.encrypt(chatName.toByteArray(Charsets.UTF_8))
            ?: return VoidResult.Err(VoidError.AuthError(VoidError.AuthError.Type.Locked))
        val encKey = fieldCrypto.encrypt(kSym)
            ?: return VoidResult.Err(VoidError.AuthError(VoidError.AuthError.Type.Locked))
        val now = System.currentTimeMillis()
        withContext(dispatchers.io) {
            chatDao.insert(
                ChatEntity(
                    id = chatId,
                    enc_name = encName,
                    enc_chat_key = encKey,
                    created_at = now,
                    last_message_at = now,
                ),
            )
        }
        // 8-digit code = one-time chat selector + pairing secret, valid 60s (TZ).
        val code = generateCode()
        codeRegistry.register(code, chatId, myDisplayName, chatName.trim())
        VoidResult.Ok(ChatCreation(chatId, code))
    } catch (e: Exception) {
        VoidResult.Err(VoidError.DbError(VoidError.DbError.Type.WriteFailed, e))
    }

    /**
     * Pairing (direct-onion + code): connect to the peer's [peerOnion], present the
     * 8-digit [code] + my display name in the handshake. The peer validates the code;
     * the handshake pins the peer's Ed25519 identity (TOFU).
     */
    override suspend fun joinChat(peerOnion: String, code: String, myDisplayName: String): VoidResult<JoinResult> {
        val onion = peerOnion.trim().lowercase()
        if (!onion.endsWith(".onion") || onion.length < 62) {
            return VoidResult.Err(VoidError.ValidationError(VoidError.ValidationError.Type.InvalidOnion))
        }
        if (code.length != 8 || !code.all { it.isDigit() }) {
            return VoidResult.Err(VoidError.ValidationError(VoidError.ValidationError.Type.InvalidCode))
        }
        return try {
            val chatId = crypto.generateUUID()
            val now = System.currentTimeMillis()
            val label = onion.take(8)
            val encName = fieldCrypto.encrypt(label.toByteArray())
                ?: return VoidResult.Err(VoidError.AuthError(VoidError.AuthError.Type.Locked))
            val encKey = fieldCrypto.encrypt(crypto.generateSecureRandom(32)) ?: ByteArray(0)
            val encDisplay = fieldCrypto.encrypt("peer".toByteArray()) ?: ByteArray(0) // peer name filled by ACK
            withContext(dispatchers.io) {
                chatDao.insert(ChatEntity(chatId, encName, encKey, now, now))
                chatPeerDao.insert(
                    com.voidmsg.core.database.entity.ChatPeerEntity(
                        chat_id = chatId,
                        peer_onion_address = onion,
                        peer_ed25519_pub = ByteArray(0), // pinned after handshake (TOFU)
                        enc_display_name = encDisplay,
                        created_at = now,
                    ),
                )
            }
            val ok = connectionManager.connect(chatId, onion, code, myDisplayName)
            if (ok) VoidResult.Ok(JoinResult.Found(chatId, label))
            else VoidResult.Ok(JoinResult.NotFound)
        } catch (e: Exception) {
            VoidResult.Err(VoidError.DbError(VoidError.DbError.Type.WriteFailed, e))
        }
    }

    override suspend fun deleteChat(chatId: ByteArray): VoidResult<Unit> = try {
        // Queue CHAT_DELETE for the peer (delivered on next connect, 04 §4.6).
        withContext(dispatchers.io) {
            pendingCommandDao.insert(
                PendingCommandEntity(
                    chat_id = chatId,
                    command_type = CMD_CHAT_DELETE,
                    payload = null,
                    created_at = System.currentTimeMillis(),
                ),
            )
            // children before parent (FK), then the chat row.
            messageDao.deleteForChat(chatId)
            chatPeerDao.deleteForChat(chatId)
            pendingCommandDao.deleteForChatExcept(chatId, CMD_CHAT_DELETE)
            chatDao.deleteById(chatId)
        }
        connectionManager.disconnect(chatId)
        // INTEGRATION: VACUUM after confirmed delete (05 §VACUUM).
        VoidResult.Ok(Unit)
    } catch (e: Exception) {
        VoidResult.Err(VoidError.DbError(VoidError.DbError.Type.WriteFailed, e))
    }

    override suspend fun getChatSummary(chatId: ByteArray): VoidResult<ChatSummary> {
        val chat = withContext(dispatchers.io) { chatDao.getById(chatId) }
            ?: return VoidResult.Err(VoidError.DbError(VoidError.DbError.Type.NotFound))
        return VoidResult.Ok(chat.toSummary(connectionManager.allStates.value[chatId.toHex()]))
    }

    override suspend fun markChatRead(chatId: ByteArray) = withContext(dispatchers.io) {
        chatDao.resetUnread(chatId)
    }

    /** 8-digit code from CSPRNG (architecture 04 §4.3). */
    private fun generateCode(): String {
        val bytes = crypto.generateSecureRandom(8)
        val sb = StringBuilder(8)
        for (b in bytes) sb.append((b.toInt() and 0xFF) % 10)
        return sb.toString()
    }
}
