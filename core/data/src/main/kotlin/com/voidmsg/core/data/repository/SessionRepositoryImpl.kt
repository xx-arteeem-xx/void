package com.voidmsg.core.data.repository

import com.voidmsg.core.common.Argon2Params
import com.voidmsg.core.common.DispatcherProvider
import com.voidmsg.core.common.SecureMemory
import com.voidmsg.core.common.VoidError
import com.voidmsg.core.common.VoidResult
import com.voidmsg.core.crypto.CryptoEngine
import com.voidmsg.core.crypto.MasterKeyHolder
import com.voidmsg.core.data.crypto.MasterKeyCrypto
import com.voidmsg.core.database.dao.DeviceConfigDao
import com.voidmsg.core.database.entity.DeviceConfigEntity
import com.voidmsg.core.domain.model.DeviceIdentity
import com.voidmsg.core.domain.model.LockTimeout
import com.voidmsg.core.domain.repository.SessionRepository
import com.voidmsg.core.keystore.KeystoreManager
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Identity/session/lock repository — implements flows 4.1 (setup) and 4.2 (unlock)
 * of the architecture. The master-key crypto uses the verified [MasterKeyCrypto];
 * the attempt-counter FSM lives in the use case, this only persists the counter.
 */
@Singleton
class SessionRepositoryImpl @Inject constructor(
    private val deviceConfigDao: DeviceConfigDao,
    private val keystore: KeystoreManager,
    private val crypto: CryptoEngine,
    private val masterKeyCrypto: MasterKeyCrypto,
    private val masterKeyHolder: MasterKeyHolder,
    private val dispatchers: DispatcherProvider,
) : SessionRepository {

    // transient setup state (between generate and setupPin)
    private var setupIdentityPriv: ByteArray? = null
    private var setupIdentityPub: ByteArray? = null
    private var setupOnion: String? = null

    override suspend fun isSetupComplete(): Boolean =
        withContext(dispatchers.io) { deviceConfigDao.exists() }

    override suspend fun generateIdentityAndMasterKey(): VoidResult<Unit> = try {
        withContext(dispatchers.default) {
            val identity = crypto.generateEd25519KeyPair()
            val masterKey = crypto.generateSecureRandom(32)
            masterKeyHolder.set(masterKey) // set() wipes the passed array
            setupIdentityPriv = identity.privateKey
            setupIdentityPub = identity.publicKey
            setupOnion = crypto.deriveV3Onion(identity.publicKey)
        }
        VoidResult.Ok(Unit)
    } catch (e: Exception) {
        VoidResult.Err(VoidError.CryptoError(VoidError.CryptoError.Type.RandomFailure, e))
    }

    override suspend fun setupPin(pin: CharArray): VoidResult<Unit> {
        val priv = setupIdentityPriv ?: return VoidResult.Err(VoidError.AuthError(VoidError.AuthError.Type.NotSetUp))
        val pub = setupIdentityPub ?: return VoidResult.Err(VoidError.AuthError(VoidError.AuthError.Type.NotSetUp))
        val onion = setupOnion ?: return VoidResult.Err(VoidError.AuthError(VoidError.AuthError.Type.NotSetUp))
        return try {
            var protectedKey: MasterKeyCrypto.Protected? = null
            val unlocked = masterKeyHolder.withKey { mk ->
                protectedKey = masterKeyCrypto.protect(mk, pin, Argon2Params())
            }
            if (!unlocked || protectedKey == null) {
                return VoidResult.Err(VoidError.AuthError(VoidError.AuthError.Type.NotSetUp))
            }
            val p = protectedKey!!
            val wrappedPriv = withContext(dispatchers.io) { keystore.wrapIdentityKey(priv) }
            val entity = DeviceConfigEntity(
                id = 0,
                onion_address = onion,
                ed25519_pub = pub,
                wrapped_identity_priv = wrappedPriv,
                encrypted_master_key = p.encMasterKey,
                argon2_salt = p.salt,
                argon2_params = p.params.serialize(),
                pin_verifier = p.verifier,
                failed_attempts = 0,
                lock_timeout_sec = LockTimeout.SEC_30.seconds,
                created_at = System.currentTimeMillis(),
            )
            withContext(dispatchers.io) { deviceConfigDao.upsert(entity) }
            clearSetupState()
            SecureMemory.wipe(pin)
            VoidResult.Ok(Unit)
        } catch (e: Exception) {
            VoidResult.Err(VoidError.CryptoError(VoidError.CryptoError.Type.KdfFailure, e))
        }
    }

    override suspend fun verifyPinAndLoadKey(pin: CharArray): VoidResult<Boolean> {
        val config = withContext(dispatchers.io) { deviceConfigDao.get() }
            ?: return VoidResult.Err(VoidError.AuthError(VoidError.AuthError.Type.NotSetUp))
        return try {
            val masterKey = withContext(dispatchers.default) {
                masterKeyCrypto.unlock(
                    encMasterKey = config.encrypted_master_key,
                    salt = config.argon2_salt,
                    params = Argon2Params.parse(config.argon2_params),
                    verifier = config.pin_verifier,
                    pin = pin,
                )
            }
            if (masterKey == null) {
                VoidResult.Ok(false)
            } else {
                masterKeyHolder.set(masterKey) // wipes masterKey after cloning
                VoidResult.Ok(true)
            }
        } catch (e: Exception) {
            VoidResult.Err(VoidError.CryptoError(VoidError.CryptoError.Type.KdfFailure, e))
        } finally {
            SecureMemory.wipe(pin)
        }
    }

    override suspend fun changePin(oldPin: CharArray, newPin: CharArray): VoidResult<Unit> {
        val config = withContext(dispatchers.io) { deviceConfigDao.get() }
            ?: return VoidResult.Err(VoidError.AuthError(VoidError.AuthError.Type.NotSetUp))
        return try {
            val masterKey = withContext(dispatchers.default) {
                masterKeyCrypto.unlock(
                    config.encrypted_master_key, config.argon2_salt,
                    Argon2Params.parse(config.argon2_params), config.pin_verifier, oldPin,
                )
            } ?: return VoidResult.Err(VoidError.AuthError(VoidError.AuthError.Type.WrongPin))
            val reprotected = withContext(dispatchers.default) {
                masterKeyCrypto.protect(masterKey, newPin, Argon2Params())
            }
            SecureMemory.wipe(masterKey)
            withContext(dispatchers.io) {
                deviceConfigDao.updatePinProtection(
                    reprotected.encMasterKey, reprotected.salt,
                    reprotected.params.serialize(), reprotected.verifier,
                )
            }
            VoidResult.Ok(Unit)
        } catch (e: Exception) {
            VoidResult.Err(VoidError.CryptoError(VoidError.CryptoError.Type.KdfFailure, e))
        } finally {
            SecureMemory.wipe(oldPin)
            SecureMemory.wipe(newPin)
        }
    }

    override suspend fun getFailedAttempts(): Int =
        withContext(dispatchers.io) { deviceConfigDao.getFailedAttempts() ?: 0 }

    override suspend fun incrementFailedAttempts(): Int = withContext(dispatchers.io) {
        val next = (deviceConfigDao.getFailedAttempts() ?: 0) + 1
        deviceConfigDao.updateFailedAttempts(next)
        next
    }

    override suspend fun resetFailedAttempts() =
        withContext(dispatchers.io) { deviceConfigDao.updateFailedAttempts(0) }

    override suspend fun getLockTimeout(): LockTimeout = withContext(dispatchers.io) {
        LockTimeout.fromSeconds(deviceConfigDao.get()?.lock_timeout_sec ?: LockTimeout.SEC_30.seconds)
    }

    override suspend fun setLockTimeout(timeout: LockTimeout): VoidResult<Unit> = try {
        withContext(dispatchers.io) { deviceConfigDao.updateLockTimeout(timeout.seconds) }
        VoidResult.Ok(Unit)
    } catch (e: Exception) {
        VoidResult.Err(VoidError.DbError(VoidError.DbError.Type.WriteFailed, e))
    }

    override fun lock() = masterKeyHolder.wipe()
    override fun isUnlocked(): Boolean = masterKeyHolder.isUnlocked()

    override suspend fun getDeviceIdentity(): VoidResult<DeviceIdentity> {
        val config = withContext(dispatchers.io) { deviceConfigDao.get() }
            ?: return VoidResult.Err(VoidError.AuthError(VoidError.AuthError.Type.NotSetUp))
        return VoidResult.Ok(DeviceIdentity(config.onion_address, config.ed25519_pub))
    }

    private fun clearSetupState() {
        setupIdentityPriv?.let { SecureMemory.wipe(it) }
        setupIdentityPriv = null
        setupIdentityPub = null
        setupOnion = null
    }
}
