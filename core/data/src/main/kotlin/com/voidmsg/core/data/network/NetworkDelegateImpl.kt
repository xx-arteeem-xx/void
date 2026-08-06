package com.voidmsg.core.data.network

import com.voidmsg.core.common.DispatcherProvider
import com.voidmsg.core.crypto.CryptoEngine
import com.voidmsg.core.data.crypto.FieldCrypto
import com.voidmsg.core.database.dao.ChatDao
import com.voidmsg.core.database.dao.ChatPeerDao
import com.voidmsg.core.database.dao.DeviceConfigDao
import com.voidmsg.core.database.dao.MessageDao
import com.voidmsg.core.database.entity.ChatEntity
import com.voidmsg.core.database.entity.ChatPeerEntity
import com.voidmsg.core.database.entity.MessageEntity
import com.voidmsg.core.domain.model.DeliveryStatus
import com.voidmsg.core.domain.model.MessageDirection
import com.voidmsg.core.keystore.KeystoreManager
import com.voidmsg.core.network.ConnectionStatus
import com.voidmsg.core.network.NetworkDelegate
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Data-layer implementation of the transport bridge (architecture 04 §4.5). Supplies
 * the device identity for the handshake, resolves inbound peers to chats (TOFU),
 * and persists incoming messages / ACKs behind the app-layer field encryption.
 */
@Singleton
class NetworkDelegateImpl @Inject constructor(
    private val deviceConfigDao: DeviceConfigDao,
    private val keystore: KeystoreManager,
    private val chatDao: ChatDao,
    private val chatPeerDao: ChatPeerDao,
    private val messageDao: MessageDao,
    private val fieldCrypto: FieldCrypto,
    private val crypto: CryptoEngine,
    private val codeRegistry: CodeRegistry,
    private val dispatchers: DispatcherProvider,
) : NetworkDelegate {

    @Volatile private var cachedIdentity: NetworkDelegate.Identity? = null

    override fun identity(): NetworkDelegate.Identity? {
        cachedIdentity?.let { return it }
        return runBlocking(dispatchers.io) {
            val cfg = deviceConfigDao.get() ?: return@runBlocking null
            val priv = runCatching { keystore.unwrapIdentityKey(cfg.wrapped_identity_priv) }.getOrNull()
                ?: return@runBlocking null
            NetworkDelegate.Identity(
                edPub = cfg.ed25519_pub,
                edPriv = priv,
                deviceId = cfg.ed25519_pub.copyOf(16),
            ).also { cachedIdentity = it }
        }
    }

    override suspend fun acceptInboundJoin(
        peerEdPub: ByteArray,
        code: String,
        peerDisplayName: String,
    ): NetworkDelegate.InboundJoin? = withContext(dispatchers.io) {
        // 1) Fresh join: validate the 8-digit code (60s TTL, one-time).
        codeRegistry.consume(code)?.let { entry ->
            val encDisplay = fieldCrypto.encrypt(peerDisplayName.ifBlank { "peer" }.toByteArray()) ?: ByteArray(0)
            chatPeerDao.insert(
                ChatPeerEntity(
                    chat_id = entry.chatId,
                    peer_onion_address = "",
                    peer_ed25519_pub = peerEdPub,
                    enc_display_name = encDisplay,
                    created_at = System.currentTimeMillis(),
                ),
            )
            return@withContext NetworkDelegate.InboundJoin(entry.chatId, entry.myDisplayName, entry.chatName)
        }
        // 2) Reconnect: no valid code, but this peer is already pinned → resume its chat.
        val existing = chatPeerDao.getByPeerEdPub(peerEdPub) ?: return@withContext null // else drop
        NetworkDelegate.InboundJoin(existing.chat_id, myDisplayName = "", chatName = "")
    }

    override suspend fun onOutboundJoinAck(
        chatId: ByteArray,
        peerEdPub: ByteArray,
        peerDisplayName: String,
        chatName: String,
    ) = withContext(dispatchers.io) {
        // joiner side: pin the creator's identity, record its display name + the chat
        // name the creator chose (so both sides see the same chat title).
        chatPeerDao.updatePeerEdPub(chatId, peerEdPub)
        if (peerDisplayName.isNotBlank()) {
            fieldCrypto.encrypt(peerDisplayName.toByteArray())?.let { chatPeerDao.updateDisplayName(chatId, it) }
        }
        if (chatName.isNotBlank()) {
            fieldCrypto.encrypt(chatName.toByteArray())?.let { chatDao.updateName(chatId, it) }
        }
    }

    override suspend fun pinnedPeerEdPub(chatId: ByteArray): ByteArray? = withContext(dispatchers.io) {
        chatPeerDao.getPeer(chatId)?.peer_ed25519_pub?.takeIf { it.isNotEmpty() }
    }

    override suspend fun onMessage(chatId: ByteArray, content: ByteArray) = withContext(dispatchers.io) {
        val enc = fieldCrypto.encrypt(content) ?: return@withContext
        val now = System.currentTimeMillis()
        messageDao.insert(
            MessageEntity(
                id = crypto.generateUUID(),
                chat_id = chatId,
                direction = MessageDirection.IN.code,
                enc_content = enc,
                timestamp = now,
                delivery_status = DeliveryStatus.DELIVERED.code,
                packet_id = null,
            ),
        )
        chatDao.updateLastMessageAt(chatId, now)
        chatDao.incrementUnread(chatId) // badge; reset when the chat is opened
    }

    override suspend fun onMessageAck(packetId: ByteArray) = withContext(dispatchers.io) {
        messageDao.updateStatusByPacketId(packetId, DeliveryStatus.DELIVERED.code)
    }

    override fun onStatus(chatId: ByteArray, status: ConnectionStatus) {
        // ConnectionRepositoryImpl observes ConnectionManager's StateFlow directly.
    }

    /** Chats we can dial for background auto-reconnect: (chatId, peer onion). Joiner side only. */
    suspend fun reconnectTargets(): List<Pair<ByteArray, String>> = withContext(dispatchers.io) {
        chatPeerDao.getAllDialable().map { it.chat_id to it.peer_onion_address }
    }

    /** Called on lock so a re-login re-reads identity (and never serves a stale key). */
    fun clearCache() { cachedIdentity = null }
}
