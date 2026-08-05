package com.voidmsg.core.network

import com.voidmsg.core.common.SecureMemory
import com.voidmsg.core.protocol.PacketIdCache
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.Socket

/** Length-prefixed framing ([4-byte BE length][payload]) shared by handshake + session. */
object Framing {
    private const val MAX_FRAME = 1 shl 20 // 1 MiB

    fun read(input: DataInputStream): ByteArray {
        val len = input.readInt()
        require(len in 1..MAX_FRAME) { "frame length out of range: $len" }
        val buf = ByteArray(len)
        input.readFully(buf)
        return buf
    }

    fun write(output: DataOutputStream, bytes: ByteArray) {
        output.writeInt(bytes.size)
        output.write(bytes)
        output.flush()
    }
}

/**
 * One live peer connection over a Tor stream (architecture 06). Reuses the streams
 * the handshake ran on, holds the per-connection directional keys + replay cache.
 * [close] wipes the keys and closes the socket.
 */
class PeerConnection(
    val chatId: ByteArray,
    private val socket: Socket,
    val input: DataInputStream,
    val output: DataOutputStream,
    val kSend: ByteArray,
    val kRecv: ByteArray,
) : AutoCloseable {

    val seenPacketIds = PacketIdCache()

    @Volatile var closed: Boolean = false
        private set

    fun readFrame(): ByteArray = Framing.read(input)

    @Synchronized
    fun writeFrame(bytes: ByteArray) = Framing.write(output, bytes)

    override fun close() {
        closed = true
        SecureMemory.wipe(kSend)
        SecureMemory.wipe(kRecv)
        runCatching { socket.close() }
    }
}
