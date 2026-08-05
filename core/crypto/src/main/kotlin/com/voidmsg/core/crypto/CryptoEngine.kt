package com.voidmsg.core.crypto

import com.voidmsg.core.common.Argon2Params
import org.bouncycastle.crypto.agreement.X25519Agreement
import org.bouncycastle.crypto.digests.SHA256Digest
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.generators.Ed25519KeyPairGenerator
import org.bouncycastle.crypto.generators.HKDFBytesGenerator
import org.bouncycastle.crypto.generators.X25519KeyPairGenerator
import org.bouncycastle.crypto.modes.ChaCha20Poly1305
import org.bouncycastle.crypto.params.AEADParameters
import org.bouncycastle.crypto.params.Argon2Parameters
import org.bouncycastle.crypto.params.Ed25519KeyGenerationParameters
import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters
import org.bouncycastle.crypto.params.Ed25519PublicKeyParameters
import org.bouncycastle.crypto.params.HKDFParameters
import org.bouncycastle.crypto.params.KeyParameter
import org.bouncycastle.crypto.params.X25519KeyGenerationParameters
import org.bouncycastle.crypto.params.X25519PrivateKeyParameters
import org.bouncycastle.crypto.params.X25519PublicKeyParameters
import org.bouncycastle.crypto.signers.Ed25519Signer
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton

data class X25519KeyPair(val privateKey: ByteArray, val publicKey: ByteArray)
data class Ed25519KeyPair(val privateKey: ByteArray, val publicKey: ByteArray)

/**
 * The single home of all cryptographic primitives (Bouncy Castle lightweight
 * API). No crypto lives anywhere else (architecture 01/06). Callers own key
 * lifetimes and must wipe them; this engine never retains inputs.
 *
 * AEAD failures throw [CryptoException]; the data layer maps them to
 * VoidError.CryptoError and drops silently (no padding/AEAD oracle, 06 §6.5).
 */
