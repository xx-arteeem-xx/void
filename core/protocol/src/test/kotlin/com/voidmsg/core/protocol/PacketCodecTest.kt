package com.voidmsg.core.protocol

import com.voidmsg.core.common.VoidConstants
import com.voidmsg.core.crypto.CryptoEngine
import java.security.SecureRandom
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class PacketCodecTest {

    private val random = SecureRandom()
    private val crypto = CryptoEngine(random)
    private val codec = PacketCodec(crypto, random)

    private fun ids() = Triple(crypto.generateUUID(), crypto.generateUUID(), crypto.generateSecureRandom(32))

    @Test
    fun `roundtrip recovers content and metadata`() {
        val (chatId, deviceId, key) = ids()
        val content = "hello void".toByteArray()
        val now = 1_000_000L
        val raw = codec.encodePacket(PacketType.MESSAGE, chatId, deviceId, content, key, timestampMs = now)

        // wire size = header + payload_len; payload padded to 256 + tag
        assertEquals(VoidConstants.PACKET_HEADER_SIZE + 256 + 16, raw.size)

        val result = codec.decodePacket(raw, key, PacketIdCache(), nowMs = now)
        assertIs<PacketCodec.DecodeResult.Ok>(result)
        assertEquals(PacketType.MESSAGE, result.type)
        assertContentEquals(chatId, result.chatId)
        assertContentEquals(deviceId, result.deviceId)
        assertContentEquals(content, result.content)
        assertEquals(now, result.timestamp)
    }

    @Test
    fun `duplicate packet within window is replay-rejected on second decode`() {
        val (chatId, deviceId, key) = ids()
        val now = 5_000_000L
        val raw = codec.encodePacket(PacketType.MESSAGE, chatId, deviceId, "x".toByteArray(), key, timestampMs = now)
        val cache = PacketIdCache()
        assertIs<PacketCodec.DecodeResult.Ok>(codec.decodePacket(raw, key, cache, nowMs = now))
        val second = codec.decodePacket(raw, key, cache, nowMs = now)
        assertIs<PacketCodec.DecodeResult.ReplayRejected>(second)
    }

    @Test
    fun `timestamp outside replay window is rejected before crypto`() {
        val (chatId, deviceId, key) = ids()
        val sentAt = 1_000_000L
        val raw = codec.encodePacket(PacketType.MESSAGE, chatId, deviceId, "x".toByteArray(), key, timestampMs = sentAt)
        val tooLate = sentAt + VoidConstants.REPLAY_WINDOW_MS + 1
        assertIs<PacketCodec.DecodeResult.ReplayRejected>(codec.decodePacket(raw, key, PacketIdCache(), nowMs = tooLate))
    }

    @Test
    fun `tampered header fails AEAD and does not poison the cache`() {
        val (chatId, deviceId, key) = ids()
        val now = 2_000_000L
        val raw = codec.encodePacket(PacketType.MESSAGE, chatId, deviceId, "x".toByteArray(), key, timestampMs = now)
        raw[VoidConstants.OFF_CHAT_ID] = (raw[VoidConstants.OFF_CHAT_ID].toInt() xor 0xFF).toByte()
        val cache = PacketIdCache()
        assertIs<PacketCodec.DecodeResult.AuthFailed>(codec.decodePacket(raw, key, cache, nowMs = now))
        assertEquals(0, cache.size(), "failed verify must not add to dedup cache")
    }

    @Test
    fun `wrong recv key fails AEAD`() {
        val (chatId, deviceId, key) = ids()
        val now = 2_000_000L
        val raw = codec.encodePacket(PacketType.MESSAGE, chatId, deviceId, "x".toByteArray(), key, timestampMs = now)
        val wrong = crypto.generateSecureRandom(32)
        assertIs<PacketCodec.DecodeResult.AuthFailed>(codec.decodePacket(raw, wrong, PacketIdCache(), nowMs = now))
    }

    @Test
    fun `too-short packet is malformed`() {
        assertIs<PacketCodec.DecodeResult.MalformedPacket>(
            codec.decodePacket(ByteArray(10), crypto.generateSecureRandom(32), PacketIdCache())
        )
    }

    @Test
    fun `directional keys interop — creator send decodes with joiner recv`() {
        val (chatId, deviceId, _) = ids()
        val kSym = crypto.generateSecureRandom(32)
        val handshake = HandshakeEngine(crypto)
        val creator = handshake.deriveDirectionalKeys(kSym, isCreator = true)
        val joiner = handshake.deriveDirectionalKeys(kSym, isCreator = false)
        // creator -> joiner: encrypt with creator.kSend, decode with joiner.kRecv
        val now = 3_000_000L
        val raw = codec.encodePacket(PacketType.MESSAGE, chatId, deviceId, "hi joiner".toByteArray(), creator.kSend, timestampMs = now)
        val res = codec.decodePacket(raw, joiner.kRecv, PacketIdCache(), nowMs = now)
        assertIs<PacketCodec.DecodeResult.Ok>(res)
        assertContentEquals("hi joiner".toByteArray(), res.content)
    }

    @Test
    fun `long message near max length roundtrips`() {
        val (chatId, deviceId, key) = ids()
        val content = ByteArray(VoidConstants.MAX_MESSAGE_LEN) { (it % 251).toByte() }
        val now = 4_000_000L
        val raw = codec.encodePacket(PacketType.MESSAGE, chatId, deviceId, content, key, timestampMs = now)
        assertTrue((raw.size - VoidConstants.PACKET_HEADER_SIZE - 16) % 256 == 0)
        val res = codec.decodePacket(raw, key, PacketIdCache(), nowMs = now)
        assertIs<PacketCodec.DecodeResult.Ok>(res)
        assertContentEquals(content, res.content)
    }
}
