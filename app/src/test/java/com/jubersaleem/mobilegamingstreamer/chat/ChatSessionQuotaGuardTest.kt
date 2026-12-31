package com.jubersaleem.mobilegamingstreamer.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class ChatSessionQuotaGuardTest {
    @Test
    fun routineWorkStopsAtTheTargetWhileRecoveryCanUseOnlyTheSafetyReserve() {
        val guard = ChatSessionQuotaGuard(plannedTargetUnits = 20, hardLimitUnits = 25)
        guard.bind(100L)
        repeat(4) {
            assertEquals(
                ChatSessionQuotaGuard.Result.ACCEPTED,
                guard.reserve(100L, 5, ChatSessionQuotaGuard.Priority.ROUTINE) { true }
            )
        }
        var dailyCalled = false
        assertEquals(
            ChatSessionQuotaGuard.Result.SESSION_TARGET_REFUSAL,
            guard.reserve(100L, 1, ChatSessionQuotaGuard.Priority.ROUTINE) {
                dailyCalled = true
                true
            }
        )
        assertFalse("a session refusal must happen before touching the daily ledger", dailyCalled)
        assertEquals(
            ChatSessionQuotaGuard.Result.ACCEPTED,
            guard.reserve(100L, 5, ChatSessionQuotaGuard.Priority.RECOVERY_OR_USER_ACTION) { true }
        )
        assertEquals(
            ChatSessionQuotaGuard.Result.SESSION_HARD_LIMIT_REFUSAL,
            guard.reserve(100L, 1, ChatSessionQuotaGuard.Priority.RECOVERY_OR_USER_ACTION) { true }
        )
        val snapshot = guard.snapshot()
        assertEquals(25, snapshot.estimatedReservedUnits)
        assertEquals(5, snapshot.recoveryOrUserActionUnits)
        assertEquals(0, snapshot.safetyHeadroomUnits)
        assertEquals(1, snapshot.targetRefusals)
        assertEquals(1, snapshot.hardLimitRefusals)
    }

    @Test
    fun dailyRefusalDoesNotConsumeSessionBudget() {
        val guard = ChatSessionQuotaGuard(plannedTargetUnits = 20, hardLimitUnits = 25)
        val result = guard.reserve(200L, 5, ChatSessionQuotaGuard.Priority.ROUTINE) { false }
        assertEquals(ChatSessionQuotaGuard.Result.DAILY_GUARD_REFUSAL, result)
        assertEquals(0, guard.snapshot().estimatedReservedUnits)
        assertEquals(1, guard.snapshot().dailyGuardRefusals)
    }

    @Test
    fun sameSessionBindingKeepsSpendAndNewSessionResetsIt() {
        val guard = ChatSessionQuotaGuard(plannedTargetUnits = 10, hardLimitUnits = 15)
        guard.bind(300L)
        assertEquals(
            ChatSessionQuotaGuard.Result.ACCEPTED,
            guard.reserve(300L, 5, ChatSessionQuotaGuard.Priority.ROUTINE) { true }
        )
        guard.bind(300L)
        assertEquals(5, guard.snapshot().estimatedReservedUnits)
        guard.bind(301L)
        assertEquals(0, guard.snapshot().estimatedReservedUnits)
        assertTrue(guard.snapshot().active)
    }

    @Test
    fun reservationsAreSerializedAndCannotOverspendUnderConcurrency() {
        val guard = ChatSessionQuotaGuard(plannedTargetUnits = 50, hardLimitUnits = 60)
        val ready = CountDownLatch(24)
        val go = CountDownLatch(1)
        val done = CountDownLatch(24)
        val allowed = AtomicInteger()
        val refused = AtomicInteger()
        repeat(24) {
            Thread {
                ready.countDown()
                go.await()
                when (guard.reserve(400L, 5, ChatSessionQuotaGuard.Priority.ROUTINE) { true }) {
                    ChatSessionQuotaGuard.Result.ACCEPTED -> allowed.incrementAndGet()
                    else -> refused.incrementAndGet()
                }
                done.countDown()
            }.start()
        }
        assertTrue(ready.await(5, TimeUnit.SECONDS))
        go.countDown()
        assertTrue(done.await(5, TimeUnit.SECONDS))
        assertEquals(10, allowed.get())
        assertEquals(14, refused.get())
        assertEquals(50, guard.snapshot().estimatedReservedUnits)
    }

    @Test
    fun unboundChatStillUsesOnlyThePersistedDailyGuard() {
        val guard = ChatSessionQuotaGuard(plannedTargetUnits = 10, hardLimitUnits = 15)
        repeat(4) {
            assertEquals(
                ChatSessionQuotaGuard.Result.ACCEPTED,
                guard.reserve(null, 5, ChatSessionQuotaGuard.Priority.ROUTINE) { true }
            )
        }
        assertFalse(guard.snapshot().active)
        assertEquals(0, guard.snapshot().estimatedReservedUnits)
    }
}
