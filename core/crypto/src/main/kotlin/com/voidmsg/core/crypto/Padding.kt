package com.voidmsg.core.crypto

import com.voidmsg.core.common.VoidConstants
import java.security.SecureRandom

/**
 * Payload padding (architecture 06 §6.4). Plaintext before encryption is:
 *
 *   [content_len:4 big-endian] ∥ [content:N] ∥ [padding:P]
 *
 * padded to a multiple of [VoidConstants.PADDING_BLOCK_SIZE] (256). Padding bytes
 * are random (not zero — zeros are statistically distinguishable). The receiver
 * recovers content by reading the 4-byte content_len prefix.
 */
object Padding {

    private val BLOCK = VoidConstants.PADDING_BLOCK_SIZE

    fun pad(content: ByteArray, random: SecureRandom): ByteArray {
        val bodyLen = 4 + content.size
        val total = ((bodyLen + BLOCK - 1) / BLOCK) * BLOCK
        val out = ByteArray(total)
        // content_len (uint32, big-endian)
        out[0] = (content.size ushr 24).toByte()
        out[1] = (content.size ushr 16).toByte()
        out[2] = (content.size ushr 8).toByte()
        out[3] = content.size.toByte()
        System.arraycopy(content, 0, out, 4, content.size)
        if (total > bodyLen) {
            val padding = ByteArray(total - bodyLen)
            random.nextBytes(padding)
            System.arraycopy(padding, 0, out, bodyLen, padding.size)
        }
        return out
    }

    /**
     * Strip padding, returning the content. Returns null if the length prefix is
     * malformed (content_len negative or beyond the plaintext) — caller drops.
     */
    fun unpad(padded: ByteArray): ByteArray? {
        if (padded.size < 4) return null
        val contentLen = ((padded[0].toInt() and 0xFF) shl 24) or
            ((padded[1].toInt() and 0xFF) shl 16) or
            ((padded[2].toInt() and 0xFF) shl 8) or
            (padded[3].toInt() and 0xFF)
        if (contentLen < 0 || 4L + contentLen > padded.size) return null
        return padded.copyOfRange(4, 4 + contentLen)
    }
}
