package com.voidmsg.core.tor

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.os.Build
import android.os.IBinder
import com.voidmsg.core.common.SecureLog
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import net.freehaven.tor.control.TorControlConnection
import org.torproject.jni.TorService
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Real Tor integration (architecture 03 §3.1) over info.guardianproject:tor-android.
 * Runs [TorService] (the tor binary), tracks bootstrap via the control port, and on
 * STATUS_ON publishes a v3 hidden service with `ADD_ONION` — tor mints the service
 * key and we read the onion back. Outbound is via the SOCKS port.
 *
 * Deviation from D13: the onion is NOT derived from the device Ed25519 identity; tor
 * owns the hidden-service key. Anti-MITM still holds — the handshake signs the
 * ephemeral with the identity key and the peer pins it (TOFU), see HandshakeEngine.
 *
 * The onion is session-ephemeral for now (re-minted each run); persistence of the HS
 * private key is a later refinement.
 */
@Singleton
class TorManager @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val hsKeyStore: HsKeyStore,
) {
    companion object {
        const val HS_VIRTUAL_PORT = 9931
        const val HS_LOCAL_PORT = 9931
        private const val TAG = "TorManager"
    }

    private val _state = MutableStateFlow<TorStatus>(TorStatus.Stopped)
    val state: StateFlow<TorStatus> = _state.asStateFlow()

    @Volatile var onionAddress: String? = null; private set
    @Volatile var socksPort: Int = 9050; private set
    val hiddenServiceLocalPort: Int get() = HS_LOCAL_PORT

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var torService: TorService? = null
    @Volatile private var bound = false

    private val statusReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            val status = intent.getStringExtra(TorService.EXTRA_STATUS)
            SecureLog.i(TAG, "TorService status: $status")
            when (status) {
                TorService.STATUS_STARTING -> _state.value = TorStatus.Bootstrapping(5, "starting")
                TorService.STATUS_ON -> onTorOn()
                TorService.STATUS_OFF, TorService.STATUS_STOPPING ->
                    if (_state.value !is TorStatus.Connected) _state.value = TorStatus.Bootstrapping(10, "starting")
            }
        }
    }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            torService = (binder as? TorService.LocalBinder)?.getService()
            socksPort = torService?.socksPort?.takeIf { it > 0 } ?: TorService.socksPort.takeIf { it > 0 } ?: 9050
        }
        override fun onServiceDisconnected(name: ComponentName?) {
            torService = null
        }
    }

    fun start() {
        when (_state.value) {
            is TorStatus.Connected, is TorStatus.Starting, is TorStatus.Bootstrapping -> return
            else -> {
                _state.value = TorStatus.Starting
                SecureLog.i(TAG, "tor start requested")
                registerStatusReceiver()
                val intent = Intent(context, TorService::class.java)
                context.startService(intent)
                context.bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
                bound = true
                rampProgress()
            }
        }
    }

    private fun registerStatusReceiver() {
        val filter = IntentFilter(TorService.ACTION_STATUS)
        // API 34+ requires an explicit export flag for runtime receivers.
        if (Build.VERSION.SDK_INT >= 33) {
            context.registerReceiver(statusReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            context.registerReceiver(statusReceiver, filter)
        }
    }

    /**
     * Cosmetic bootstrap ramp for the UI (real tor doesn't stream a clean 0-100 to us
     * without contending on the control port). Climbs toward 95% while STARTING; the
     * STATUS_ON broadcast jumps to Connected. Guarded by a hard timeout → Failed.
     */
    private fun rampProgress() {
        scope.launch {
            val deadline = System.currentTimeMillis() + 120_000
            var p = 5
            var tick = 0
            while (System.currentTimeMillis() < deadline) {
                delay(1500)
                if (_state.value is TorStatus.Connected) return@launch
                if (_state.value is TorStatus.Failed) return@launch
                // diagnostic: read real bootstrap phase every ~6s
                if (tick++ % 4 == 0) {
                    torService?.torControlConnection?.let { c ->
                        runCatching { c.getInfo("status/bootstrap-phase") }.getOrNull()
                            ?.let { SecureLog.i(TAG, "bootstrap-phase: $it") }
                    }
                }
                if (p < 95) p += 3
                if (_state.value is TorStatus.Starting || _state.value is TorStatus.Bootstrapping) {
                    _state.value = TorStatus.Bootstrapping(p, "establishing circuit")
                }
            }
            if (_state.value !is TorStatus.Connected) onFailed("bootstrap timeout")
        }
    }

    private val onServiceOnLock = Any()
    private fun onTorOn() {
        synchronized(onServiceOnLock) {
            if (_state.value is TorStatus.Connected) return
            scope.launch {
                SecureLog.i(TAG, "STATUS_ON — obtaining control + publishing HS")
                val control = awaitControl() ?: run { onFailed("no control connection"); return@launch }
                socksPort = torService?.socksPort?.takeIf { it > 0 } ?: socksPort
                SecureLog.i(TAG, "control ok, socks=$socksPort, addOnion…")
                val onion = runCatching { publishHiddenService(control) }
                    .onFailure { SecureLog.w(TAG, "addOnion error: ${it.message}") }
                    .getOrNull()
                if (onion == null) {
                    onFailed("hidden service publish failed")
                } else {
                    onionAddress = onion
                    SecureLog.i(TAG, "tor connected, hs published: $onion") // onion is public
                    _state.value = TorStatus.Connected
                }
            }
        }
    }

    private suspend fun awaitControl(): TorControlConnection? {
        repeat(30) {
            torService?.torControlConnection?.let { return it }
            delay(500)
        }
        return null
    }

    /**
     * ADD_ONION — reuse the persisted HS key if present (stable onion across
     * restarts), otherwise mint a new v3 key and persist it. Returns the onion.
     */
    private fun publishHiddenService(control: TorControlConnection): String {
        val ports = mapOf(HS_VIRTUAL_PORT to "127.0.0.1:$HS_LOCAL_PORT")
        val stored = hsKeyStore.loadHsKey()
        // jtorctl addOnion(key, ports, discardPK, detach): discardPK=false so Tor
        // RETURNS the freshly-minted private key (we must persist it); detach=false so
        // the HS is bound to this control connection — on each boot we re-add from the
        // stored key, which keeps the onion stable without stale-onion collisions.
        val result = if (stored != null) {
            control.addOnion(stored, ports, false, false) // re-add persisted key
        } else {
            control.addOnion("NEW:ED25519-V3", ports, false, false) // mint, return PK to persist
        }
        SecureLog.i(TAG, "addOnion reply keys: ${result.keys} (reused=${stored != null})")
        val serviceId = result["onionAddress"]
            ?: result["ServiceID"]
            ?: error("no onion in ADD_ONION reply; keys=${result.keys}")
        if (stored == null) {
            // jtorctl returns the private key under "onionPrivKey" (value already
            // "ED25519-V3:base64…"). Persist it so the onion is stable across restarts.
            val privKey = result["onionPrivKey"]
            if (privKey != null && privKey.contains(":")) {
                hsKeyStore.saveHsKey(privKey)
                SecureLog.i(TAG, "persisted new HS key (stable onion)")
            } else {
                SecureLog.w(TAG, "no onionPrivKey in reply — onion will not persist; keys=${result.keys}")
            }
        }
        return if (serviceId.endsWith(".onion")) serviceId else "$serviceId.onion"
    }

    fun onFailed(reason: String) {
        _state.value = TorStatus.Failed(reason)
        SecureLog.w(TAG, "tor failed: $reason")
    }

    fun restart() {
        stop()
        _state.value = TorStatus.Stopped
        start()
    }

    fun stop() {
        onionAddress = null
        runCatching { if (bound) { context.unbindService(serviceConnection); bound = false } }
        runCatching { context.unregisterReceiver(statusReceiver) }
        runCatching { context.startService(Intent(context, TorService::class.java).setAction(TorService.ACTION_STOP)) }
        _state.value = TorStatus.Stopped
    }
}
