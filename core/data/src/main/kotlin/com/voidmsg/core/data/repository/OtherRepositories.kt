package com.voidmsg.core.data.repository

import com.voidmsg.core.common.DispatcherProvider
import com.voidmsg.core.common.VoidError
import com.voidmsg.core.common.VoidResult
import com.voidmsg.core.database.dao.ChatPeerDao
import com.voidmsg.core.domain.model.ConnectionState
import com.voidmsg.core.domain.model.TorState
import com.voidmsg.core.domain.repository.ConnectionRepository
import com.voidmsg.core.domain.repository.SettingsRepository
import com.voidmsg.core.domain.repository.TorRepository
import com.voidmsg.core.network.ConnectionManager
import com.voidmsg.core.tor.TorManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ConnectionRepositoryImpl @Inject constructor(
    private val connectionManager: ConnectionManager,
    private val chatPeerDao: ChatPeerDao,
    private val dispatchers: DispatcherProvider,
) : ConnectionRepository {

    override fun observeConnectionState(chatId: ByteArray): Flow<ConnectionState> =
        connectionManager.observeState(chatId).map { it.toDomain() }

    override suspend fun connect(chatId: ByteArray): VoidResult<Unit> {
        val peer = withContext(dispatchers.io) { chatPeerDao.getPeer(chatId) }
            ?: return VoidResult.Err(VoidError.NetworkError(VoidError.NetworkError.Type.ConnectFailed))
        // Reconnect: no code (peer already pinned); creator side has no peer onion → skip.
        if (peer.peer_onion_address.isNotBlank()) {
            connectionManager.connect(chatId, peer.peer_onion_address, code = "", myDisplayName = "")
        }
        return VoidResult.Ok(Unit)
    }

    override suspend fun disconnect(chatId: ByteArray): VoidResult<Unit> {
        connectionManager.disconnect(chatId)
        return VoidResult.Ok(Unit)
    }
}

@Singleton
class TorRepositoryImpl @Inject constructor(
    private val torManager: TorManager,
) : TorRepository {

    override fun observeTorState(): Flow<TorState> = torManager.state.map { it.toDomain() }

    override suspend fun restart(): VoidResult<Unit> {
        torManager.restart()
        return VoidResult.Ok(Unit)
    }

    override fun getOnionAddress(): String? = torManager.onionAddress
}

@Singleton
class SettingsRepositoryImpl @Inject constructor(
    private val torManager: TorManager,
) : SettingsRepository {

    override fun getOnionAddress(): String? = torManager.onionAddress

    // Donate addresses are static app constants (TZ #01 settings screen).
    override fun getDonateMonero(): String =
        "44AFFq5kSiGBoZ4NMDwYtN18obc8AemS33DBLWs3H7otXft3XjrpDtQGv7SqSsaBYBb98uNbr2VBBEt7f2wfn3RVGQBEP3A"

    override fun getDonateBitcoin(): String = "bc1qar0srrr7xfkvy5l643lydnw9re59gtzzwf5mdq"
}
