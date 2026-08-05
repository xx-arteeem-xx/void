package com.voidmsg.core.domain.usecase

import com.voidmsg.core.common.VoidResult
import com.voidmsg.core.domain.model.UnlockResult
import com.voidmsg.core.domain.repository.FakeSessionRepository
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class UnlockWithPinUseCaseTest {

    private fun pin(s: String) = s.toCharArray()

    @Test
    fun `correct pin unlocks and resets counter`() = runTest {
        val repo = FakeSessionRepository(correctPin = "1234", failedAttempts = 2)
        val result = UnlockWithPinUseCase(repo)(pin("1234"))
        assertIs<VoidResult.Ok<UnlockResult>>(result)
        assertEquals(UnlockResult.Success, result.value)
        assertTrue(repo.keyLoaded)
        assertEquals(0, repo.failedAttempts, "counter resets on success")
    }

    @Test
    fun `first wrong pin returns WrongPin with attempts left`() = runTest {
        val repo = FakeSessionRepository(correctPin = "1234", failedAttempts = 0)
        val result = UnlockWithPinUseCase(repo)(pin("0000"))
        assertIs<VoidResult.Ok<UnlockResult>>(result)
        assertEquals(UnlockResult.WrongPin(attemptsLeft = 9), result.value)
        assertEquals(1, repo.failedAttempts)
        assertTrue(!repo.keyLoaded)
    }

    @Test
    fun `third wrong attempt triggers 30s cooldown`() = runTest {
        val repo = FakeSessionRepository(correctPin = "1234", failedAttempts = 2)
        val result = UnlockWithPinUseCase(repo)(pin("0000"))
        assertEquals(VoidResult.Ok(UnlockResult.Cooldown(30)), result)
        assertEquals(3, repo.failedAttempts)
    }

    @Test
    fun `sixth and ninth wrong attempts also cooldown`() = runTest {
        for (prior in intArrayOf(5, 8)) {
            val repo = FakeSessionRepository(correctPin = "1234", failedAttempts = prior)
            val result = UnlockWithPinUseCase(repo)(pin("0000"))
            assertEquals(VoidResult.Ok(UnlockResult.Cooldown(30)), result, "prior=$prior")
        }
    }

    @Test
    fun `tenth wrong attempt permanently locks`() = runTest {
        val repo = FakeSessionRepository(correctPin = "1234", failedAttempts = 9)
        val result = UnlockWithPinUseCase(repo)(pin("0000"))
        assertEquals(VoidResult.Ok(UnlockResult.PermanentlyLocked), result)
        assertEquals(10, repo.failedAttempts)
    }

    @Test
    fun `already at max is permanently locked without checking pin`() = runTest {
        val repo = FakeSessionRepository(correctPin = "1234", failedAttempts = 10)
        val result = UnlockWithPinUseCase(repo)(pin("1234"))
        assertEquals(VoidResult.Ok(UnlockResult.PermanentlyLocked), result)
        assertTrue(!repo.verifyCalled, "must not even attempt verify past the limit")
        assertTrue(!repo.keyLoaded)
    }

    @Test
    fun `lock use case wipes the key`() = runTest {
        val repo = FakeSessionRepository(correctPin = "1234", failedAttempts = 0)
        UnlockWithPinUseCase(repo)(pin("1234"))
        assertTrue(repo.keyLoaded)
        LockAppUseCase(repo)()
        assertTrue(!repo.keyLoaded, "lock() wipes master key")
    }
}
