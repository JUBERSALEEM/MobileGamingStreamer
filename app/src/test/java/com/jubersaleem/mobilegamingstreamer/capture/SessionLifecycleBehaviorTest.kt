package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Behavioral lifecycle regression tests (pure JVM).
 *
 * These tests exercise the real state managers used by the streaming
 * lifecycle: StartupSessionGate (activity-side GO LIVE generation),
 * StopPendingLatch (service-side STOP-before-START veto), and the
 * recovery/session primitives that must remain correct for Manual RTMP,
 * YouTube Direct, and multistream sessions.
 */
class SessionLifecycleBehaviorTest {

    @Test
    fun stopBeforeServiceStart_armsLatchAndVetoesRacingStart() {
        val latch = StopPendingLatch(windowMs = 5_000L)
        assertFalse(latch.isArmed(1_000L))

        latch.markStopped(1_000L)
        assertTrue(latch.isArmed(2_000L))
        // Racing START inside the window must abort exactly once.
        assertTrue(latch.consumeStart(2_500L))
        assertFalse(latch.consumeStart(2_600L))
        assertFalse(latch.isArmed(2_600L))
    }

    @Test
    fun staleStopDoesNotVetoFutureGoLive() {
        val latch = StopPendingLatch(windowMs = 5_000L)
        latch.markStopped(1_000L)
        assertFalse("expired STOP must not veto a later GO LIVE", latch.consumeStart(7_500L))
    }

    @Test
    fun repeatedStopIsSafe() {
        val latch = StopPendingLatch(windowMs = 5_000L)
        latch.markStopped(1_000L)
        latch.markStopped(2_000L)
        latch.markStopped(3_000L)
        assertTrue(latch.isArmed(4_000L))
        assertTrue(latch.consumeStart(4_500L))
        assertFalse(latch.consumeStart(4_600L))
    }

    @Test
    fun startupGate_cancelInvalidatesLateCompletions() {
        val gate = StartupSessionGate()
        val token = gate.begin()
        assertTrue(gate.isCurrent(token))

        gate.cancel()
        assertFalse("cancelled startup must reject late consent/provision results", gate.isCurrent(token))
    }

    @Test
    fun goLiveStopGoLive_usesFreshGeneration() {
        val gate = StartupSessionGate()
        val first = gate.begin()
        gate.cancel()
        val second = gate.begin()

        assertFalse("old generation must stay stale", gate.isCurrent(first))
        assertTrue("new GO LIVE must get a live generation", gate.isCurrent(second))
        assertTrue(second > first)
    }

    @Test
    fun lateAsyncCompletionAfterCancellationNeverBecomesCurrent() {
        val gate = StartupSessionGate()
        val provisioningToken = gate.begin()
        // User stops during provisioning/OAuth/consent.
        gate.cancel()
        // A worker result arrives late.
        val provisionResultAccepted = gate.isCurrent(provisioningToken)
        assertFalse(provisionResultAccepted)

        // New explicit GO LIVE starts clean.
        val fresh = gate.begin()
        assertTrue(gate.isCurrent(fresh))
        assertFalse(gate.isCurrent(provisioningToken))
    }

    @Test
    fun startupGateRejectsUnknownTokens() {
        val gate = StartupSessionGate()
        assertFalse(gate.isCurrent(0L))
        assertFalse(gate.isCurrent(-1L))
        assertFalse(gate.isCurrent(42L))
        gate.begin()
        assertFalse(gate.isCurrent(0L))
    }

    @Test
    fun singleOutputFailureExhaustsSession() {
        val primary = OutputAggregate.OutputStatus(
            label = "Manual RTMP",
            state = OutputAggregate.OutputState.FAILED,
            detail = "auth refused"
        )
        val aggregate = OutputAggregate.combine(primary, null)
        assertFalse(aggregate.live)
        assertFalse(aggregate.alive)
        assertTrue(OutputAggregate.sessionExhausted(primary, null))
    }

    @Test
    fun manualRtmpAloneCanBeLive() {
        val primary = OutputAggregate.OutputStatus(
            label = "Manual RTMP",
            state = OutputAggregate.OutputState.LIVE,
            bitrateBps = 4_500_000L
        )
        val aggregate = OutputAggregate.combine(primary, null)
        assertTrue(aggregate.live)
        assertTrue(aggregate.alive)
        assertTrue(aggregate.outputsLine.contains("Manual RTMP live"))
    }

    @Test
    fun youTubeFailureWhileManualContinuesKeepsSessionAlive() {
        val youtube = OutputAggregate.OutputStatus(
            label = "YouTube",
            state = OutputAggregate.OutputState.FAILED,
            detail = "stream key refused"
        )
        val manual = OutputAggregate.OutputStatus(
            label = "Manual RTMP",
            state = OutputAggregate.OutputState.LIVE,
            bitrateBps = 3_000_000L
        )
        val aggregate = OutputAggregate.combineAll(youtube, listOf(manual))
        assertTrue("healthy manual output must keep session alive", aggregate.live)
        assertTrue(aggregate.alive)
        assertFalse(OutputAggregate.sessionExhaustedAll(youtube, listOf(manual)))
    }

    @Test
    fun manualFailureWhileYouTubeContinuesKeepsSessionAlive() {
        val youtube = OutputAggregate.OutputStatus(
            label = "YouTube",
            state = OutputAggregate.OutputState.LIVE,
            bitrateBps = 5_000_000L
        )
        val manual = OutputAggregate.OutputStatus(
            label = "Manual RTMP",
            state = OutputAggregate.OutputState.FAILED,
            detail = "connection failed"
        )
        val aggregate = OutputAggregate.combineAll(youtube, listOf(manual))
        assertTrue(aggregate.live)
        assertTrue(aggregate.alive)
        assertFalse(OutputAggregate.sessionExhaustedAll(youtube, listOf(manual)))
    }

    @Test
    fun allOutputsFailedExhaustsSession() {
        val youtube = OutputAggregate.OutputStatus(
            label = "YouTube",
            state = OutputAggregate.OutputState.FAILED
        )
        val manual = OutputAggregate.OutputStatus(
            label = "Manual RTMP",
            state = OutputAggregate.OutputState.FAILED
        )
        assertTrue(OutputAggregate.sessionExhaustedAll(youtube, listOf(manual)))
    }
}
