package com.voidmsg.core.crypto

import com.voidmsg.core.common.SecureMemory
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The single in-memory holder of the session master key (architecture 06/07/09).
 * The singleton is a *container*; the key itself is transient — [set] on unlock,
 * [wipe] on lock/timeout. Consumers never copy the key into their own fields;
 * they read it for the duration of one operation via [withKey], which hands them
 * a private clone and wipes it in a finally.
 */
@Singleton
class MasterKeyHolder @Inject constructor() {

    @Volatile
    private var key: ByteArray? = null
    private val lock = Any()

    /** Install the master key. The passed [keyBytes] is wiped after cloning. */
    fun set(keyBytes: ByteArray) {
        synchronized(lock) {
            key?.let { SecureMemory.wipe(it) }
            key = keyBytes.clone()
            SecureMemory.wipe(keyBytes)
        }
    }

    /**
     * Run [block] with a private clone of the master key, wiping the clone
     * afterward. Returns false (and does not run [block]) if locked.
     */
    fun withKey(block: (ByteArray) -> Unit): Boolean {
        val k = synchronized(lock) { key?.clone() } ?: return false
        return try {
            block(k)
            true
        } finally {
            SecureMemory.wipe(k)
        }
    }

    fun isUnlocked(): Boolean = synchronized(lock) { key != null }

    /** Zero and drop the key (Arrays.fill then null → GC-eligible). Synchronous. */
    fun wipe() {
        synchronized(lock) {
            key?.let { SecureMemory.wipe(it) }
            key = null
        }
    }
}
