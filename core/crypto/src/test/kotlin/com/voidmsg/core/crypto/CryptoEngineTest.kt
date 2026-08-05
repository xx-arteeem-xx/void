package com.voidmsg.core.crypto

import com.voidmsg.core.common.Argon2Params
import java.security.SecureRandom
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CryptoEngineTest {

    private val engine = CryptoEngine(SecureRandom())

    private fun hex(s: String): ByteArray {
        val clean = s.replace(Regex("\\s"), "")
        return ByteArray(clean.length / 2) {
            clean.substring(it * 2, it * 2 + 2).toInt(16).toByte()
        }
    }

    // ---- ChaCha20-Poly1305 ----

    @Test
    fun `encrypt then decrypt roundtrips for many sizes`() {
        val key = engine.generateSecureRandom(32)
        val nonce = engine.generateSecureRandom(12)
        val aad = engine.generateSecureRandom(54)
        for (size in intArrayOf(0, 1, 15, 16, 255, 256, 257, 1000, 4096)) {
            val plaintext = engine.generateSecureRandom(size)
            val ct = engine.encrypt(plaintext, key, nonce, aad)
            assertEquals(size + 16, ct.size, "ciphertext must be plaintext+tag(16)")
            val pt = engine.decrypt(ct, key, nonce, aad)
            assertContentEquals(plaintext, pt, "roundtrip size=$size")
        }
    }

    @Test
    fun `decrypt with wrong key fails`() {
        val key = engine.generateSecureRandom(32)
        val wrong = engine.generateSecureRandom(32)
        val nonce = engine.generateSecureRandom(12)
        val aad = engine.generateSecureRandom(54)
        val ct = engine.encrypt("hello".toByteArray(), key, nonce, aad)
        assertFailsWith<CryptoException> { engine.decrypt(ct, wrong, nonce, aad) }
    }

    @Test
    fun `decrypt with tampered AAD fails (integrity over header)`() {
        val key = engine.generateSecureRandom(32)
        val nonce = engine.generateSecureRandom(12)
        val aad = engine.generateSecureRandom(54)
        val ct = engine.encrypt("secret".toByteArray(), key, nonce, aad)
        val tamperedAad = aad.clone().also { it[0] = (it[0] + 1).toByte() }
        assertFailsWith<CryptoException> { engine.decrypt(ct, key, nonce, tamperedAad) }
    }

    @Test
    fun `decrypt with flipped ciphertext bit fails`() {
        val key = engine.generateSecureRandom(32)
        val nonce = engine.generateSecureRandom(12)
        val aad = engine.generateSecureRandom(54)
        val ct = engine.encrypt("payload".toByteArray(), key, nonce, aad)
        ct[2] = (ct[2].toInt() xor 0x01).toByte()
        assertFailsWith<CryptoException> { engine.decrypt(ct, key, nonce, aad) }
    }

    // ---- X25519 ----

    @Test
    fun `x25519 shared secret matches both directions`() {
        val a = engine.generateX25519KeyPair()
        val b = engine.generateX25519KeyPair()
        val ab = engine.x25519Dh(a.privateKey, b.publicKey)
        val ba = engine.x25519Dh(b.privateKey, a.publicKey)
        assertContentEquals(ab, ba, "DH(a_priv,b_pub) == DH(b_priv,a_pub)")
        assertEquals(32, ab.size)
    }

    // ---- Ed25519 ----

    @Test
    fun `ed25519 sign verifies with correct key and fails with wrong key`() {
        val kp = engine.generateEd25519KeyPair()
        val other = engine.generateEd25519KeyPair()
        val msg = "eph_pub_bytes".toByteArray()
        val sig = engine.ed25519Sign(kp.privateKey, msg)
        assertEquals(64, sig.size)
        assertTrue(engine.ed25519Verify(kp.publicKey, msg, sig))
        assertFalse(engine.ed25519Verify(other.publicKey, msg, sig), "wrong key must not verify")
        val tampered = msg.clone().also { it[0] = (it[0] + 1).toByte() }
        assertFalse(engine.ed25519Verify(kp.publicKey, tampered, sig), "tampered msg must not verify")
    }

    // ---- HKDF-SHA256: RFC 5869 Test Case 1 ----

    @Test
    fun `hkdf matches RFC 5869 test case 1`() {
        val ikm = hex("0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b")
        val salt = hex("000102030405060708090a0b0c")
        val info = hex("f0f1f2f3f4f5f6f7f8f9")
        val expected = hex(
            "3cb25f25faacd57a90434f64d0362f2a" +
                "2d2d0a90cf1a5a4c5db02d56ecc4c5bf" +
                "34007208d5b887185865"
        )
        val okm = engine.hkdf(ikm, salt, info, 42)
        assertContentEquals(expected, okm)
    }

    @Test
    fun `hkdf directional split produces distinct keys`() {
        val kSym = engine.generateSecureRandom(32)
        val salt = ByteArray(0)
        val c2j = engine.hkdf(kSym, salt, HkdfInfo.MSG_C2J, 32)
        val j2c = engine.hkdf(kSym, salt, HkdfInfo.MSG_J2C, 32)
        assertFalse(c2j.contentEquals(j2c), "directional keys must differ")
    }

    // ---- Argon2id ----

    @Test
    fun `argon2id is deterministic for equal inputs`() {
        val pw = "1234".toByteArray()
        val salt = engine.generateSecureRandom(16)
        val params = Argon2Params(memoryKb = 8_192, iterations = 2, parallelism = 1, outputLength = 32)
        val a = engine.argon2id(pw.clone(), salt, params)
        val b = engine.argon2id(pw.clone(), salt, params)
        assertContentEquals(a, b)
        assertEquals(32, a.size)
    }

    @Test
    fun `argon2id differs for different salt`() {
        val pw = "1234".toByteArray()
        val params = Argon2Params(memoryKb = 8_192, iterations = 2, parallelism = 1, outputLength = 32)
        val a = engine.argon2id(pw.clone(), engine.generateSecureRandom(16), params)
        val b = engine.argon2id(pw.clone(), engine.generateSecureRandom(16), params)
        assertFalse(a.contentEquals(b))
    }
}
