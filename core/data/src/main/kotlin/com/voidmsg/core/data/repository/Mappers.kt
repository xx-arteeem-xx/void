package com.voidmsg.core.data.repository

import com.voidmsg.core.domain.model.ConnectionState
import com.voidmsg.core.domain.model.TorState
import com.voidmsg.core.network.ConnectionStatus
import com.voidmsg.core.tor.TorStatus

internal fun TorStatus.toDomain(): TorState = when (this) {
    is TorStatus.Stopped -> TorState.Stopped
    is TorStatus.Starting -> TorState.Starting
    is TorStatus.Bootstrapping -> TorState.Bootstrapping(progress, message)
    is TorStatus.Connected -> TorState.Connected
    is TorStatus.Failed -> TorState.Failed(reason)
}

internal fun ConnectionStatus.toDomain(): ConnectionState = when (this) {
    ConnectionStatus.DISCONNECTED -> ConnectionState.DISCONNECTED
    ConnectionStatus.CONNECTING -> ConnectionState.CONNECTING
    ConnectionStatus.HANDSHAKING -> ConnectionState.HANDSHAKING
    ConnectionStatus.CONNECTED -> ConnectionState.CONNECTED
    ConnectionStatus.RECONNECTING -> ConnectionState.RECONNECTING
    ConnectionStatus.FAILED -> ConnectionState.FAILED
}

internal fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
