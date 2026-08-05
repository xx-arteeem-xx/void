package com.voidmsg.core.keystore

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.voidmsg.core.common.SecureMemory
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Android Keystore wrapper (architecture 04 §4.1, 05, 09). Provides:
 *  - the SQLCipher DB passphrase (random, wrapped by a hardware-backed AES key,
 *    NOT auth-bound — D16, available before PIN so the DB opens on device),
 *  - wrap/unwrap for the Ed25519 identity private key (`wrapped_identity_priv`);
 *    the raw key itself is generated and used by core:crypto (Tor HS + handshake).
 *
 * The wrapped blobs live in internal storage (filesDir) — never external, never
 * SharedPreferences (07 §7.4). Layout of every wrapped blob: [iv:12][ct+tag].
 */
@Singleton
class KeystoreManager @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    companion object {
        private const val PROVIDER = "AndroidKeyStore"
        private const val DB_WRAP_ALIAS = "void_db_key"
        private const val IDENTITY_WRAP_ALIAS = "void_identity_wrap"
        private const val GCM_TAG_BITS = 128
        private const val GCM_IV_LEN = 12
        private const val PASSPHRASE_LEN = 32
        private const val DB_PASS_FILE = "void_db_pass.bin"
        private const val IDENTITY_FILE = "void_identity_priv.bin"
    }

    private val keyStore: KeyStore = KeyStore.getInstance(PROVIDER).apply { load(null) }

    // --- DB passphrase (SQLCipher) ---

    /**
     * Return the SQLCipher passphrase, creating it on first use. The raw
     * passphrase is random; at rest it is wrapped by a non-exportable Keystore
     * AES key and stored in filesDir. Caller must wipe the returned array after
     * handing it to SupportFactory.
     */
    fun getOrCreateDbPassphrase(): ByteArray {
        val file = File(context.filesDir, DB_PASS_FILE)
        val wrapKey = getOrCreateWrapKey(DB_WRAP_ALIAS, authRequired = false)
        return if (file.exists()) {
            unwrap(wrapKey, file.readBytes())
        } else {
            val passphrase = ByteArray(PASSPHRASE_LEN).also { java.security.SecureRandom().nextBytes(it) }
            file.writeBytes(wrap(wrapKey, passphrase))
            passphrase
        }
    }

    // --- identity private key wrap/unwrap ---
    // The wrapped blob is stored in device_config.wrapped_identity_priv (SQLCipher,
    // architecture 05); these methods only wrap/unwrap with a hardware-backed key.

    /** Wrap the raw Ed25519 identity private key for at-rest storage. */
    fun wrapIdentityKey(privateKey: ByteArray): ByteArray {
        val wrapKey = getOrCreateWrapKey(IDENTITY_WRAP_ALIAS, authRequired = false)
        return wrap(wrapKey, privateKey)
    }

    /** Unwrap the raw Ed25519 identity private key. Wipe the result after use. */
    fun unwrapIdentityKey(blob: ByteArray): ByteArray {
        val wrapKey = getOrCreateWrapKey(IDENTITY_WRAP_ALIAS, authRequired = false)
        return unwrap(wrapKey, blob)
    }

    // --- health (KeyPermanentlyInvalidatedException handling, 10 Risk 5) ---

    sealed class KeystoreResult {
        data object Ok : KeystoreResult()
        data object KeyInvalidated : KeystoreResult()
        data class Error(val cause: Throwable) : KeystoreResult()
    }

    fun checkHealth(): KeystoreResult = try {
        getOrCreateWrapKey(DB_WRAP_ALIAS, authRequired = false)
        KeystoreResult.Ok
    } catch (e: android.security.keystore.KeyPermanentlyInvalidatedException) {
        KeystoreResult.KeyInvalidated
    } catch (e: Exception) {
        KeystoreResult.Error(e)
    }

    // --- internals ---

    private fun getOrCreateWrapKey(alias: String, authRequired: Boolean): SecretKey {
        (keyStore.getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(authRequired) // D16: false — not auth-bound
            .build()
        gen.init(spec)
        return gen.generateKey()
    }

    private fun wrap(key: SecretKey, plaintext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        val ct = cipher.doFinal(plaintext)
        return iv + ct
    }

    private fun unwrap(key: SecretKey, blob: ByteArray): ByteArray {
        val iv = blob.copyOfRange(0, GCM_IV_LEN)
        val ct = blob.copyOfRange(GCM_IV_LEN, blob.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(ct)
    }
}
