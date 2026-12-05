package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class TransportGenerationGuardTest {
    @Test fun delayedOldSuccessCannotResumeSupersededTransport() {
        val lock = Any()
        var generation = 1L
        var suspended = true
        val passedFirstCheck = CountDownLatch(1)
        val finish = CountDownLatch(1)
        var resumed = true
        val callback = Thread {
            if (generation == 1L) {
                passedFirstCheck.countDown()
                check(finish.await(5, TimeUnit.SECONDS))
                resumed = TransportGenerationGuard.applyIfCurrent(lock, 1, { generation }, { !suspended }) { suspended = false }
            }
        }
        callback.start()
        assertTrue(passedFirstCheck.await(5, TimeUnit.SECONDS))
        synchronized(lock) { generation++; suspended = true }
        finish.countDown(); callback.join(5_000)
        assertFalse(callback.isAlive)
        assertFalse(resumed)
        assertTrue(suspended)
    }

    @Test fun supersessionAfterInFlightResumeStillLeavesMediaSuspended() {
        val lock = Any()
        var generation = 1L
        var suspended = true
        val entered = CountDownLatch(1)
        val unblock = CountDownLatch(1)
        val callback = Thread {
            TransportGenerationGuard.applyIfCurrent(lock, 1, { generation }, { !suspended }) {
                entered.countDown(); check(unblock.await(5, TimeUnit.SECONDS)); suspended = false
            }
        }
        callback.start(); assertTrue(entered.await(5, TimeUnit.SECONDS))
        val superseded = CountDownLatch(1)
        val stopper = Thread { synchronized(lock) { generation++; suspended = true }; superseded.countDown() }
        stopper.start()
        try { assertFalse(superseded.await(100, TimeUnit.MILLISECONDS)) } finally { unblock.countDown() }
        callback.join(5_000); stopper.join(5_000)
        assertFalse(callback.isAlive); assertFalse(stopper.isAlive)
        assertEquals(2L, generation)
        assertTrue(suspended)
    }

    @Test fun closedOrAlreadyResumedTransportCannotMutate() {
        val lock = Any(); var mutations = 0
        assertFalse(TransportGenerationGuard.applyIfCurrent(lock, 1, { 1 }, { true }) { mutations++ })
        assertFalse(TransportGenerationGuard.applyIfCurrent(lock, 1, { 2 }, { false }) { mutations++ })
        assertTrue(TransportGenerationGuard.applyIfCurrent(lock, 1, { 1 }, { false }) { mutations++ })
        assertEquals(1, mutations)
    }
}
