package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * N6 governor pins: the full contract — ceiling/floor, gradual
 * one-rung moves, margin + hysteresis + cooldown, invalid-signal
 * hold, reset-aware throughput, and manual-change re-arm. Driven
 * at the 5s watchdog cadence the service uses.
 */
class SustainableAbrPolicyTest {
    private fun sample(
        nowMs: Long,
        bytes: Long,
        applied: Int = 6_000_000,
        requested: Int = 6_000_000,
        valid: Boolean = true
    ) = SustainableAbrPolicy.Sample(
        nowMs = nowMs,
        bytesSendTotal = bytes,
        appliedBps = applied,
        requestedBps = requested,
        profileMinBps = 4_000_000,
        signalValid = valid,
        queuePressure = true
    )

    /**
     * Feed constant-throughput ticks; returns the decisions.
     * [startBytes] is the cumulative counter one tick BEFORE
     * [startMs], so every tick (including the first) carries a
     * proper delta — exactly like the service's watchdog feed.
     */
    private fun runTicks(
        policy: SustainableAbrPolicy,
        ticks: Int,
        throughputBps: Double,
        startMs: Long = 0L,
        startBytes: Long = 0L,
        applied: Int = 6_000_000,
        requested: Int = 6_000_000,
        valid: Boolean = true
    ): List<SustainableAbrPolicy.Decision> {
        var bytes = startBytes
        val out = mutableListOf<SustainableAbrPolicy.Decision>()
        for (i in 0 until ticks) {
            val now = startMs + i * 5_000L
            bytes += (throughputBps * 5.0 / 8.0).toLong()
            out.add(policy.update(sample(now, bytes, applied, requested, valid).copy(queuePressure = throughputBps < applied * 0.85), "1080p", 30))
        }
        return out
    }

    private fun bytesFor(throughputBps: Double, seconds: Double): Long {
        return (throughputBps * seconds / 8.0).toLong()
    }

    @Test fun lowContentRateWithoutQueuePressureNeverReducesQuality() {
        val policy = SustainableAbrPolicy()
        for (i in 0..20) {
            val quiet = sample(i * 5_000L, i * 625_000L).copy(queuePressure = false)
            assertTrue(policy.update(quiet, "1080p", 30) is SustainableAbrPolicy.Decision.Hold)
        }
    }

    @Test fun healthyThroughputHoldsForever() {
        val policy = SustainableAbrPolicy()
        val decisions = runTicks(policy, 30, 6_000_000.0)
        assertTrue(decisions.all { it is SustainableAbrPolicy.Decision.Hold })
    }

    @Test fun sustainedPressureStepsDownOneRungWithCooldown() {
        val policy = SustainableAbrPolicy()
        // Baseline at full rate, then a collapse to 2.5 Mbps.
        runTicks(policy, 3, 6_000_000.0)
        val decisions = runTicks(
            policy, 4, 2_500_000.0,
            startMs = 15_000L, startBytes = bytesFor(6_000_000.0, 15.0)
        )
        val steps = decisions.filterIsInstance<SustainableAbrPolicy.Decision.StepDown>()
        assertEquals(1, steps.size)
        // One rung down the 1080p30 ladder from 6M (4M/6M in range).
        assertEquals(4_000_000, steps.single().targetBps)
        assertTrue(steps.single().reason.contains("Mbps"))
        // The service applies the step (applied 6M → 4M): continued
        // pressure holds at the floor instead of stepping again.
        val held = runTicks(
            policy, 6, 2_500_000.0,
            startMs = 35_000L, startBytes = bytesFor(6_000_000.0, 15.0) + bytesFor(2_500_000.0, 20.0),
            applied = 4_000_000
        )
        assertTrue(held.all { it is SustainableAbrPolicy.Decision.Hold })
    }

    @Test fun reliefNeedsLongStabilityAndOnlyProbesGradually() {
        val policy = SustainableAbrPolicy()
        runTicks(policy, 3, 4_000_000.0, applied = 4_000_000)
        val base = bytesFor(4_000_000.0, 15.0)
        // 4 Mbps current-target writes (not 6 Mbps spare capacity): only
        // 6 ticks, below the 12-tick hysteresis.
        val early = runTicks(
            policy, 6, 4_000_000.0, startMs = 15_000L,
            startBytes = base, applied = 4_000_000
        )
        assertTrue(early.all { it is SustainableAbrPolicy.Decision.Hold })
        // Keep the relief going: the up-step lands on one rung only.
        val more = runTicks(
            policy, 10, 4_000_000.0, startMs = 45_000L,
            startBytes = base + bytesFor(4_000_000.0, 30.0),
            applied = 4_000_000
        )
        val ups = more.filterIsInstance<SustainableAbrPolicy.Decision.StepUp>()
        assertEquals(1, ups.size)
        assertEquals(4_600_000, ups.single().targetBps)
        assertTrue(ups.single().reason.contains("capacity and receiver remain unverified"))
    }

    @Test fun failedRecoveryProbeRollsBackToTheLastSubmittedTarget() {
        val policy = SustainableAbrPolicy(upTicks = 1, downTicks = 1, upCooldownMs = 0, downCooldownMs = 0)
        fun reading(now: Long, current: Int, rate: Double, pressure: Boolean) = sample(now, 0, current, 8_000_000)
            .copy(socketWriteBps = rate, queuePressure = pressure)
        policy.update(reading(0, 6_000_000, 6_000_000.0, false), "1080p", 30)
        val probe = policy.update(reading(5_000, 6_000_000, 6_000_000.0, false), "1080p", 30)
            as SustainableAbrPolicy.Decision.StepUp
        assertEquals(6_900_000, probe.targetBps)
        policy.onCommandSubmitted(5_000, probe.targetBps)
        val down = policy.update(reading(10_000, probe.targetBps, 500_000.0, true), "1080p", 30)
            as SustainableAbrPolicy.Decision.StepDown
        assertEquals(6_000_000, down.targetBps)
    }

