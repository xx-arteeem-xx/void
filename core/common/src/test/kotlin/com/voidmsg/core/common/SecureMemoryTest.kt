package com.voidmsg.core.common

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SecureMemoryTest {

    @Test
    fun `wipe zeroes every byte`() {
        val secret = byteArrayOf(1, 2, 3, 4, 5, -128, 127)
        SecureMemory.wipe(secret)
        assertTrue(secret.all { it == 0.toByte() }, "all bytes must be zero")
    }

    @Test
    fun `wipe blanks every char`() {
        val pin = charArrayOf('1', '2', '3', '4')
        SecureMemory.wipe(pin)
        assertTrue(pin.all { it.code == 0 }, "all chars must be zeroed to NUL")
    }

    @Test
    fun `wipe tolerates null`() {
        SecureMemory.wipe(null as ByteArray?)
        SecureMemory.wipe(null as CharArray?)
    }

    @Test
    fun `wipeAndNull zeroes and returns null`() {
        val secret = byteArrayOf(9, 9, 9)
        val result = SecureMemory.wipeAndNull(secret)
        assertNull(result)
        assertTrue(secret.all { it == 0.toByte() })
    }

    @Test
    fun `SecureByteArray close wipes bytes`() {
        val bytes = byteArrayOf(7, 7, 7, 7)
        SecureByteArray(bytes).use { sba ->
            assertEquals(4, sba.size)
            assertFalse(sba.bytes.all { it == 0.toByte() })
        }
        assertTrue(bytes.all { it == 0.toByte() }, "close() must wipe")
    }

    @Test
    fun `useSecure wipes after block even on throw`() {
        val bytes = byteArrayOf(3, 1, 4, 1, 5)
        runCatching {
            bytes.useSecure { throw IllegalStateException("boom") }
        }
        assertTrue(bytes.all { it == 0.toByte() }, "finally must wipe on exception")
    }

    @Test
    fun `useSecure returns block value`() {
        val bytes = byteArrayOf(1, 2, 3)
        val sum = bytes.useSecure { it.sumOf { b -> b.toInt() } }
        assertEquals(6, sum)
        assertTrue(bytes.all { it == 0.toByte() })
    }
}