@Singleton
class CryptoEngine @Inject constructor(
    private val secureRandom: SecureRandom,
) {
    companion object {
        private const val CHACHA_KEY_SIZE = 32
        private const val MAC_SIZE_BITS = 128
        private const val X25519_SIZE = 32
        private const val ED25519_SIZE = 32
    }

    // ---- ChaCha20-Poly1305 (AEAD) ----

    /** Returns ciphertext‖tag. [aad] (packet header) is authenticated, not encrypted. */
    fun encrypt(plaintext: ByteArray, key: ByteArray, nonce: ByteArray, aad: ByteArray): ByteArray {
        require(key.size == CHACHA_KEY_SIZE) { "key must be 32 bytes" }
        val cipher = ChaCha20Poly1305()
        cipher.init(true, AEADParameters(KeyParameter(key), MAC_SIZE_BITS, nonce, aad))
        val out = ByteArray(cipher.getOutputSize(plaintext.size))
        var len = cipher.processBytes(plaintext, 0, plaintext.size, out, 0)
        len += cipher.doFinal(out, len)
        return if (len == out.size) out else out.copyOf(len)
    }

    /** Verifies the tag and returns plaintext. Throws [CryptoException] on failure. */
    fun decrypt(ciphertext: ByteArray, key: ByteArray, nonce: ByteArray, aad: ByteArray): ByteArray {
        require(key.size == CHACHA_KEY_SIZE) { "key must be 32 bytes" }
        val cipher = ChaCha20Poly1305()
        cipher.init(false, AEADParameters(KeyParameter(key), MAC_SIZE_BITS, nonce, aad))
        val out = ByteArray(cipher.getOutputSize(ciphertext.size))
        try {
            var len = cipher.processBytes(ciphertext, 0, ciphertext.size, out, 0)
            len += cipher.doFinal(out, len)
            return if (len == out.size) out else out.copyOf(len)
        } catch (e: Exception) {
            throw CryptoException("AEAD verification failed", e)
        }
    }

    // ---- X25519 ECDH ----

    fun generateX25519KeyPair(): X25519KeyPair {
        val gen = X25519KeyPairGenerator()
        gen.init(X25519KeyGenerationParameters(secureRandom))
        val pair = gen.generateKeyPair()
        val priv = (pair.private as X25519PrivateKeyParameters).encoded
        val pub = (pair.public as X25519PublicKeyParameters).encoded
        return X25519KeyPair(priv, pub)
    }

    fun x25519Dh(privateKey: ByteArray, publicKey: ByteArray): ByteArray {
        require(privateKey.size == X25519_SIZE && publicKey.size == X25519_SIZE)
        val agreement = X25519Agreement()
        agreement.init(X25519PrivateKeyParameters(privateKey, 0))
        val secret = ByteArray(agreement.agreementSize)
        agreement.calculateAgreement(X25519PublicKeyParameters(publicKey, 0), secret, 0)
        return secret
    }

    // ---- Ed25519 sign/verify (identity = v3 onion) ----

    fun generateEd25519KeyPair(): Ed25519KeyPair {
        val gen = Ed25519KeyPairGenerator()
        gen.init(Ed25519KeyGenerationParameters(secureRandom))
        val pair = gen.generateKeyPair()
        val priv = (pair.private as Ed25519PrivateKeyParameters).encoded
        val pub = (pair.public as Ed25519PublicKeyParameters).encoded
        return Ed25519KeyPair(priv, pub)
    }

    fun ed25519Sign(privateKey: ByteArray, message: ByteArray): ByteArray {
        require(privateKey.size == ED25519_SIZE)
        val signer = Ed25519Signer()
        signer.init(true, Ed25519PrivateKeyParameters(privateKey, 0))
        signer.update(message, 0, message.size)
        return signer.generateSignature()
    }

    fun ed25519Verify(publicKey: ByteArray, message: ByteArray, signature: ByteArray): Boolean {
        require(publicKey.size == ED25519_SIZE)
        val signer = Ed25519Signer()
        signer.init(false, Ed25519PublicKeyParameters(publicKey, 0))
        signer.update(message, 0, message.size)
        return signer.verifySignature(signature)
    }

    // ---- HKDF-SHA256 ----

    fun hkdf(ikm: ByteArray, salt: ByteArray, info: ByteArray, length: Int): ByteArray {
        val hkdf = HKDFBytesGenerator(SHA256Digest())
        hkdf.init(HKDFParameters(ikm, salt, info))
        val out = ByteArray(length)
        hkdf.generateBytes(out, 0, length)
        return out
    }

    // ---- Argon2id (BLOCKING — call on Dispatchers.Default) ----

    fun argon2id(password: ByteArray, salt: ByteArray, params: Argon2Params): ByteArray {
        val p = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
            .withVersion(Argon2Parameters.ARGON2_VERSION_13)
            .withIterations(params.iterations)
            .withMemoryAsKB(params.memoryKb)
            .withParallelism(params.parallelism)
            .withSalt(salt)
            .build()
        val gen = Argon2BytesGenerator()
        gen.init(p)
        val out = ByteArray(params.outputLength)
        gen.generateBytes(password, out, 0, out.size)
        return out
    }

    // ---- utilities ----

    fun generateSecureRandom(size: Int): ByteArray {
        val b = ByteArray(size)
        secureRandom.nextBytes(b)
        return b
    }

    /** Random 16-byte identifier (chat_id / device_id / message_id). */
    fun generateUUID(): ByteArray = generateSecureRandom(16)

    /**
     * Derive the Tor v3 onion address from an Ed25519 public key (architecture
     * 04 §4.1): onion = base32(pubkey ‖ checksum[:2] ‖ 0x03) + ".onion", where
     * checksum = SHA3-256(".onion checksum" ‖ pubkey ‖ 0x03).
     */
    fun deriveV3Onion(ed25519Pub: ByteArray): String {
        require(ed25519Pub.size == ED25519_SIZE)
        val version = 0x03.toByte()
        val prefix = ".onion checksum".toByteArray(Charsets.US_ASCII)
        val sha3 = org.bouncycastle.crypto.digests.SHA3Digest(256)
        sha3.update(prefix, 0, prefix.size)
        sha3.update(ed25519Pub, 0, ed25519Pub.size)
        sha3.update(byteArrayOf(version), 0, 1)
        val digest = ByteArray(32)
        sha3.doFinal(digest, 0)
        val onionBytes = ed25519Pub + byteArrayOf(digest[0], digest[1], version)
        return base32Lower(onionBytes) + ".onion"
    }

    private fun base32Lower(data: ByteArray): String {
        val alphabet = "abcdefghijklmnopqrstuvwxyz234567"
        val sb = StringBuilder()
        var buffer = 0
        var bitsLeft = 0
        for (b in data) {
            buffer = (buffer shl 8) or (b.toInt() and 0xFF)
            bitsLeft += 8
            while (bitsLeft >= 5) {
                val index = (buffer shr (bitsLeft - 5)) and 0x1F
                sb.append(alphabet[index])
                bitsLeft -= 5
            }
        }
        if (bitsLeft > 0) {
            val index = (buffer shl (5 - bitsLeft)) and 0x1F
            sb.append(alphabet[index])
        }
        return sb.toString()
    }
}

class CryptoException(message: String, cause: Throwable? = null) : Exception(message, cause)
