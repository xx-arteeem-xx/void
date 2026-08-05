package com.voidmsg.core.crypto

import com.voidmsg.core.common.VoidConstants

/**
 * ChaCha20-Poly1305 nonce construction (architecture 06 §6.1):
 *
 *   nonce = packet_id(8B) ∥ low32(timestamp_ms)(4B)   = 12 bytes, big-endian.
 *
 * Nonce reuse under one key is catastrophic for ChaCha20-Poly1305, so directional
 * keys (HKDF-split) keep A→B and B→A nonce spaces disjoint (06 §6.3).
 */
fun buildNonce(packetId: ByteArray, timestampMs: Long): ByteArray {
    require(packetId.size == VoidConstants.PACKET_ID_SIZE) {
        "packet_id must be ${VoidConstants.PACKET_ID_SIZE} bytes"
    }
    val nonce = ByteArray(VoidConstants.NONCE_SIZE)
    System.arraycopy(packetId, 0, nonce, 0, VoidConstants.PACKET_ID_SIZE)
    val low32 = (timestampMs and 0xFFFFFFFFL).toInt()
    nonce[8] = (low32 ushr 24).toByte()
    nonce[9] = (low32 ushr 16).toByte()
    nonce[10] = (low32 ushr 8).toByte()
    nonce[11] = low32.toByte()
    return nonce
}
