package com.voidmsg

import com.voidmsg.core.data.network.NetworkDelegateImpl
import com.voidmsg.core.network.ConnectionManager
import com.voidmsg.core.tor.TorManager
import com.voidmsg.core.tor.TorStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Wires the transport to the data layer and starts the inbound listener once Tor is
 * connected (its hidden service is then published and forwarding to the local port).
 */
@Singleton
class NetworkBootstrap @Inject constructor(
    private val connectionManager: ConnectionManager,
    private val delegate: NetworkDelegateImpl,
    private val torManager: TorManager,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile private var started = false

    fun start() {
        if (started) return
        started = true
        connectionManager.setDelegate(delegate)
        scope.launch {
            torManager.state.collect { status ->
                if (status is TorStatus.Connected) connectionManager.startListener()
            }
        }
    }
}
