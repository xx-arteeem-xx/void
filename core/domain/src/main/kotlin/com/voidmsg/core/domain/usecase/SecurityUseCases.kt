package com.voidmsg.core.domain.usecase

import com.voidmsg.core.common.SecureMemory
import com.voidmsg.core.common.VoidConstants
import com.voidmsg.core.common.VoidResult
import com.voidmsg.core.common.map
import com.voidmsg.core.domain.model.LockTimeout
import com.voidmsg.core.domain.model.UnlockResult
import com.voidmsg.core.domain.repository.SessionRepository
import javax.inject.Inject

/** Setup step 1: generate identity (Ed25519) + master key. Not yet PIN-protected. */
class GenerateMasterKeyUseCase @Inject constructor(
    private val session: SessionRepository,
) {
    suspend operator fun invoke(): VoidResult<Unit> = session.generateIdentityAndMasterKey()
}

/** Setup step 2: protect the master key with a PIN (Argon2id KEK). */
class SetupPinUseCase @Inject constructor(
    private val session: SessionRepository,
) {
    suspend operator fun invoke(pin: CharArray): VoidResult<Unit> = session.setupPin(pin)
}

/**
 * Unlock with PIN. Owns the attempt-counter FSM (architecture 03 §3.3):
 * wrong attempt → increment; 3rd/6th/9th → cooldown(30s); 10th → permanent lock;
 * otherwise WrongPin(attemptsLeft). Correct → reset counter + Success (the key is
 * loaded into the holder by the repository). The 30s cooldown countdown itself is
 * a ViewModel concern; this returns the initial remaining seconds.
 */
class UnlockWithPinUseCase @Inject constructor(
    private val session: SessionRepository,
) {
    suspend operator fun invoke(pin: CharArray): VoidResult<UnlockResult> {
        val attempts = session.getFailedAttempts()
        if (attempts >= VoidConstants.MAX_WRONG_ATTEMPTS) {
            return VoidResult.Ok(UnlockResult.PermanentlyLocked)
        }
        return when (val verified = session.verifyPinAndLoadKey(pin)) {
            is VoidResult.Err -> verified
            is VoidResult.Ok -> {
                if (verified.value) {
                    session.resetFailedAttempts()
                    VoidResult.Ok(UnlockResult.Success)
                } else {
                    val n = session.incrementFailedAttempts()
                    VoidResult.Ok(
                        when {
                            n >= VoidConstants.MAX_WRONG_ATTEMPTS -> UnlockResult.PermanentlyLocked
                            n % VoidConstants.COOLDOWN_TRIGGER_EVERY == 0 ->
                                UnlockResult.Cooldown((VoidConstants.COOLDOWN_MS / 1000).toInt())
                            else -> UnlockResult.WrongPin(VoidConstants.MAX_WRONG_ATTEMPTS - n)
                        }
                    )
                }
            }
        }
    }
}

/**
 * Lock the app now — wipe the master key (Arrays.fill) synchronously. Best-effort,
 * never fails (architecture 03 §3.2, 07 §7.1).
 */
class LockAppUseCase @Inject constructor(
    private val session: SessionRepository,
) {
    operator fun invoke() = session.lock()
}

class ChangePinUseCase @Inject constructor(
    private val session: SessionRepository,
) {
    suspend operator fun invoke(oldPin: CharArray, newPin: CharArray): VoidResult<Unit> =
        session.changePin(oldPin, newPin)
}

class SetLockTimeoutUseCase @Inject constructor(
    private val session: SessionRepository,
) {
    suspend operator fun invoke(timeout: LockTimeout): VoidResult<Unit> =
        session.setLockTimeout(timeout)
}
