package com.voidmsg.core.protocol

import com.voidmsg.core.common.SecureMemory
import com.voidmsg.core.crypto.CryptoEngine
import com.voidmsg.core.crypto.HkdfInfo
import javax.inject.Inject
import javax.inject.Singleton

/**
 * X25519-ephemeral + Ed25519-identity handshake (architecture 06 §6.3).
 *
 * Roles: **A** = initiator (sends HELLO), **B** = responder (hidden service).
 * The session key is derived with a role-ordered salt:
 *
 *   session_key = HKDF(shared, salt = ed25519_pub_A ‖ ed25519_pub_B, info=HANDSHAKE)
 *
 * Both sides must order the salt (initiator ‖ responder) identically or the keys
 * won't agree. Ephemeral private keys are wiped immediately after the DH (forward
 * secrecy). MITM is prevented because ephemerals are signed by the identity key
 * that also defines the peer's v3 onion.
 */
@Singleton
class HandshakeEngine @Inject constructor(
    private val crypto: CryptoEngine,
) {
    companion object {
        const val EPH_PUB = 32
        const val ED_PUB = 32
        const val SIG = 64
        const val PAYLOAD_SIZE = EPH_PUB + ED_PUB + SIG // 128
        private const val SESSION_KEY_LEN = 32
    }

    /** Parsed HELLO / HELLO_ACK payload: eph_pub(32) ‖ ed_pub(32) ‖ sig(64). */
    data class Handshake(val ephPub: ByteArray, val edPub: ByteArray, val sig: ByteArray) {
        fun serialize(): ByteArray = ephPub + edPub + sig
        companion object {
            fun parse(bytes: ByteArray): Handshake? {
                if (bytes.size != PAYLOAD_SIZE) return null
                return Handshake(
                    ephPub = bytes.copyOfRange(0, EPH_PUB),
                    edPub = bytes.copyOfRange(EPH_PUB, EPH_PUB + ED_PUB),
                    sig = bytes.copyOfRange(EPH_PUB + ED_PUB, PAYLOAD_SIZE),
                )
            }
        }
    }

    /** Initiator state after building HELLO; holds the ephemeral private key. */
    class InitiatorState internal constructor(
        val helloPayload: ByteArray,
        internal val ephPriv: ByteArray,
        internal val ephPub: ByteArray,
        internal val myEdPub: ByteArray,
    )

    data class Established(val sessionKey: ByteArray, val peerEdPub: ByteArray)

    // --- Initiator side (A) ---

    /** A: generate ephemeral, sign eph_pub with identity key, return HELLO. */
    fun createHello(myEdPub: ByteArray, myEdPriv: ByteArray): InitiatorState {
        val eph = crypto.generateX25519KeyPair()
        val sig = crypto.ed25519Sign(myEdPriv, eph.publicKey)
        val payload = Handshake(eph.publicKey, myEdPub, sig).serialize()
        return InitiatorState(payload, eph.privateKey, eph.publicKey, myEdPub)
    }

    /**
     * A: process HELLO_ACK, verify B's signature, derive session key. If
     * [expectedPeerEdPub] is non-null (reconnect to a pinned peer), the responder
     * identity must match it (anti-MITM). Wipes the ephemeral private key.
     * Returns null on verification failure (silent drop).
     */
    fun finalizeInitiator(
        state: InitiatorState,
        helloAckPayload: ByteArray,
        expectedPeerEdPub: ByteArray? = null,
    ): Established? {
        val ack = Handshake.parse(helloAckPayload) ?: return null
        if (!crypto.ed25519Verify(ack.edPub, ack.ephPub, ack.sig)) return null
        if (expectedPeerEdPub != null && !expectedPeerEdPub.contentEquals(ack.edPub)) return null
        val shared = crypto.x25519Dh(state.ephPriv, ack.ephPub)
        SecureMemory.wipe(state.ephPriv)
        // A = initiator = self; B = responder = peer
        val sessionKey = deriveSessionKey(shared, initiatorEdPub = state.myEdPub, responderEdPub = ack.edPub)
        SecureMemory.wipe(shared)
        return Established(sessionKey, ack.edPub)
    }

    // --- Responder side (B) ---

    data class ResponderResult(val helloAckPayload: ByteArray, val established: Established)

    /**
     * B: verify A's HELLO signature, generate own ephemeral, derive session key,
     * and produce HELLO_ACK. Returns null if A's signature is invalid.
     */
    fun acceptHello(
        helloPayload: ByteArray,
        myEdPub: ByteArray,
        myEdPriv: ByteArray,
    ): ResponderResult? {
        val hello = Handshake.parse(helloPayload) ?: return null
        if (!crypto.ed25519Verify(hello.edPub, hello.ephPub, hello.sig)) return null

        val eph = crypto.generateX25519KeyPair()
        val sig = crypto.ed25519Sign(myEdPriv, eph.publicKey)
        val ackPayload = Handshake(eph.publicKey, myEdPub, sig).serialize()

        val shared = crypto.x25519Dh(eph.privateKey, hello.ephPub)
        SecureMemory.wipe(eph.privateKey)
        // A = initiator = peer (hello sender); B = responder = self
        val sessionKey = deriveSessionKey(shared, initiatorEdPub = hello.edPub, responderEdPub = myEdPub)
        SecureMemory.wipe(shared)
        return ResponderResult(ackPayload, Established(sessionKey, hello.edPub))
    }

    // --- key derivation ---

    private fun deriveSessionKey(shared: ByteArray, initiatorEdPub: ByteArray, responderEdPub: ByteArray): ByteArray {
        val salt = initiatorEdPub + responderEdPub
        return crypto.hkdf(shared, salt, HkdfInfo.HANDSHAKE, SESSION_KEY_LEN)
    }

    /** Directional message keys from K_sym (06 §6.3). */
    data class DirectionalKeys(val kSend: ByteArray, val kRecv: ByteArray)

    fun deriveDirectionalKeys(kSym: ByteArray, isCreator: Boolean): DirectionalKeys {
        val empty = ByteArray(0)
        val c2j = crypto.hkdf(kSym, empty, HkdfInfo.MSG_C2J, 32)
        val j2c = crypto.hkdf(kSym, empty, HkdfInfo.MSG_J2C, 32)
        return if (isCreator) DirectionalKeys(kSend = c2j, kRecv = j2c)
        else DirectionalKeys(kSend = j2c, kRecv = c2j)
    }

    /**
     * Directional message keys derived directly from the ephemeral [sessionKey]
     * (forward-secret, per-connection). Used by the direct-onion transport instead
     * of a persistent K_sym — initiator and responder split into two directions.
     */
    fun sessionDirectionalKeys(sessionKey: ByteArray, isInitiator: Boolean): DirectionalKeys {
        val empty = ByteArray(0)
        val i2r = crypto.hkdf(sessionKey, empty, INFO_I2R, 32)
        val r2i = crypto.hkdf(sessionKey, empty, INFO_R2I, 32)
        return if (isInitiator) DirectionalKeys(kSend = i2r, kRecv = r2i)
        else DirectionalKeys(kSend = r2i, kRecv = i2r)
    }

    private val INFO_I2R = "void-msg-initiator2responder-v1".toByteArray(Charsets.US_ASCII)
    private val INFO_R2I = "void-msg-responder2initiator-v1".toByteArray(Charsets.US_ASCII)
}
