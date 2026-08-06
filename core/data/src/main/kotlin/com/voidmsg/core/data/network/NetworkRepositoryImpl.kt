package com.voidmsg.core.data.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import com.voidmsg.core.domain.model.NetworkState
import com.voidmsg.core.domain.repository.NetworkRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Live wifi/vpn state from [ConnectivityManager] for the header indicators. Recomputes
 * on every network callback by scanning all active networks (a VPN is a separate network
 * layered over the underlying transport, so both wifi and vpn can be true at once).
 */
@Singleton
class NetworkRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
) : NetworkRepository {

    private val cm = context.getSystemService(ConnectivityManager::class.java)

    private fun snapshot(): NetworkState {
        var internet = false
        var vpn = false
        cm?.allNetworks?.forEach { n ->
            val caps = cm.getNetworkCapabilities(n) ?: return@forEach
            // "green = has internet": any non-VPN transport that offers internet (wifi or mobile)
            if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
            ) {
                internet = true
            }
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) vpn = true
        }
        return NetworkState(internet = internet, vpn = vpn)
    }

    override fun observeNetwork(): Flow<NetworkState> = callbackFlow {
        trySend(snapshot())
        val callback = object : ConnectivityManager.NetworkCallback() {
            private fun push() { trySend(snapshot()) }
            override fun onAvailable(network: Network) = push()
            override fun onLost(network: Network) = push()
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = push()
        }
        // Remove the default NOT_VPN requirement so the callback also fires for VPN
        // networks (otherwise VPN up/down wouldn't trigger a recompute).
        val request = NetworkRequest.Builder()
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        cm?.registerNetworkCallback(request, callback)
        awaitClose { runCatching { cm?.unregisterNetworkCallback(callback) } }
    }.distinctUntilChanged()
}