    @Test fun idleContentDoesNotTriggerExploratoryIncrease() {
        val policy = SustainableAbrPolicy()
        for (i in 0..40) {
            val quiet = sample(i * 5_000L, i * 625_000L, applied = 4_000_000, requested = 6_000_000)
                .copy(queuePressure = false)
            assertTrue(policy.update(quiet, "1080p", 30) is SustainableAbrPolicy.Decision.Hold)
        }
    }

    @Test fun ceilingAndFloorAreAbsolute() {
        val policy = SustainableAbrPolicy()
        // Requested 4M while applied 6M (manual step down in flight):
        // the ladder tops at 4M, so pressure holds (no rung below 6M
        // except the floor path — applied is off-ladder high).
        runTicks(policy, 3, 6_000_000.0, applied = 6_000_000, requested = 4_000_000)
        // At the floor already: pressure cannot step below it.
        val floored = SustainableAbrPolicy()
        runTicks(floored, 3, 4_000_000.0, applied = 4_000_000, requested = 6_000_000)
        val decisions = runTicks(
            floored, 8, 1_000_000.0, startMs = 15_000L,
            startBytes = bytesFor(4_000_000.0, 15.0), applied = 4_000_000, requested = 6_000_000
        )
        assertTrue(decisions.all { it is SustainableAbrPolicy.Decision.Hold })
    }

    @Test fun impossibleCeilingNeverCreatesRungsAboveTheManualLimit() {
        val policy = SustainableAbrPolicy()
        assertTrue(policy.ladder(4_000_000, 2_000_000, "1080p", 30).isEmpty())
        val decisions = runTicks(policy, 8, 1_000_000.0, applied = 8_000_000, requested = 2_000_000)
        assertTrue(decisions.all { it is SustainableAbrPolicy.Decision.Hold })
    }

    @Test fun invalidSignalHoldsAndRearms() {
        val policy = SustainableAbrPolicy()
        runTicks(policy, 3, 6_000_000.0)
        // A reconnect freezes the byte counter: invalid ticks must
        // hold (never step down on a dead sender).
        val frozen = bytesFor(6_000_000.0, 15.0)
        val decisions = runTicks(
            policy, 6, 0.0, startMs = 15_000L,
            startBytes = frozen, valid = false
        )
        assertTrue(decisions.all { it is SustainableAbrPolicy.Decision.Hold })
        // Recovery resumes with a counter reset: no false cliff.
        val resumed = runTicks(
            policy, 4, 6_000_000.0, startMs = 45_000L, startBytes = 100_000L
        )
        assertTrue(resumed.all { it is SustainableAbrPolicy.Decision.Hold })
    }

    @Test fun manualChangeRearmsCooldown() {
        val policy = SustainableAbrPolicy()
        runTicks(policy, 3, 6_000_000.0)
        // User taps 4M mid-pressure: the external move re-arms, so no
        // immediate governor step follows.
        val decisions = runTicks(
            policy, 4, 2_500_000.0, startMs = 15_000L,
            startBytes = bytesFor(6_000_000.0, 15.0), applied = 4_000_000, requested = 4_000_000
        )
        assertTrue(decisions.all { it is SustainableAbrPolicy.Decision.Hold })
    }

    @Test fun rejectedProposalDoesNotConsumeSuccessfulChangeCooldown() {
        val policy = SustainableAbrPolicy(downTicks = 1)
        policy.update(sample(0, 0), "1080p", 30)
        assertTrue(policy.update(sample(5_000, 100_000), "1080p", 30) is SustainableAbrPolicy.Decision.StepDown)
        // No acknowledgement: ASI rejected the proposal or the setter failed.
        assertTrue(policy.update(sample(10_000, 200_000), "1080p", 30) is SustainableAbrPolicy.Decision.StepDown)
    }

    @Test fun submittedCommandStartsCooldownEvenThoughOutputIsUnverified() {
        val policy = SustainableAbrPolicy(downTicks = 1)
        policy.update(sample(0, 0), "1080p", 30)
        assertTrue(policy.update(sample(5_000, 100_000), "1080p", 30) is SustainableAbrPolicy.Decision.StepDown)
        policy.onCommandSubmitted(5_000, 4_000_000)
        // The next actual sampled target is authoritative if it disagrees with the command.
        assertTrue(policy.update(sample(10_000, 200_000, applied = 6_000_000), "1080p", 30) is SustainableAbrPolicy.Decision.Hold)
        assertTrue(policy.update(sample(25_000, 500_000, applied = 6_000_000), "1080p", 30) is SustainableAbrPolicy.Decision.Hold)
        assertTrue(policy.update(sample(30_000, 600_000, applied = 6_000_000), "1080p", 30) is SustainableAbrPolicy.Decision.StepDown)
    }

    @Test fun ladderKeepsFloorCeilingAndInRangePresets() {
        val policy = SustainableAbrPolicy()
        val rungs = policy.ladder(4_000_000, 8_000_000, "1080p", 30)
        assertEquals(listOf(4_000_000, 6_000_000, 8_000_000), rungs)
        val custom = policy.ladder(4_000_000, 7_000_000, "1080p", 30)
        assertEquals(listOf(4_000_000, 6_000_000, 7_000_000), custom)
    }
}
