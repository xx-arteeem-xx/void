package com.voidmsg.core.data.crypto

import com.voidmsg.core.common.Argon2Params
import com.voidmsg.core.common.SecureMemory
import com.voidmsg.core.crypto.CryptoEngine
import com.voidmsg.core.crypto.HkdfInfo
import java.nio.CharBuffer
import javax.inject.Inject

/**
 * PIN-based protection of the master key (architecture 04 §4.1/4.2, 07 §7.1).
 *
 *   KEK          = Argon2id(pin, salt, params)         [Default]
 *   pin_verifier = HKDF(KEK, info="pin-verify", 32)    fast wrong-PIN check
 *   enc_master   = [nonce:12] ‖ ChaCha20-Poly1305(master_key, KEK, nonce)
 *
 * KEK is never stored — it is re-derived from the PIN each time and wiped. This is
 * pure and JVM-testable against the verified CryptoEngine.
 */
class MasterKeyCrypto @Inject constructor(
    private val crypto: CryptoEngine,
) {
    data class Protected(
        val encMasterKey: ByteArray,
        val salt: ByteArray,
        val verifier: ByteArray,
        val params: Argon2Params,
    )

    /** Encrypt [masterKey] under a KEK derived from [pin]. Does not wipe [masterKey]. */
    fun protect(masterKey: ByteArray, pin: CharArray, params: Argon2Params = Argon2Params()): Protected {
        val salt = crypto.generateSecureRandom(16)
        val pinBytes = pin.toUtf8()
        val kek = crypto.argon2id(pinBytes, salt, params)
        SecureMemory.wipe(pinBytes)
        try {
            val verifier = crypto.hkdf(kek, EMPTY, HkdfInfo.PIN_VERIFY, 32)
            val nonce = crypto.generateSecureRandom(12)
            val ct = crypto.encrypt(masterKey, kek, nonce, EMPTY)
            return Protected(nonce + ct, salt, verifier, params)
        } finally {
            SecureMemory.wipe(kek)
        }
    }

    /**
     * Verify [pin] against [verifier] and, on match, decrypt the master key. Returns
     * null on wrong PIN (verifier mismatch) — no decryption is attempted, no oracle.
     */
    fun unlock(
        encMasterKey: ByteArray,
        salt: ByteArray,
        params: Argon2Params,
        verifier: ByteArray,
        pin: CharArray,
    ): ByteArray? {
        val pinBytes = pin.toUtf8()
        val kek = crypto.argon2id(pinBytes, salt, params)
        SecureMemory.wipe(pinBytes)
        try {
            val check = crypto.hkdf(kek, EMPTY, HkdfInfo.PIN_VERIFY, 32)
            if (!check.constantTimeEquals(verifier)) return null
            val nonce = encMasterKey.copyOfRange(0, 12)
            val ct = encMasterKey.copyOfRange(12, encMasterKey.size)
            return crypto.decrypt(ct, kek, nonce, EMPTY)
        } catch (e: Exception) {
            return null
        } finally {
            SecureMemory.wipe(kek)
        }
    }

    private fun CharArray.toUtf8(): ByteArray {
        val bb = Charsets.UTF_8.encode(CharBuffer.wrap(this))
        val bytes = ByteArray(bb.remaining())
        bb.get(bytes)
        return bytes
    }

    private fun ByteArray.constantTimeEquals(other: ByteArray): Boolean {
        if (size != other.size) return false
        var r = 0
        for (i in indices) r = r or (this[i].toInt() xor other[i].toInt())
        return r == 0
    }

    private companion object {
        val EMPTY = ByteArray(0)
    }
}
