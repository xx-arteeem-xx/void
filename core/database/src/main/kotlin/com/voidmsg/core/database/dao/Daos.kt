package com.voidmsg.core.database.dao

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.voidmsg.core.database.entity.ChatEntity
import com.voidmsg.core.database.entity.ChatPeerEntity
import com.voidmsg.core.database.entity.DeviceConfigEntity
import com.voidmsg.core.database.entity.MessageEntity
import com.voidmsg.core.database.entity.PendingCommandEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface DeviceConfigDao {
    @Query("SELECT * FROM device_config WHERE id = 0")
    suspend fun get(): DeviceConfigEntity?

    @Query("SELECT EXISTS(SELECT 1 FROM device_config WHERE id = 0)")
    suspend fun exists(): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: DeviceConfigEntity)

    @Query("UPDATE device_config SET failed_attempts = :count WHERE id = 0")
    suspend fun updateFailedAttempts(count: Int)

    @Query("SELECT failed_attempts FROM device_config WHERE id = 0")
    suspend fun getFailedAttempts(): Int?

    @Query("UPDATE device_config SET lock_timeout_sec = :sec WHERE id = 0")
    suspend fun updateLockTimeout(sec: Int)

    @Query("UPDATE device_config SET encrypted_master_key = :enc, argon2_salt = :salt, argon2_params = :params, pin_verifier = :verifier WHERE id = 0")
    suspend fun updatePinProtection(enc: ByteArray, salt: ByteArray, params: String, verifier: ByteArray)
}

@Dao
interface ChatDao {
    @Query("SELECT * FROM chats ORDER BY last_message_at DESC, created_at DESC")
    fun getAllFlow(): Flow<List<ChatEntity>>

    @Query("SELECT * FROM chats WHERE id = :chatId")
    suspend fun getById(chatId: ByteArray): ChatEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: ChatEntity)

    @Query("UPDATE chats SET last_message_at = :ts WHERE id = :chatId")
    suspend fun updateLastMessageAt(chatId: ByteArray, ts: Long)

    @Query("UPDATE chats SET enc_name = :encName WHERE id = :chatId")
    suspend fun updateName(chatId: ByteArray, encName: ByteArray)

    @Query("UPDATE chats SET unread_count = unread_count + 1 WHERE id = :chatId")
    suspend fun incrementUnread(chatId: ByteArray)

    @Query("UPDATE chats SET unread_count = 0 WHERE id = :chatId")
    suspend fun resetUnread(chatId: ByteArray)

    @Query("DELETE FROM chats WHERE id = :chatId")
    suspend fun deleteById(chatId: ByteArray)
}

@Dao
interface ChatPeerDao {
    @Query("SELECT * FROM chat_peers WHERE chat_id = :chatId")
    suspend fun getPeer(chatId: ByteArray): ChatPeerEntity?

    @Query("SELECT * FROM chat_peers WHERE peer_ed25519_pub = :peerEdPub LIMIT 1")
    suspend fun getByPeerEdPub(peerEdPub: ByteArray): ChatPeerEntity?

    /** Peers we can dial (joiner side stored the onion) — background auto-reconnect targets. */
    @Query("SELECT * FROM chat_peers WHERE peer_onion_address != ''")
    suspend fun getAllDialable(): List<ChatPeerEntity>

    @Query("UPDATE chat_peers SET peer_ed25519_pub = :peerEdPub WHERE chat_id = :chatId")
    suspend fun updatePeerEdPub(chatId: ByteArray, peerEdPub: ByteArray)

    @Query("UPDATE chat_peers SET enc_display_name = :encDisplayName WHERE chat_id = :chatId")
    suspend fun updateDisplayName(chatId: ByteArray, encDisplayName: ByteArray)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: ChatPeerEntity)

    @Query("DELETE FROM chat_peers WHERE chat_id = :chatId")
    suspend fun deleteForChat(chatId: ByteArray)
}

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE chat_id = :chatId ORDER BY timestamp DESC")
    fun pagingSource(chatId: ByteArray): PagingSource<Int, MessageEntity>

    @Query("SELECT * FROM messages WHERE chat_id = :chatId ORDER BY timestamp ASC")
    fun getAllFlow(chatId: ByteArray): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE id = :messageId")
    suspend fun getById(messageId: ByteArray): MessageEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: MessageEntity)

    @Query("UPDATE messages SET delivery_status = :status WHERE packet_id = :packetId")
    suspend fun updateStatusByPacketId(packetId: ByteArray, status: Int)

    /** Flip status only if still PENDING (0) — used by the ACK timeout so a late ACK wins. */
    @Query("UPDATE messages SET delivery_status = :status WHERE packet_id = :packetId AND delivery_status = 0")
    suspend fun updateStatusIfPending(packetId: ByteArray, status: Int)

    @Query("SELECT * FROM messages WHERE packet_id = :packetId LIMIT 1")
    suspend fun getByPacketId(packetId: ByteArray): MessageEntity?

    @Query("DELETE FROM messages WHERE chat_id = :chatId")
    suspend fun deleteForChat(chatId: ByteArray)
}

@Dao
interface PendingCommandDao {
    @Query("SELECT * FROM pending_commands WHERE chat_id = :chatId")
    suspend fun getForChat(chatId: ByteArray): List<PendingCommandEntity>

    @Insert
    suspend fun insert(entity: PendingCommandEntity)

    @Query("UPDATE pending_commands SET attempts = attempts + 1 WHERE id = :id")
    suspend fun incrementAttempts(id: Long)

    @Delete
    suspend fun delete(entity: PendingCommandEntity)

    @Query("DELETE FROM pending_commands WHERE chat_id = :chatId AND command_type != :keepType")
    suspend fun deleteForChatExcept(chatId: ByteArray, keepType: Int)
}
