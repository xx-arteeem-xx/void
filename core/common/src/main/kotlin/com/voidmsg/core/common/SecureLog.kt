package com.voidmsg.core.common

/**
 * Logging facade that is **no-op by default** (release-safe). Only non-sensitive
 * metadata may ever be passed here (packet type, FSM state, public onion). NEVER
 * message content, plaintext, keys or PIN (architecture 07 §7.4 — absolute).
 *
 * The `app` module may install a debug-only [sink]; release builds leave it null.
 */
object SecureLog {
    fun interface Sink {
        fun log(level: Level, tag: String, message: String)
    }

    enum class Level { DEBUG, INFO, WARN, ERROR }

    @Volatile
    var sink: Sink? = null

    fun d(tag: String, message: String) = sink?.log(Level.DEBUG, tag, message)
    fun i(tag: String, message: String) = sink?.log(Level.INFO, tag, message)
    fun w(tag: String, message: String) = sink?.log(Level.WARN, tag, message)
    fun e(tag: String, message: String) = sink?.log(Level.ERROR, tag, message)
}
