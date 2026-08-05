package com.voidmsg.core.data.network

import com.voidmsg.core.common.SecureLog
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Creator-side registry of active 8-digit chat codes → {chatId, my display name}.
 * The code is a one-time chat selector + pairing secret: the joiner presents it in
 * the handshake; the creator validates it here (unknown/expired → drop, fixing
 * unsolicited contact).
 *
 * TTL is a generous safety cap ([VALIDITY_MS]) rather than a hard 60s: manually
 * entering a 56-char onion + code (plus Tor descriptor propagation) easily exceeds
 * 60s, so a strict 60s TTL makes pairing fail. The create-chat screen still shows a
 * 60s countdown as a hint; the code stays usable while the creator waits.
 */
@Singleton
class CodeRegistry @Inject constructor() {

    data class Entry(val chatId: ByteArray, val myDisplayName: String, val chatName: String, val expiresAt: Long)

    private val codes = ConcurrentHashMap<String, Entry>()

    fun register(code: String, chatId: ByteArray, myDisplayName: String, chatName: String, ttlMs: Long = VALIDITY_MS) {
        codes[code] = Entry(chatId, myDisplayName, chatName, System.currentTimeMillis() + ttlMs)
        SecureLog.i(TAG, "registered code='$code' (active keys=${codes.keys})") // debug: ephemeral
    }

    /** Validate + consume a code; returns its entry if present and unexpired, else null. */
    fun consume(code: String): Entry? {
        val entry = codes.remove(code)
        val ok = entry != null && System.currentTimeMillis() <= entry.expiresAt
        SecureLog.i(TAG, "consume code='$code' → ${if (ok) "OK" else if (entry == null) "MISS" else "EXPIRED"} (remaining=${codes.keys})")
        return entry?.takeIf { System.currentTimeMillis() <= it.expiresAt }
    }

    fun cancel(code: String) { codes.remove(code) }

    private companion object {
        const val TAG = "CodeRegistry"
        const val VALIDITY_MS = 10 * 60_000L // 10 min safety cap
    }
}
