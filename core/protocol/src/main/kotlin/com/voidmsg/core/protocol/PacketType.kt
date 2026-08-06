package com.voidmsg.core.protocol

/**
 * Packet type codes (architecture 06 §6.2). 0x0X connection, 0x1X messages,
 * 0x2X chat management, 0x3X peer discovery (via Tor DHT, not TCP packets).
 */
enum class PacketType(val code: Byte) {
    HELLO(0x01),
    HELLO_ACK(0x02),
    AUTH(0x03),
    AUTH_ACK(0x04),
    PING(0x05), // keepalive; empty payload, AEAD-protected like any packet — no oracle
    MESSAGE(0x10),
    MESSAGE_ACK(0x11),
    CHAT_CREATE(0x20),
    CHAT_JOIN(0x21),
    CHAT_DELETE(0x22),
    CODE_ANNOUNCE(0x30),
    CODE_FIND(0x31);

    companion object {
        private val byCode = entries.associateBy { it.code }
        fun fromByte(b: Byte): PacketType? = byCode[b]
    }
}
