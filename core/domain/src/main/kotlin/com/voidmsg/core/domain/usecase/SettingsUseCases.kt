package com.voidmsg.core.domain.usecase

import com.voidmsg.core.common.VoidResult
import com.voidmsg.core.domain.model.DeviceIdentity
import com.voidmsg.core.domain.model.LockTimeout
import com.voidmsg.core.domain.repository.SessionRepository
import com.voidmsg.core.domain.repository.SettingsRepository
import javax.inject.Inject

/** This device's onion + identity for the settings screen. */
class GetDeviceIdentityUseCase @Inject constructor(
    private val session: SessionRepository,
) {
    suspend operator fun invoke(): VoidResult<DeviceIdentity> = session.getDeviceIdentity()
}

/** Current auto-lock timeout for the settings selector. */
class GetLockTimeoutUseCase @Inject constructor(
    private val session: SessionRepository,
) {
    suspend operator fun invoke(): LockTimeout = session.getLockTimeout()
}

/** Static donate addresses (TZ #01 settings). */
data class DonateInfo(val monero: String, val bitcoin: String)

class GetDonateInfoUseCase @Inject constructor(
    private val settings: SettingsRepository,
) {
    operator fun invoke(): DonateInfo = DonateInfo(settings.getDonateMonero(), settings.getDonateBitcoin())
}
