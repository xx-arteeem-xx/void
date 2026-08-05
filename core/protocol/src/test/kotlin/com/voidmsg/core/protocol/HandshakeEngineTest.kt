package com.voidmsg.core.protocol

import com.voidmsg.core.crypto.CryptoEngine
import java.security.SecureRandom
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HandshakeEngineTest {

    private val random = SecureRandom()
    private val crypto = CryptoEngine(random)
    private val engine = HandshakeEngine(crypto)

    /**
     * Full cross-side handshake: A and B derive the SAME session key. This is the
     * discriminating test for salt ordering — a `self‖peer` bug would make A use
     * salt (A,B) and B use salt (B,A), so keys would differ and this fails.
     */
    @Test
    fun `A and B derive identical session keys`() {
        val a = crypto.generateEd25519KeyPair()
        val b = crypto.generateEd25519KeyPair()

        val initiator = engine.createHello(a.publicKey, a.privateKey)
        val responder = engine.acceptHello(initiator.helloPayload, b.publicKey, b.privateKey)
        assertNotNull(responder)
        val aEstablished = engine.finalizeInitiator(initiator, responder.helloAckPayload)
        assertNotNull(aEstablished)

        assertContentEquals(aEstablished.sessionKey, responder.established.sessionKey, "session keys must agree")
    }

    @Test
    fun `session key actually works for AUTH confirm across sides`() {
        val a = crypto.generateEd25519KeyPair()
        val b = crypto.generateEd25519KeyPair()
        val initiator = engine.createHello(a.publicKey, a.privateKey)
        val responder = engine.acceptHello(initiator.helloPayload, b.publicKey, b.privateKey)!!
        val aEstablished = engine.finalizeInitiator(initiator, responder.helloAckPayload)!!

        // A encrypts an AUTH confirm with its session key; B decrypts with its own.
        val nonce = crypto.generateSecureRandom(12)
        val aad = ByteArray(0)
        val confirm = crypto.encrypt("A-confirm".toByteArray(), aEstablished.sessionKey, nonce, aad)
        val decrypted = crypto.decrypt(confirm, responder.established.sessionKey, nonce, aad)
        assertContentEquals("A-confirm".toByteArray(), decrypted)
    }

    @Test
    fun `each side pins the peer identity key`() {
        val a = crypto.generateEd25519KeyPair()
        val b = crypto.generateEd25519KeyPair()
        val initiator = engine.createHello(a.publicKey, a.privateKey)
        val responder = engine.acceptHello(initiator.helloPayload, b.publicKey, b.privateKey)!!
        assertContentEquals(a.publicKey, responder.established.peerEdPub)
        val aEstablished = engine.finalizeInitiator(initiator, responder.helloAckPayload)!!
        assertContentEquals(b.publicKey, aEstablished.peerEdPub)
    }

    @Test
    fun `responder rejects HELLO with a forged signature (MITM)`() {
        val a = crypto.generateEd25519KeyPair()
        val b = crypto.generateEd25519KeyPair()
        val initiator = engine.createHello(a.publicKey, a.privateKey)
        // attacker flips a signature byte
        val forged = initiator.helloPayload.clone()
        forged[forged.size - 1] = (forged[forged.size - 1].toInt() xor 0x01).toByte()
        assertNull(engine.acceptHello(forged, b.publicKey, b.privateKey), "forged sig must be rejected")
    }

    @Test
    fun `initiator rejects HELLO_ACK when peer identity does not match pin`() {
        val a = crypto.generateEd25519KeyPair()
        val b = crypto.generateEd25519KeyPair()
        val attacker = crypto.generateEd25519KeyPair()
        val initiator = engine.createHello(a.publicKey, a.privateKey)
        val responder = engine.acceptHello(initiator.helloPayload, b.publicKey, b.privateKey)!!
        // A expected to talk to `attacker` but got B's identity → reject
        val result = engine.finalizeInitiator(initiator, responder.helloAckPayload, expectedPeerEdPub = attacker.publicKey)
        assertNull(result, "identity mismatch must abort handshake")
    }

    @Test
    fun `initiator accepts matching pinned identity on reconnect`() {
        val a = crypto.generateEd25519KeyPair()
        val b = crypto.generateEd25519KeyPair()
        val initiator = engine.createHello(a.publicKey, a.privateKey)
        val responder = engine.acceptHello(initiator.helloPayload, b.publicKey, b.privateKey)!!
        val result = engine.finalizeInitiator(initiator, responder.helloAckPayload, expectedPeerEdPub = b.publicKey)
        assertNotNull(result)
    }

    @Test
    fun `two independent handshakes yield different session keys (ephemeral)`() {
        val a = crypto.generateEd25519KeyPair()
        val b = crypto.generateEd25519KeyPair()
        fun run(): ByteArray {
            val init = engine.createHello(a.publicKey, a.privateKey)
            val resp = engine.acceptHello(init.helloPayload, b.publicKey, b.privateKey)!!
            return engine.finalizeInitiator(init, resp.helloAckPayload)!!.sessionKey
        }
        assertTrue(!run().contentEquals(run()), "fresh ephemerals → distinct session keys (forward secrecy)")
    }
}
