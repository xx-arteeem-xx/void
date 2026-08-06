package com.voidmsg.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Schema — architecture 05 (SQLCipher). Table/column names are canonical. App-layer
 * encrypted blobs (`enc_*`) are stored as-is here; the field-level crypto boundary
 * is in core:data, not here. Queryable fields (timestamp/status/onion/ed25519_pub)
 * stay plaintext so ORDER BY / WHERE work.
 */

@Entity(tableName = "device_config")
data class DeviceConfigEntity(
    @PrimaryKey val id: Int = 0, // singleton row, CHECK(id=0)
    val onion_address: String,
    val ed25519_pub: ByteArray,
    val wrapped_identity_priv: ByteArray,
    val encrypted_master_key: ByteArray,
    val argon2_salt: ByteArray,
    val argon2_params: String,
    val pin_verifier: ByteArray,
    val failed_attempts: Int = 0,
    val lock_timeout_sec: Int = 30,
    val created_at: Long,
)

@Entity(
    tableName = "chats",
    indices = [Index("last_message_at")],
)
data class ChatEntity(
    @PrimaryKey val id: ByteArray, // UUID 16B
    val enc_name: ByteArray,
    val enc_chat_key: ByteArray,
    val created_at: Long,
    val last_message_at: Long? = null,
    val unread_count: Int = 0, // incoming messages not yet seen (badge on the chat list)
)

@Entity(
    tableName = "chat_peers",
    foreignKeys = [
        ForeignKey(
            entity = ChatEntity::class,
            parentColumns = ["id"],
            childColumns = ["chat_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class ChatPeerEntity(
    @PrimaryKey val chat_id: ByteArray,
    val peer_onion_address: String,
    val peer_ed25519_pub: ByteArray,
    val enc_display_name: ByteArray,
    val created_at: Long,
)

@Entity(
    tableName = "messages",
    foreignKeys = [
        ForeignKey(
            entity = ChatEntity::class,
            parentColumns = ["id"],
            childColumns = ["chat_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["chat_id", "timestamp"]),
        Index("packet_id"),
    ],
)
data class MessageEntity(
    @PrimaryKey val id: ByteArray,
    val chat_id: ByteArray,
    val direction: Int, // 0=IN, 1=OUT
    val enc_content: ByteArray,
    val timestamp: Long, // plaintext — ORDER BY
    val delivery_status: Int, // 0=PENDING,1=DELIVERED,2=FAILED
    val packet_id: ByteArray?,
)

@Entity(
    tableName = "pending_commands",
    indices = [Index("chat_id")],
)
data class PendingCommandEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val chat_id: ByteArray, // NO FK — survives chat deletion (CHAT_DELETE must deliver)
    val command_type: Int, // 0x22 = CHAT_DELETE
    val payload: ByteArray?,
    val created_at: Long,
    val attempts: Int = 0,
)
