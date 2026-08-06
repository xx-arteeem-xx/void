package com.voidmsg.core.domain.repository

import com.voidmsg.core.common.VoidResult
import com.voidmsg.core.domain.model.ChatCreation
import com.voidmsg.core.domain.model.ChatSummary
import com.voidmsg.core.domain.model.ConnectionState
import com.voidmsg.core.domain.model.DecryptedText
import com.voidmsg.core.domain.model.DeviceIdentity
import com.voidmsg.core.domain.model.EncryptedMessageModel
import com.voidmsg.core.domain.model.JoinResult
import com.voidmsg.core.domain.model.LockTimeout
import com.voidmsg.core.domain.model.NetworkState
import com.voidmsg.core.domain.model.TorState
import kotlinx.coroutines.flow.Flow

/**
 * Session / identity / lock lifecycle. The **encryption boundary** and all master
 * key crypto live in the implementation (core:data); use cases stay pure. The PIN
 * attempt counter is persistent (device_config), read/written here (03 §3.3).
 */
interface SessionRepository {
    suspend fun isSetupComplete(): Boolean

    /** Generate a fresh master key + identity (setup step 1). Not yet PIN-protected. */
    suspend fun generateIdentityAndMasterKey(): VoidResult<Unit>

    /** Protect the in-progress master key with a PIN (Argon2id KEK) and persist. */
    suspend fun setupPin(pin: CharArray): VoidResult<Unit>

    /**
     * Derive KEK from [pin] (Argon2id), verify pin_verifier, and on success decrypt
     * the master key into the MasterKeyHolder. Returns true iff the PIN was correct.
     * Does NOT manage the attempt counter — that is the use case's FSM.
     */
    suspend fun verifyPinAndLoadKey(pin: CharArray): VoidResult<Boolean>

    /** Re-encrypt the master key under a new PIN (master key itself unchanged). */
    suspend fun changePin(oldPin: CharArray, newPin: CharArray): VoidResult<Unit>

    suspend fun getFailedAttempts(): Int
    /** Increment and persist; returns the new count. */
    suspend fun incrementFailedAttempts(): Int
    suspend fun resetFailedAttempts()

    suspend fun getLockTimeout(): LockTimeout
    suspend fun setLockTimeout(timeout: LockTimeout): VoidResult<Unit>

    /** Wipe the master key (Arrays.fill) — lock / timeout (03 §3.2, 07 §7.1). */
    fun lock()
    fun isUnlocked(): Boolean

    suspend fun getDeviceIdentity(): VoidResult<DeviceIdentity>
}

interface ChatRepository {
    fun getChatListFlow(): Flow<List<ChatSummary>>
    suspend fun createChat(chatName: String, myDisplayName: String): VoidResult<ChatCreation>
    suspend fun joinChat(peerOnion: String, code: String, myDisplayName: String): VoidResult<JoinResult>
    suspend fun deleteChat(chatId: ByteArray): VoidResult<Unit>
    suspend fun getChatSummary(chatId: ByteArray): VoidResult<ChatSummary>
    suspend fun markChatRead(chatId: ByteArray)
}

interface MessageRepository {
    fun getMessagesFlow(chatId: ByteArray): Flow<List<EncryptedMessageModel>>

    /** Encrypt + persist as PENDING and attempt send. Returns the message id. */
    suspend fun sendMessage(chatId: ByteArray, plaintext: CharArray): VoidResult<ByteArray>

    /** Decrypt one message on request (03 §3.6). Caller wipes the result. */
    suspend fun decryptMessage(messageId: ByteArray): VoidResult<DecryptedText>
}

interface ConnectionRepository {
    fun observeConnectionState(chatId: ByteArray): Flow<ConnectionState>
    suspend fun connect(chatId: ByteArray): VoidResult<Unit>
    suspend fun disconnect(chatId: ByteArray): VoidResult<Unit>
}

interface TorRepository {
    fun observeTorState(): Flow<TorState>
    suspend fun restart(): VoidResult<Unit>
    fun getOnionAddress(): String?
}

interface NetworkRepository {
    fun observeNetwork(): Flow<NetworkState>
}

/** Static-ish app settings surfaced on the settings screen (donate addresses). */
interface SettingsRepository {
    fun getOnionAddress(): String?
    fun getDonateMonero(): String
    fun getDonateBitcoin(): String
}
