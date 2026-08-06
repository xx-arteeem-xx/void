package com.voidmsg

import com.voidmsg.core.data.network.NetworkDelegateImpl
import com.voidmsg.core.network.ConnectionManager
import com.voidmsg.core.network.ConnectionStatus
import com.voidmsg.core.tor.TorManager
import com.voidmsg.core.tor.TorStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Wires the transport to the data layer, starts the inbound listener once Tor is
 * connected, and runs a background auto-reconnect loop so a peer coming back online is
 * detected quickly without needing the chat screen open.
 *
 * Reconnect is joiner-side only by construction: only the joiner stored the peer onion
 * (the creator's `peer_onion_address` is always empty — Tor HS never exposes a client
 * onion). That is sufficient for both roles: the joiner's continuous re-dial reconnects
 * the instant the creator's onion is reachable again. Offline is a socket break (instant);
 * online is a Tor onion rendezvous, so it lands in ~15-30s, not instantly.
 */
@Singleton
class NetworkBootstrap @Inject constructor(
    private val connectionManager: ConnectionManager,
    private val delegate: NetworkDelegateImpl,
    private val torManager: TorManager,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile private var started = false
    @Volatile private var reconnectStarted = false
    @Volatile private var torRetryScheduled = false

    fun start() {
        if (started) return
        started = true
        connectionManager.setDelegate(delegate)
        scope.launch {
            torManager.state.collect { status ->
                when (status) {
                    is TorStatus.Connected -> {
                        connectionManager.startListener()
                        ensureReconnectLoop()
                    }
                    is TorStatus.Failed -> scheduleTorRetry()
                    else -> Unit
                }
            }
        }
    }

    /** Keep Tor alive in the background: on failure, retry after a delay until connected. */
    private fun scheduleTorRetry() {
        if (torRetryScheduled) return
        torRetryScheduled = true
        scope.launch {
            delay(TOR_RETRY_MS)
            torRetryScheduled = false
            if (torManager.state.value !is TorStatus.Connected) torManager.restart()
        }
    }

    /** Idempotent: dials every dialable chat that isn't already connected, on an interval. */
    private fun ensureReconnectLoop() {
        if (reconnectStarted) return
        reconnectStarted = true
        scope.launch {
            while (true) {
                if (torManager.state.value is TorStatus.Connected) {
                    runCatching {
                        val states = connectionManager.allStates.value
                        delegate.reconnectTargets().forEach { (chatId, onion) ->
                            val hex = chatId.joinToString("") { "%02x".format(it) }
                            val st = states[hex]
                            // attempt only when idle; connect()'s in-flight guard makes
                            // a concurrent tick a no-op, so this is just an optimization.
                            if (st == null || st == ConnectionStatus.DISCONNECTED || st == ConnectionStatus.FAILED) {
                                launch { connectionManager.connect(chatId, onion, code = "", myDisplayName = "") }
                            }
                        }
                    }
                }
                delay(RECONNECT_INTERVAL_MS)
            }
        }
    }

    companion object {
        private const val RECONNECT_INTERVAL_MS = 12_000L
        private const val TOR_RETRY_MS = 10_000L
    }
}
