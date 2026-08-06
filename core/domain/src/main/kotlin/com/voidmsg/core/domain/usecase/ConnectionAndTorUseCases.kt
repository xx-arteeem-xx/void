package com.voidmsg.core.domain.usecase

import com.voidmsg.core.common.VoidResult
import com.voidmsg.core.domain.model.ConnectionState
import com.voidmsg.core.domain.model.NetworkState
import com.voidmsg.core.domain.model.TorState
import com.voidmsg.core.domain.repository.ConnectionRepository
import com.voidmsg.core.domain.repository.NetworkRepository
import com.voidmsg.core.domain.repository.TorRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

// --- Connection ---

class ConnectToPeerUseCase @Inject constructor(
    private val connections: ConnectionRepository,
) {
    suspend operator fun invoke(chatId: ByteArray): VoidResult<Unit> = connections.connect(chatId)
}

class DisconnectFromPeerUseCase @Inject constructor(
    private val connections: ConnectionRepository,
) {
    suspend operator fun invoke(chatId: ByteArray): VoidResult<Unit> = connections.disconnect(chatId)
}

class ObserveConnectionStateUseCase @Inject constructor(
    private val connections: ConnectionRepository,
) {
    operator fun invoke(chatId: ByteArray): Flow<ConnectionState> =
        connections.observeConnectionState(chatId)
}

// --- Tor ---

class GetTorStatusUseCase @Inject constructor(
    private val tor: TorRepository,
) {
    operator fun invoke(): Flow<TorState> = tor.observeTorState()
}

class RestartTorUseCase @Inject constructor(
    private val tor: TorRepository,
) {
    suspend operator fun invoke(): VoidResult<Unit> = tor.restart()
}

/** This device's onion address to share for pairing (direct-onion model). */
class GetMyAddressUseCase @Inject constructor(
    private val tor: TorRepository,
) {
    operator fun invoke(): String? = tor.getOnionAddress()
}

// --- Network (wifi / vpn indicators) ---

class GetNetworkStatusUseCase @Inject constructor(
    private val network: NetworkRepository,
) {
    operator fun invoke(): Flow<NetworkState> = network.observeNetwork()
}
