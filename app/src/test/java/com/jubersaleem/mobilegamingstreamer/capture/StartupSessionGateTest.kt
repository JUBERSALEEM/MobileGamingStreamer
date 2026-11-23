package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger

/**
 * P1 startup-session gate pins: STOP-before-service cancellation,
 * late-completion rejection, and rapid GO LIVE → STOP → GO LIVE.
 */
class StartupSessionGateTest {
    @Test fun freshGateHasNoCurrentToken() {
        val gate = StartupSessionGate()
        assertFalse(gate.hasBegun())
        assertFalse(gate.isCurrent(1L))
        assertFalse(gate.isCurrent(0L))
    }

    @Test fun begunTokenIsCurrentUntilCancelled() {
        val gate = StartupSessionGate()
        val token = gate.begin()
        assertTrue(gate.hasBegun())
        assertTrue(gate.isCurrent(token))
        gate.cancel()
        assertFalse("late provisioning/consent completions must be ignored", gate.isCurrent(token))
    }

    @Test fun beginInvalidatesThePreviousToken() {
        val gate = StartupSessionGate()
        val first = gate.begin()
        val second = gate.begin()
        assertFalse(gate.isCurrent(first))
        assertTrue(gate.isCurrent(second))
    }

    @Test fun rapidGoLiveStopGoLiveKeepsOnlyTheLatest() {
        val gate = StartupSessionGate()
        val stale = gate.begin()
        gate.cancel()
        val fresh = gate.begin()
        assertFalse(gate.isCurrent(stale))
        assertTrue(gate.isCurrent(fresh))
        // A stray token from before any begin is never current.
        assertFalse(gate.isCurrent(stale - 1))
    }

    @Test fun cancelIsIdempotentAndBeginClearsIt() {
        val gate = StartupSessionGate()
        val token = gate.begin()
        gate.cancel()
        gate.cancel()
        assertFalse(gate.isCurrent(token))
        val next = gate.begin()
        assertTrue(gate.isCurrent(next))
    }

    @Test fun concurrentBeginsMintUniqueCurrentOnlyLatest() {
        val gate = StartupSessionGate()
        val threads = 8
        val start = CountDownLatch(1)
        val done = CountDownLatch(threads)
        val tokens = java.util.Collections.synchronizedList(mutableListOf<Long>())
        val failures = AtomicInteger(0)
        repeat(threads) {
            Thread({
                try {
                    start.await()
                    tokens.add(gate.begin())
                } catch (_: Exception) {
                    failures.incrementAndGet()
                } finally {
                    done.countDown()
                }
            }, "mgs-gate-$it").apply { isDaemon = true; start() }
        }
        start.countDown()
        done.await()
        assertTrue(failures.get() == 0)
        assertTrue(tokens.size == threads)
        assertTrue(tokens.toSet().size == threads)
        val current = tokens.count { gate.isCurrent(it) }
        assertTrue("exactly the latest generation stays current", current == 1)
    }
}

/**
 * P2 STOP-before-START latch pins: a session-less STOP arms a bounded
 * veto that the racing START consumes exactly once.
 */
class StopPendingLatchTest {
    @Test fun idleStartProceeds() {
        val latch = StopPendingLatch(windowMs = 5_000L)
        assertFalse(latch.isArmed(1_000L))
        assertFalse(latch.consumeStart(1_000L))
    }

    @Test fun stopThenImmediateStartAbortsOnce() {
        val latch = StopPendingLatch(windowMs = 5_000L)
        latch.markStopped(10_000L)
        assertTrue(latch.isArmed(10_001L))
        assertTrue("racing START must abort", latch.consumeStart(10_001L))
        assertFalse("the abort consumes the latch exactly once", latch.consumeStart(10_002L))
        assertFalse(latch.isArmed(10_002L))
    }

    @Test fun staleStopNeverVetoesALaterGoLive() {
        val latch = StopPendingLatch(windowMs = 5_000L)
        latch.markStopped(10_000L)
        assertFalse(latch.consumeStart(15_000L))
        assertFalse(latch.consumeStart(20_000L))
    }

    @Test fun repeatedStopsRearmHarmlessly() {
        val latch = StopPendingLatch(windowMs = 5_000L)
        latch.markStopped(10_000L)
        latch.markStopped(12_000L)
        assertTrue(latch.isArmed(16_999L))
        assertTrue(latch.consumeStart(16_999L))
    }

    @Test fun windowBoundaryIsExclusive() {
        val latch = StopPendingLatch(windowMs = 100L)
        latch.markStopped(1_000L)
        assertTrue(latch.consumeStart(1_099L))
        latch.markStopped(2_000L)
        assertFalse(latch.consumeStart(2_100L))
    }
}
