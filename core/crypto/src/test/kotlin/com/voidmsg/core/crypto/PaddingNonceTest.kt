package com.voidmsg.core.crypto

import java.security.SecureRandom
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PaddingNonceTest {

    private val random = SecureRandom()

    @Test
    fun `padded length is always a multiple of 256`() {
        for (n in intArrayOf(0, 1, 100, 251, 252, 253, 300, 512, 4000)) {
            val padded = Padding.pad(ByteArray(n), random)
            assertEquals(0, padded.size % 256, "n=$n must pad to multiple of 256")
            assertTrue(padded.size >= 4 + n)
        }
    }

    @Test
    fun `content_len prefix boundary is exact — 252 bytes gives one block`() {
        // 4 (len prefix) + 252 (content) = 256 exactly → P = 0
        val content = ByteArray(252) { it.toByte() }
        val padded = Padding.pad(content, random)
        assertEquals(256, padded.size)
        assertContentEquals(content, Padding.unpad(padded))
    }

    @Test
    fun `pad then unpad recovers content`() {
        for (n in intArrayOf(0, 1, 255, 256, 1000)) {
            val content = ByteArray(n) { (it * 7).toByte() }
            val recovered = Padding.unpad(Padding.pad(content, random))
            assertContentEquals(content, recovered, "n=$n")
        }
    }

    @Test
    fun `unpad rejects malformed length prefix`() {
        val bad = ByteArray(256)
        bad[0] = 0x7F // content_len ~2.1 billion, way beyond buffer
        assertNull(Padding.unpad(bad))
        assertNull(Padding.unpad(ByteArray(2)))
    }

    @Test
    fun `buildNonce is 12 bytes with correct layout`() {
        val packetId = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)
        val ts = 0x0000_00AA_BBCC_DDEEL
        val nonce = buildNonce(packetId, ts)
        assertEquals(12, nonce.size)
        assertContentEquals(packetId, nonce.copyOfRange(0, 8))
        // low32 of ts = 0xAABBCCDDEE & 0xFFFFFFFF = 0xBBCCDDEE
        assertEquals(0xBB.toByte(), nonce[8])
        assertEquals(0xCC.toByte(), nonce[9])
        assertEquals(0xDD.toByte(), nonce[10])
        assertEquals(0xEE.toByte(), nonce[11])
    }
}
