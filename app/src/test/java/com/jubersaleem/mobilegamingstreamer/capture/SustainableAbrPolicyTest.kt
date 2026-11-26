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
        valid: Boolean = true,
        rapidDown: Boolean = false
    ) = SustainableAbrPolicy.Sample(
        nowMs = nowMs,
        bytesSendTotal = bytes,
        appliedBps = applied,
        requestedBps = requested,
        profileMinBps = 4_000_000,
        signalValid = valid,
        rapidDown = rapidDown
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
        valid: Boolean = true,
        rapidDown: Boolean = false
    ): List<SustainableAbrPolicy.Decision> {
        var bytes = startBytes
        val out = mutableListOf<SustainableAbrPolicy.Decision>()
        for (i in 0 until ticks) {
            val now = startMs + i * 5_000L
            bytes += (throughputBps * 5.0 / 8.0).toLong()
            out.add(
                policy.update(
                    sample(now, bytes, applied, requested, valid, rapidDown), "1080p", 30
                )
            )
        }
        return out
    }

    private fun bytesFor(throughputBps: Double, seconds: Double): Long {
        return (throughputBps * seconds / 8.0).toLong()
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
        // pressure descends BELOW the 4 Mbps profile minimum to the
        // global floor — a weak uplink must be able to reach a rate the
        // network can actually carry (device-reported), with the proof
        // string saying so.
        val descent = runTicks(
            policy, 8, 500_000.0,
            startMs = 35_000L, startBytes = bytesFor(6_000_000.0, 15.0) + bytesFor(2_500_000.0, 20.0),
            applied = 4_000_000
        )
        val toFloor = descent.filterIsInstance<SustainableAbrPolicy.Decision.StepDown>()
            .firstOrNull { it.targetBps == BitratePolicy.GLOBAL_MIN_BPS }
        assertTrue("sustained starvation must reach the global floor", toFloor != null)
        assertTrue(
            "the below-minimum step must say so: ${toFloor!!.reason}",
            toFloor.reason.contains("below the 4.0 Mbps profile minimum")
        )
    }

    @Test fun reliefNeedsLongStabilityAndHeadroom() {
        val policy = SustainableAbrPolicy()
        runTicks(policy, 3, 4_000_000.0, applied = 4_000_000)
        val base = bytesFor(4_000_000.0, 15.0)
        // 8 Mbps measured vs 6M next rung × 1.25 = 7.5M: relief, but
        // only 6 ticks — below the 12-tick hysteresis.
        val early = runTicks(
            policy, 6, 8_000_000.0, startMs = 15_000L,
            startBytes = base, applied = 4_000_000
        )
        assertTrue(early.all { it is SustainableAbrPolicy.Decision.Hold })
        // Keep the relief going: the up-step lands on one rung only.
        val more = runTicks(
            policy, 10, 8_000_000.0, startMs = 45_000L,
            startBytes = base + bytesFor(8_000_000.0, 30.0),
            applied = 4_000_000
        )
        val ups = more.filterIsInstance<SustainableAbrPolicy.Decision.StepUp>()
        assertEquals(1, ups.size)
        assertEquals(6_000_000, ups.single().targetBps)
    }

    @Test fun ceilingAndFloorAreAbsolute() {
        val policy = SustainableAbrPolicy()
        // Requested 4M while applied 6M (manual step down in flight):
        // healthy throughput holds — the ceiling still binds (pressure
        // can never step ABOVE 4M).
        val decisions = runTicks(policy, 8, 6_000_000.0, applied = 6_000_000, requested = 4_000_000)
        assertTrue(
            "the ceiling is absolute: no up-step above the request",
            decisions.none { it is SustainableAbrPolicy.Decision.StepUp }
        )
        // Sustained starvation at the old profile-min floor descends to
        // the GLOBAL floor (500 kbps) and never below it.
        val floored = SustainableAbrPolicy()
        runTicks(floored, 3, 4_000_000.0, applied = 4_000_000, requested = 6_000_000)
        val starved = runTicks(
            floored, 10, 200_000.0, startMs = 15_000L,
            startBytes = bytesFor(4_000_000.0, 15.0), applied = 4_000_000, requested = 6_000_000
        )
        val floors = starved.filterIsInstance<SustainableAbrPolicy.Decision.StepDown>()
            .filter { it.targetBps == BitratePolicy.GLOBAL_MIN_BPS }
        assertTrue("starvation must reach the global floor", floors.isNotEmpty())
        // After reaching the global floor, continued starvation holds.
        val after = starved.dropWhile { it !is SustainableAbrPolicy.Decision.StepDown }
        assertTrue(after.filterIsInstance<SustainableAbrPolicy.Decision.StepDown>()
            .none { it.targetBps < BitratePolicy.GLOBAL_MIN_BPS })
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

    @Test fun ladderKeepsFloorCeilingAndInRangePresets() {
        val policy = SustainableAbrPolicy()
        // The GLOBAL minimum is the floor; the profile minimum is no
        // longer a wall, so weak uplinks can descend through the presets
        // to a sustainable rate.
        val rungs = policy.ladder(4_000_000, 8_000_000, "1080p", 30)
        assertEquals(listOf(500_000, 4_000_000, 6_000_000, 8_000_000), rungs)
        val custom = policy.ladder(4_000_000, 7_000_000, "1080p", 30)
        assertEquals(listOf(500_000, 4_000_000, 6_000_000, 7_000_000), custom)
        // The ceiling never exceeds the request, and a high-profile
        // ladder still contains every in-range preset.
        val high = policy.ladder(10_000_000, 18_000_000, "1440p", 60)
        assertEquals(listOf(500_000, 4_000_000, 6_000_000, 8_000_000, 12_000_000, 16_000_000, 18_000_000), high)
    }

    @Test fun rapidDescentCollapsesHysteresisWhileUnconfirmed() {
        val policy = SustainableAbrPolicy()
        // A 1440p60 session at the top of its ladder: [500k, 4M, 6M, 8M,
        // 12M, 16M, 18M]. Starvation while the session is still not
        // confirmed live: one pressured sample and a 10s cooldown per
        // step, and the service's rule (each decision is APPLIED) is
        // mirrored here — the rate reaches the global floor in ~100s
        // instead of after the 3-minute confirmation window has failed.
        val quality = "1440p"
        val fps = 60
        var applied = 18_000_000
        var bytes = 0L
        var now = 0L
        val steps = mutableListOf<SustainableAbrPolicy.Decision.StepDown>()
        repeat(3) { i ->
            now = i * 5_000L
            bytes += (18_000_000.0 * 5.0 / 8.0).toLong()
            policy.update(sample(now, bytes, applied, 18_000_000, true, true), quality, fps)
        }
        for (i in 3 until 40) {
            now = i * 5_000L
            bytes += (1_000_000.0 * 5.0 / 8.0).toLong()
            val decision = policy.update(sample(now, bytes, applied, 18_000_000, true, true), quality, fps)
            if (decision is SustainableAbrPolicy.Decision.StepDown) {
                steps.add(decision)
                applied = decision.targetBps
            }
            if (applied == BitratePolicy.GLOBAL_MIN_BPS) break
        }
        assertEquals(BitratePolicy.GLOBAL_MIN_BPS, applied)
        assertEquals(6, steps.size)
        assertEquals(16_000_000, steps.first().targetBps)
        assertTrue(
            "the final step below the profile minimum says so: ${steps.last().reason}",
            steps.last().reason.contains("below the 4.0 Mbps profile minimum")
        )
        // The GENTLE rules still apply without the rapid flag: two
        // pressured samples must not step yet.
        val gentle = SustainableAbrPolicy()
        runTicks(gentle, 3, 18_000_000.0, applied = 18_000_000, requested = 18_000_000)
        val slow = runTicks(
            gentle, 2, 1_000_000.0, startMs = 15_000L,
            startBytes = bytesFor(18_000_000.0, 15.0),
            applied = 18_000_000, requested = 18_000_000
        )
        assertTrue(
            "gentle hysteresis needs 3 samples before the first step",
            slow.all { it is SustainableAbrPolicy.Decision.Hold }
        )
    }
}
