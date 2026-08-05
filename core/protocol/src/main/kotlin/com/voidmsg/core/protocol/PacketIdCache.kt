package com.voidmsg.core.protocol

import com.voidmsg.core.common.VoidConstants

/**
 * Per-connection replay dedup cache of seen `packet_id`s within the replay window
 * (architecture 06 §6.5). An id is only [add]ed **after** AEAD-verify succeeds, so
 * unauthenticated packets cannot poison dedup. Entries older than the window are
 * pruned on each add. Not thread-safe — owned by a single connection read loop.
 */
class PacketIdCache(private val windowMs: Long = VoidConstants.REPLAY_WINDOW_MS) {

    private val seen = HashMap<Key, Long>()

    /** True if this packet_id was already seen within the window. */
    fun contains(packetId: ByteArray): Boolean = seen.containsKey(Key(packetId))

    /**
     * Record [packetId] as seen at [timestampMs]. Returns false if it was already
     * present (duplicate), true if newly added. Prunes expired entries.
     */
    fun add(packetId: ByteArray, timestampMs: Long): Boolean {
        prune(timestampMs)
        val key = Key(packetId)
        if (seen.containsKey(key)) return false
        seen[key] = timestampMs
        return true
    }

    fun size(): Int = seen.size

    private fun prune(nowMs: Long) {
        val it = seen.entries.iterator()
        while (it.hasNext()) {
            if (nowMs - it.next().value > windowMs) it.remove()
        }
    }

    /** ByteArray wrapper with content-based equals/hashCode for map keys. */
    private class Key(private val bytes: ByteArray) {
        private val hash = bytes.contentHashCode()
        override fun equals(other: Any?): Boolean =
            other is Key && bytes.contentEquals(other.bytes)
        override fun hashCode(): Int = hash
    }
}
