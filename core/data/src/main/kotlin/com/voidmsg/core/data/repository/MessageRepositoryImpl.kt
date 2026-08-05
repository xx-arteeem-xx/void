package com.voidmsg.core.data.repository

import com.voidmsg.core.common.DispatcherProvider
import com.voidmsg.core.common.SecureMemory
import com.voidmsg.core.common.VoidConstants
import com.voidmsg.core.common.VoidError
import com.voidmsg.core.common.VoidResult
import com.voidmsg.core.crypto.CryptoEngine
import com.voidmsg.core.data.crypto.FieldCrypto
import com.voidmsg.core.database.dao.ChatDao
import com.voidmsg.core.database.dao.MessageDao
import com.voidmsg.core.database.entity.MessageEntity
import com.voidmsg.core.domain.model.DecryptedText
import com.voidmsg.core.domain.model.DeliveryStatus
import com.voidmsg.core.domain.model.EncryptedMessageModel
import com.voidmsg.core.domain.model.MessageDirection
import com.voidmsg.core.domain.repository.MessageRepository
import com.voidmsg.core.network.ConnectionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.nio.CharBuffer
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Message repository (architecture 04 §4.4/4.5). Content is stored app-layer
 * encrypted (enc_content) and surfaced to the UI as hex; decryption is on request
 * and returns a [DecryptedText] (CharArray) the caller wipes.
 */
@Singleton
class MessageRepositoryImpl @Inject constructor(
    private val messageDao: MessageDao,
    private val chatDao: ChatDao,
    private val fieldCrypto: FieldCrypto,
    private val crypto: CryptoEngine,
    private val connectionManager: ConnectionManager,
    private val dispatchers: DispatcherProvider,
) : MessageRepository {

    // Outlives a single send call so the ACK timeout still fires.
    private val ackScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun getMessagesFlow(chatId: ByteArray): Flow<List<EncryptedMessageModel>> =
        messageDao.getAllFlow(chatId).map { list -> list.map { it.toModel() } }

    private fun MessageEntity.toModel() = EncryptedMessageModel(
        id = id,
        chatId = chat_id,
        direction = MessageDirection.fromCode(direction),
        encryptedHex = enc_content.toHex(),
        timestamp = timestamp,
        deliveryStatus = DeliveryStatus.fromCode(delivery_status),
    )

    override suspend fun sendMessage(chatId: ByteArray, plaintext: CharArray): VoidResult<ByteArray> {
        val bytes = plaintext.toUtf8()
        return try {
            val encContent = fieldCrypto.encrypt(bytes)
                ?: return VoidResult.Err(VoidError.AuthError(VoidError.AuthError.Type.Locked))
            val messageId = crypto.generateUUID()
            val now = System.currentTimeMillis()
            // Send over the live Tor connection (transport AEAD-encrypts with K_send).
            // Returns the packet_id for ACK matching, or null if offline → stays PENDING.
            val packetId = withContext(dispatchers.io) { connectionManager.send(chatId, bytes) }
            // packetId != null → sent on the live socket, awaiting MESSAGE_ACK (PENDING);
            // null → could not put on the wire → FAILED right away.
            val status = if (packetId != null) DeliveryStatus.PENDING.code else DeliveryStatus.FAILED.code
            withContext(dispatchers.io) {
                messageDao.insert(
                    MessageEntity(
                        id = messageId,
                        chat_id = chatId,
                        direction = MessageDirection.OUT.code,
                        enc_content = encContent,
                        timestamp = now,
                        delivery_status = status,
                        packet_id = packetId,
                    ),
                )
                chatDao.updateLastMessageAt(chatId, now)
            }
            // No ACK within the timeout → mark FAILED (✗). A late ACK still wins (IfPending).
            if (packetId != null) {
                ackScope.launch {
                    delay(VoidConstants.ACK_TIMEOUT_MS)
                    messageDao.updateStatusIfPending(packetId, DeliveryStatus.FAILED.code)
                }
            }
            VoidResult.Ok(messageId)
        } catch (e: Exception) {
            VoidResult.Err(VoidError.CryptoError(VoidError.CryptoError.Type.EncryptFailure, e))
        } finally {
            SecureMemory.wipe(bytes)
            SecureMemory.wipe(plaintext)
        }
    }

    override suspend fun decryptMessage(messageId: ByteArray): VoidResult<DecryptedText> {
        val entity = withContext(dispatchers.io) { messageDao.getById(messageId) }
            ?: return VoidResult.Err(VoidError.DbError(VoidError.DbError.Type.NotFound))
        val plain = withContext(dispatchers.default) { fieldCrypto.decrypt(entity.enc_content) }
            ?: return VoidResult.Err(VoidError.AuthError(VoidError.AuthError.Type.Locked))
        val chars = bytesToChars(plain)
        SecureMemory.wipe(plain)
        return VoidResult.Ok(DecryptedText(chars))
    }

    private fun CharArray.toUtf8(): ByteArray {
        val bb = Charsets.UTF_8.encode(CharBuffer.wrap(this))
        val out = ByteArray(bb.remaining())
        bb.get(out)
        return out
    }

    private fun bytesToChars(bytes: ByteArray): CharArray {
        val cb = Charsets.UTF_8.decode(java.nio.ByteBuffer.wrap(bytes))
        val out = CharArray(cb.remaining())
        cb.get(out)
        return out
    }
}
