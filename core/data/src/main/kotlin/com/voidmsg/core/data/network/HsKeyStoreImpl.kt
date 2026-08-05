package com.voidmsg.core.data.network

import android.content.Context
import com.voidmsg.core.keystore.KeystoreManager
import com.voidmsg.core.tor.HsKeyStore
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Persists the hidden-service private key wrapped by a hardware-backed Keystore key
 * (task: stable onion). The wrapped blob lives in internal storage, never plaintext,
 * never external storage (07 §7.4).
 */
@Singleton
class HsKeyStoreImpl @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val keystore: KeystoreManager,
) : HsKeyStore {

    private val file: File get() = File(context.filesDir, HS_KEY_FILE)

    override fun loadHsKey(): String? {
        val f = file
        if (!f.exists()) return null
        return runCatching { String(keystore.unwrapIdentityKey(f.readBytes()), Charsets.US_ASCII) }.getOrNull()
    }

    override fun saveHsKey(key: String) {
        runCatching { file.writeBytes(keystore.wrapIdentityKey(key.toByteArray(Charsets.US_ASCII))) }
    }

    private companion object {
        const val HS_KEY_FILE = "void_hs_key.bin"
    }
}
