package com.voidmsg.core.network

/**
 * Connection FSM state (architecture 03 §3.4), owned by [ConnectionManager] per
 * chatId. core:network depends only on common/protocol/tor, so this is
 * network-local; core:data maps it to the domain ConnectionState.
 */
enum class ConnectionStatus {
    DISCONNECTED, CONNECTING, HANDSHAKING, CONNECTED, RECONNECTING, FAILED
}
