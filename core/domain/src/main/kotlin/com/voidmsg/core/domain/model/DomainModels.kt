package com.voidmsg.core.domain.model

import com.voidmsg.core.common.SecureMemory

/** Delivery status of an outgoing message (architecture 05, 04 §4.4). */
enum class DeliveryStatus(val code: Int) {
    PENDING(0), DELIVERED(1), FAILED(2);

    companion object {
        fun fromCode(c: Int): DeliveryStatus = entries.first { it.code == c }
    }
}

/** Message direction (architecture 05). */
enum class MessageDirection(val code: Int) {
    IN(0), OUT(1);

    companion object {
        fun fromCode(c: Int): MessageDirection = entries.first { it.code == c }
    }
}

/** Chat connection FSM state (architecture 03 §3.4). */
enum class ConnectionState {
    DISCONNECTED, CONNECTING, HANDSHAKING, CONNECTED, RECONNECTING, FAILED
}

/** Tor FSM state (architecture 03 §3.1). BOOTSTRAPPING carries progress + message. */
sealed class TorState {
    data object Stopped : TorState()
    data object Starting : TorState()
    data class Bootstrapping(val progress: Int, val message: String) : TorState()
    data object Connected : TorState()
    data class Failed(val reason: String) : TorState()
}

/** Live device connectivity for the header indicators. [internet] = any transport
 * (wifi or mobile) has internet; [vpn] = a VPN transport is active. */
data class NetworkState(val internet: Boolean = false, val vpn: Boolean = false)

/** Auto-lock timeout options (architecture 03 §3.2, TZ settings). */
enum class LockTimeout(val seconds: Int) {
    IMMEDIATE(0), SEC_30(30), MIN_1(60), MIN_5(300), MIN_15(900);

    companion object {
        fun fromSeconds(s: Int): LockTimeout = entries.firstOrNull { it.seconds == s } ?: SEC_30
    }
}

/** Result of a PIN unlock attempt (architecture 03 §3.3). */
sealed class UnlockResult {
    data object Success : UnlockResult()
    data class WrongPin(val attemptsLeft: Int) : UnlockResult()
    data class Cooldown(val remainingSeconds: Int) : UnlockResult()
    data object PermanentlyLocked : UnlockResult()
}

/** Chat list row (names decrypted in the repository, held only in memory). */
data class ChatSummary(
    val id: ByteArray,
    val name: String,
    val peerDisplayName: String,
    val peerOnion: String,
    val lastMessageAt: Long?,
    val connectionState: ConnectionState,
    val unreadCount: Int = 0,
)

/**
 * A message as surfaced to the UI: still encrypted. [encryptedHex] is shown by
 * default; decryption is a separate on-request use case (architecture 02, 03 §3.6).
 */
data class EncryptedMessageModel(
    val id: ByteArray,
    val chatId: ByteArray,
    val direction: MessageDirection,
    val encryptedHex: String,
    val timestamp: Long,
    val deliveryStatus: DeliveryStatus,
)

data class ChatCreation(val chatId: ByteArray, val code: String)

/** Result of joining by code (architecture 03 §3.5b). */
sealed class JoinResult {
    data class Found(val chatId: ByteArray, val chatName: String) : JoinResult()
    data object NotFound : JoinResult()
    data object NetworkError : JoinResult()
}

/**
 * Decrypted message text — a [CharArray], never [String] (architecture 07). Wiped
 * on [close]; the ViewModel closes it on the 30s timer expiry (03 §3.6).
 */
class DecryptedText(val chars: CharArray) : AutoCloseable {
    override fun close() = SecureMemory.wipe(chars)
}

/** This device's identity/addressing surfaced to the settings screen. */
data class DeviceIdentity(val onionAddress: String, val ed25519Pub: ByteArray)
