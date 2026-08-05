package com.voidmsg.core.crypto

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MasterKeyHolderTest {

    @Test
    fun `set makes holder unlocked and wipes the source array`() {
        val holder = MasterKeyHolder()
        assertFalse(holder.isUnlocked())
        val source = ByteArray(32) { 0x42 }
        holder.set(source)
        assertTrue(holder.isUnlocked())
        assertTrue(source.all { it == 0.toByte() }, "set() must wipe the passed array")
    }

    @Test
    fun `withKey exposes a clone and returns true when unlocked`() {
        val holder = MasterKeyHolder()
        holder.set(ByteArray(32) { 0x11 })
        var seen: ByteArray? = null
        val ran = holder.withKey { k ->
            seen = k.clone()
            assertTrue(k.all { it == 0x11.toByte() })
        }
        assertTrue(ran)
        assertContentEquals(ByteArray(32) { 0x11 }, seen)
        // still unlocked after use
        assertTrue(holder.isUnlocked())
    }

    @Test
    fun `withKey returns false when locked and does not run block`() {
        val holder = MasterKeyHolder()
        var ran = false
        val result = holder.withKey { ran = true }
        assertFalse(result)
        assertFalse(ran)
    }

    @Test
    fun `wipe locks the holder`() {
        val holder = MasterKeyHolder()
        holder.set(ByteArray(32) { 0x7F })
        assertTrue(holder.isUnlocked())
        holder.wipe()
        assertFalse(holder.isUnlocked())
        assertFalse(holder.withKey { })
    }
}
