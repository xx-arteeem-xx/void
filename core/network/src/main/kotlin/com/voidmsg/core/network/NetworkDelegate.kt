package com.voidmsg.core.network

/**
 * Bridge from the transport (core:network) to the data layer, which owns the
 * identity key, codes, chat identity, and message persistence. core:network cannot
 * depend on core:data/crypto, so the data layer implements this and registers it on
 * [ConnectionManager]. All secret material stays in the data layer's hands.
 */
interface NetworkDelegate {

    data class Identity(val edPub: ByteArray, val edPriv: ByteArray, val deviceId: ByteArray)

    /** Result of accepting an inbound join: chatId + the creator's display name + chat name to send back. */
    data class InboundJoin(val chatId: ByteArray, val myDisplayName: String, val chatName: String)

    /** This device's Ed25519 identity for signing the handshake, or null if locked. */
    fun identity(): Identity?

    /**
     * An inbound peer completed the handshake and presented [code] + its display
     * name. Validate the code (creator side): on success pin the peer to the coded
     * chat and return {chatId, my display name to send back}; on invalid/expired
     * code return null → the connection is dropped (no unsolicited contact).
     */
    suspend fun acceptInboundJoin(peerEdPub: ByteArray, code: String, peerDisplayName: String): InboundJoin?

    /** The peer (creator) sent back its display name + chat name after we joined (joiner side). */
    suspend fun onOutboundJoinAck(chatId: ByteArray, peerEdPub: ByteArray, peerDisplayName: String, chatName: String)

    /** Pinned peer identity for an outbound reconnect (anti-MITM), or null (first contact). */
    suspend fun pinnedPeerEdPub(chatId: ByteArray): ByteArray?

    /** A decrypted, authenticated MESSAGE arrived for [chatId]. */
    suspend fun onMessage(chatId: ByteArray, content: ByteArray)

    /** A MESSAGE_ACK arrived — mark the outgoing message (by packetId) delivered. */
    suspend fun onMessageAck(packetId: ByteArray)

    /** Connection FSM state changed for [chatId]. */
    fun onStatus(chatId: ByteArray, status: ConnectionStatus)
}
