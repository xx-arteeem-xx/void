package com.voidmsg.core.data.crypto

import com.voidmsg.core.common.SecureMemory
import com.voidmsg.core.crypto.CryptoEngine
import com.voidmsg.core.crypto.HkdfInfo
import com.voidmsg.core.crypto.MasterKeyHolder
import javax.inject.Inject
import javax.inject.Singleton

/**
 * App-layer field encryption — the "encrypted ↔ plaintext" boundary (architecture
 * 05, 02). Encrypts non-queryable fields (names, message content, K_sym) with a
 * field key derived on demand from the master key:
 *
 *   field_key = HKDF(master_key, info="db-field", 32)
 *   enc blob  = [nonce:12] ‖ ChaCha20-Poly1305(plaintext, field_key, nonce)
 *
 * The field key is derived inside [MasterKeyHolder.withKey] and wiped immediately.
 * Returns null when the app is locked (no master key) — callers surface Locked.
 */
@Singleton
class FieldCrypto @Inject constructor(
    private val crypto: CryptoEngine,
    private val masterKey: MasterKeyHolder,
) {
    fun encrypt(plaintext: ByteArray): ByteArray? {
        var out: ByteArray? = null
        val unlocked = masterKey.withKey { mk ->
            val fieldKey = crypto.hkdf(mk, EMPTY, HkdfInfo.DB_FIELD, 32)
            try {
                val nonce = crypto.generateSecureRandom(12)
                out = nonce + crypto.encrypt(plaintext, fieldKey, nonce, EMPTY)
            } finally {
                SecureMemory.wipe(fieldKey)
            }
        }
        return if (unlocked) out else null
    }

    fun decrypt(blob: ByteArray): ByteArray? {
        var out: ByteArray? = null
        val unlocked = masterKey.withKey { mk ->
            val fieldKey = crypto.hkdf(mk, EMPTY, HkdfInfo.DB_FIELD, 32)
            try {
                val nonce = blob.copyOfRange(0, 12)
                val ct = blob.copyOfRange(12, blob.size)
                out = crypto.decrypt(ct, fieldKey, nonce, EMPTY)
            } catch (e: Exception) {
                out = null
            } finally {
                SecureMemory.wipe(fieldKey)
            }
        }
        return if (unlocked) out else null
    }

    private companion object {
        val EMPTY = ByteArray(0)
    }
}
