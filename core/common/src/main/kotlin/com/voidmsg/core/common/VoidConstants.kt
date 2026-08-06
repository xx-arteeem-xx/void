package com.voidmsg.core.common

/**
 * Immutable protocol / timing constants shared across the whole app.
 * Values are canonical — sourced from architecture docs 03/05/06. Do not change
 * without updating the corresponding architecture document.
 */
object VoidConstants {
    // --- timings (ms) ---
    const val DECRYPT_TIMEOUT_MS = 30_000L
    const val CODE_EXPIRY_MS = 60_000L
    const val COOLDOWN_MS = 30_000L
    const val ACK_TIMEOUT_MS = 10_000L
    const val BOOTSTRAP_TIMEOUT_MS = 60_000L
    const val REPLAY_WINDOW_MS = 300_000L // ±5 min

    // --- liveness (keepalive + fast online/offline) ---
    const val HEARTBEAT_MS = 7_000L        // send a PING this often on a live connection
    const val HEARTBEAT_DEAD_MS = 15_000   // no frame received for this long → peer offline (socket read timeout)

    // --- PIN lockout ---
    const val MAX_WRONG_ATTEMPTS = 10
    const val COOLDOWN_TRIGGER_EVERY = 3

    // --- messages ---
    const val MAX_MESSAGE_LEN = 4000

    // --- protocol framing (06_packet_protocol.md) ---
    const val PADDING_BLOCK_SIZE = 256
    const val PROTOCOL_VERSION: Byte = 0x01
    const val PACKET_HEADER_SIZE = 54
    const val PACKET_MAC_SIZE = 16
    const val NONCE_SIZE = 12
    const val PACKET_ID_SIZE = 8
    const val UUID_SIZE = 16

    // --- header field offsets (54B header, big-endian) ---
    const val OFF_VERSION = 0
    const val OFF_TYPE = 1
    const val OFF_CHAT_ID = 2
    const val OFF_DEVICE_ID = 18
    const val OFF_PACKET_ID = 34
    const val OFF_TIMESTAMP = 42
    const val OFF_PAYLOAD_LEN = 50
}
