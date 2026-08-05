package com.voidmsg.core.protocol

import com.voidmsg.core.common.VoidConstants
import com.voidmsg.core.crypto.CryptoEngine
import com.voidmsg.core.crypto.Padding
import com.voidmsg.core.crypto.buildNonce
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

/**
 * Binary packet serialization/parsing (architecture 06 §6.1). Big-endian.
 * Wire layout: HEADER(54) ‖ PAYLOAD(payload_len) ‖ implicit Poly1305 TAG (inside
 * ciphertext). HEADER is AEAD associated data (authenticated, not encrypted).
 */
@Singleton
class PacketCodec @Inject constructor(
    private val crypto: CryptoEngine,
    private val secureRandom: SecureRandom,
) {
    private val H = VoidConstants.PACKET_HEADER_SIZE
    private val MAC = VoidConstants.PACKET_MAC_SIZE

    /**
     * Build a packet. [payload] is padded (256), encrypted with [sendKey], and the
     * final header (with correct payload_len) is used as AAD. The tag is part of
     * the returned ciphertext.
     */
    fun encodePacket(
        type: PacketType,
        chatId: ByteArray,
        deviceId: ByteArray,
        payload: ByteArray,
        sendKey: ByteArray,
        packetId: ByteArray = crypto.generateSecureRandom(VoidConstants.PACKET_ID_SIZE),
        timestampMs: Long = System.currentTimeMillis(),
    ): ByteArray {
        require(chatId.size == VoidConstants.UUID_SIZE) { "chatId must be 16 bytes" }
        require(deviceId.size == VoidConstants.UUID_SIZE) { "deviceId must be 16 bytes" }
        require(packetId.size == VoidConstants.PACKET_ID_SIZE) { "packetId must be 8 bytes" }

        val padded = Padding.pad(payload, secureRandom)
        val payloadLen = padded.size + MAC // ChaCha20-Poly1305 output = pt + tag
        val header = buildHeader(type, chatId, deviceId, packetId, timestampMs, payloadLen)
        val nonce = buildNonce(packetId, timestampMs)
        val ciphertext = crypto.encrypt(padded, sendKey, nonce, header)
        return header + ciphertext
    }

    /**
     * Parse and authenticate a packet. Order is strict (06 §6.5): format →
     * replay-window → packet_id membership → AEAD-verify → (add to cache) →
     * decrypt/unpad. Any failure is a silent drop (no oracle). The id enters
     * [seen] only after a successful verify.
     */
    fun decodePacket(
        raw: ByteArray,
        recvKey: ByteArray,
        seen: PacketIdCache,
        nowMs: Long = System.currentTimeMillis(),
    ): DecodeResult {
        // (1) format
        if (raw.size < H + MAC) return DecodeResult.MalformedPacket
        if (raw[VoidConstants.OFF_VERSION] != VoidConstants.PROTOCOL_VERSION) {
            return DecodeResult.MalformedPacket
        }
        val payloadLen = readInt(raw, VoidConstants.OFF_PAYLOAD_LEN)
        if (payloadLen < MAC || H + payloadLen != raw.size) return DecodeResult.MalformedPacket

        val type = PacketType.fromByte(raw[VoidConstants.OFF_TYPE]) ?: return DecodeResult.MalformedPacket
        val timestamp = readLong(raw, VoidConstants.OFF_TIMESTAMP)
        val packetId = raw.copyOfRange(VoidConstants.OFF_PACKET_ID, VoidConstants.OFF_PACKET_ID + 8)

        // (2) replay window (before any crypto)
        if (abs(nowMs - timestamp) > VoidConstants.REPLAY_WINDOW_MS) return DecodeResult.ReplayRejected
        // (3) packet_id membership (read-only; add happens post-verify)
        if (seen.contains(packetId)) return DecodeResult.ReplayRejected

        // (4) AEAD verify + decrypt
        val header = raw.copyOfRange(0, H)
        val ciphertext = raw.copyOfRange(H, raw.size)
        val nonce = buildNonce(packetId, timestamp)
        val padded = try {
            crypto.decrypt(ciphertext, recvKey, nonce, header)
        } catch (e: Exception) {
            return DecodeResult.AuthFailed // do NOT add to cache
        }

        // authenticated → record for dedup, then strip padding
        seen.add(packetId, timestamp)
        val content = Padding.unpad(padded) ?: return DecodeResult.MalformedPacket

        return DecodeResult.Ok(
            type = type,
            chatId = raw.copyOfRange(VoidConstants.OFF_CHAT_ID, VoidConstants.OFF_CHAT_ID + 16),
            deviceId = raw.copyOfRange(VoidConstants.OFF_DEVICE_ID, VoidConstants.OFF_DEVICE_ID + 16),
            packetId = packetId,
            timestamp = timestamp,
            content = content,
        )
    }

    private fun buildHeader(
        type: PacketType, chatId: ByteArray, deviceId: ByteArray,
        packetId: ByteArray, timestamp: Long, payloadLen: Int,
    ): ByteArray {
        val h = ByteArray(H)
        h[VoidConstants.OFF_VERSION] = VoidConstants.PROTOCOL_VERSION
        h[VoidConstants.OFF_TYPE] = type.code
        System.arraycopy(chatId, 0, h, VoidConstants.OFF_CHAT_ID, 16)
        System.arraycopy(deviceId, 0, h, VoidConstants.OFF_DEVICE_ID, 16)
        System.arraycopy(packetId, 0, h, VoidConstants.OFF_PACKET_ID, 8)
        writeLong(h, VoidConstants.OFF_TIMESTAMP, timestamp)
        writeInt(h, VoidConstants.OFF_PAYLOAD_LEN, payloadLen)
        return h
    }

    private fun writeInt(b: ByteArray, off: Int, v: Int) {
        b[off] = (v ushr 24).toByte()
        b[off + 1] = (v ushr 16).toByte()
        b[off + 2] = (v ushr 8).toByte()
        b[off + 3] = v.toByte()
    }

    private fun writeLong(b: ByteArray, off: Int, v: Long) {
        for (i in 0 until 8) b[off + i] = (v ushr (56 - i * 8)).toByte()
    }

    private fun readInt(b: ByteArray, off: Int): Int =
        ((b[off].toInt() and 0xFF) shl 24) or
            ((b[off + 1].toInt() and 0xFF) shl 16) or
            ((b[off + 2].toInt() and 0xFF) shl 8) or
            (b[off + 3].toInt() and 0xFF)

    private fun readLong(b: ByteArray, off: Int): Long {
        var v = 0L
        for (i in 0 until 8) v = (v shl 8) or (b[off + i].toLong() and 0xFF)
        return v
    }

    sealed class DecodeResult {
        data class Ok(
            val type: PacketType,
            val chatId: ByteArray,
            val deviceId: ByteArray,
            val packetId: ByteArray,
            val timestamp: Long,
            val content: ByteArray,
        ) : DecodeResult()

        data object MalformedPacket : DecodeResult()
        data object ReplayRejected : DecodeResult()
        data object AuthFailed : DecodeResult()
    }
}
