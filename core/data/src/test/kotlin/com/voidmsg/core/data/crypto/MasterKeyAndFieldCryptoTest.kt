package com.voidmsg.core.data.crypto

import com.voidmsg.core.common.Argon2Params
import com.voidmsg.core.crypto.CryptoEngine
import com.voidmsg.core.crypto.MasterKeyHolder
import java.security.SecureRandom
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MasterKeyAndFieldCryptoTest {

    private val crypto = CryptoEngine(SecureRandom())
    // fast params for tests
    private val params = Argon2Params(memoryKb = 8_192, iterations = 2, parallelism = 1, outputLength = 32)

    @Test
    fun `protect then unlock with correct pin recovers master key`() {
        val mkc = MasterKeyCrypto(crypto)
        val masterKey = crypto.generateSecureRandom(32)
        val protectedKey = mkc.protect(masterKey, "1234".toCharArray(), params)
        val recovered = mkc.unlock(protectedKey.encMasterKey, protectedKey.salt, protectedKey.params, protectedKey.verifier, "1234".toCharArray())
        assertNotNull(recovered)
        assertContentEquals(masterKey, recovered)
    }

    @Test
    fun `unlock with wrong pin returns null without decrypting`() {
        val mkc = MasterKeyCrypto(crypto)
        val masterKey = crypto.generateSecureRandom(32)
        val p = mkc.protect(masterKey, "1234".toCharArray(), params)
        assertNull(mkc.unlock(p.encMasterKey, p.salt, p.params, p.verifier, "0000".toCharArray()))
    }

    @Test
    fun `field encrypt roundtrips when unlocked and blob differs from plaintext`() {
        val holder = MasterKeyHolder().apply { set(crypto.generateSecureRandom(32)) }
        val field = FieldCrypto(crypto, holder)
        val name = "Alice".toByteArray()
        val blob = field.encrypt(name)
        assertNotNull(blob)
        assertTrue(blob.size >= 12 + 16, "blob = nonce(12) + ct + tag(16)")
        assertContentEquals(name, field.decrypt(blob))
    }

    @Test
    fun `field crypto returns null when locked`() {
        val holder = MasterKeyHolder() // locked
        val field = FieldCrypto(crypto, holder)
        assertNull(field.encrypt("x".toByteArray()))
        assertNull(field.decrypt(ByteArray(40)))
    }

    @Test
    fun `field decrypt fails after wipe (relock)`() {
        val holder = MasterKeyHolder().apply { set(crypto.generateSecureRandom(32)) }
        val field = FieldCrypto(crypto, holder)
        val blob = field.encrypt("secret".toByteArray())!!
        holder.wipe()
        assertNull(field.decrypt(blob), "cannot decrypt once master key wiped")
    }

    @Test
    fun `two field encryptions of same plaintext differ (random nonce)`() {
        val holder = MasterKeyHolder().apply { set(crypto.generateSecureRandom(32)) }
        val field = FieldCrypto(crypto, holder)
        val a = field.encrypt("same".toByteArray())!!
        val b = field.encrypt("same".toByteArray())!!
        assertTrue(!a.contentEquals(b), "nonce randomization → distinct blobs")
    }
}
