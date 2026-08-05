package com.voidmsg.core.tor

/**
 * Tor FSM state owned by [TorManager] (architecture 03 §3.1). core:tor depends only
 * on core:common, so this is tor-local; core:data maps it to the domain TorState.
 */
sealed class TorStatus {
    data object Stopped : TorStatus()
    data object Starting : TorStatus()
    data class Bootstrapping(val progress: Int, val message: String) : TorStatus()
    data object Connected : TorStatus()
    data class Failed(val reason: String) : TorStatus()
}
