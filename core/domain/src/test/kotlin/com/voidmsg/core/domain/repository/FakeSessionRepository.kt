package com.voidmsg.core.domain.repository

import com.voidmsg.core.common.SecureMemory
import com.voidmsg.core.common.VoidResult
import com.voidmsg.core.domain.model.DeviceIdentity
import com.voidmsg.core.domain.model.LockTimeout

/** In-memory fake for pure-JVM use-case tests. */
class FakeSessionRepository(
    private val correctPin: String,
    var failedAttempts: Int = 0,
) : SessionRepository {

    var keyLoaded: Boolean = false
        private set
    var verifyCalled: Boolean = false
        private set
    private var lockTimeout: LockTimeout = LockTimeout.SEC_30

    private fun matches(pin: CharArray): Boolean = String(pin) == correctPin

    override suspend fun isSetupComplete(): Boolean = true
    override suspend fun generateIdentityAndMasterKey(): VoidResult<Unit> = VoidResult.Ok(Unit)
    override suspend fun setupPin(pin: CharArray): VoidResult<Unit> = VoidResult.Ok(Unit)

    override suspend fun verifyPinAndLoadKey(pin: CharArray): VoidResult<Boolean> {
        verifyCalled = true
        val ok = matches(pin)
        if (ok) keyLoaded = true
        return VoidResult.Ok(ok)
    }

    override suspend fun changePin(oldPin: CharArray, newPin: CharArray): VoidResult<Unit> =
        if (matches(oldPin)) VoidResult.Ok(Unit)
        else VoidResult.Err(com.voidmsg.core.common.VoidError.AuthError(com.voidmsg.core.common.VoidError.AuthError.Type.WrongPin))

    override suspend fun getFailedAttempts(): Int = failedAttempts
    override suspend fun incrementFailedAttempts(): Int = ++failedAttempts
    override suspend fun resetFailedAttempts() { failedAttempts = 0 }

    override suspend fun getLockTimeout(): LockTimeout = lockTimeout
    override suspend fun setLockTimeout(timeout: LockTimeout): VoidResult<Unit> {
        lockTimeout = timeout
        return VoidResult.Ok(Unit)
    }

    override fun lock() { keyLoaded = false }
    override fun isUnlocked(): Boolean = keyLoaded

    override suspend fun getDeviceIdentity(): VoidResult<DeviceIdentity> =
        VoidResult.Ok(DeviceIdentity("test.onion", ByteArray(32)))
}
