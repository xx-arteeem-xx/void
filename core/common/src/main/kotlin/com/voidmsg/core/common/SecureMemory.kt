package com.voidmsg.core.common

import java.util.Arrays

/**
 * Secure-memory utilities. Secrets are always [ByteArray]/[CharArray] (never
 * [String], which is immutable + interned and cannot be wiped). Every secret is
 * zeroed with [wipe] before its reference is dropped (architecture 07 §7.3).
 */
object SecureMemory {
    /** Wipe fill value for char arrays: the NUL character (U+0000). */
    private val NUL: Char = 0.toChar()

    fun wipe(bytes: ByteArray?) {
        if (bytes != null) Arrays.fill(bytes, 0.toByte())
    }

    fun wipe(chars: CharArray?) {
        if (chars != null) Arrays.fill(chars, NUL)
    }

    /** Wipe [bytes] then return null — convenience for `key = wipeAndNull(key)`. */
    fun wipeAndNull(bytes: ByteArray?): ByteArray? {
        wipe(bytes)
        return null
    }
}

/**
 * AutoCloseable wrapper over a secret [ByteArray]. `close()` wipes the bytes, so
 * it can be used with `use { }` for a bounded lifetime.
 */
class SecureByteArray(val bytes: ByteArray) : AutoCloseable {
    val size: Int get() = bytes.size
    override fun close() = SecureMemory.wipe(bytes)
}

/**
 * AutoCloseable wrapper over a secret [CharArray] (e.g. decrypted message text or
 * a PIN entered by the user).
 */
class SecureCharArray(val chars: CharArray) : AutoCloseable {
    val size: Int get() = chars.size
    override fun close() = SecureMemory.wipe(chars)
}

/** Run [block] with this array, wiping it in a finally regardless of outcome. */
inline fun <T> ByteArray.useSecure(block: (ByteArray) -> T): T {
    return try {
        block(this)
    } finally {
        SecureMemory.wipe(this)
    }
}

/** Run [block] with this char array, wiping it in a finally regardless of outcome. */
inline fun <T> CharArray.useSecure(block: (CharArray) -> T): T {
    return try {
        block(this)
    } finally {
        SecureMemory.wipe(this)
    }
}
