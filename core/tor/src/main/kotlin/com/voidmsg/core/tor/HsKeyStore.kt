package com.voidmsg.core.tor

/**
 * Persistence for the hidden-service private key so the device onion is stable
 * across restarts (task: persistent onion). The key is a secret ("ED25519-V3:…")
 * — the implementation (core:data) wraps it with a hardware-backed Keystore key at
 * rest. core:tor only depends on this interface.
 */
interface HsKeyStore {
    /** The stored HS private key blob ("ED25519-V3:base64…"), or null if none yet. */
    fun loadHsKey(): String?

    /** Persist the HS private key blob (wrapped at rest by the implementation). */
    fun saveHsKey(key: String)
}
