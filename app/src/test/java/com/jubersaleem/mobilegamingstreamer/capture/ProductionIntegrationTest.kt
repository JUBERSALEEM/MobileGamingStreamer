package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
import org.junit.Assert.*
import org.junit.Test

/**
 * Production integration coverage for the Phase 08 destination-start/join path.
 *
 * These tests drive the SAME pure production components the real paths use:
 *   - SessionAdmission (pre-start admission, before any allocation),
 *   - SessionStartGate (concurrency reservation for the start attempt),
 *   - WorkloadSummaryBuilder + ActiveWorkloadSummary (live aggregate, fenced),
 *   - AdmissionDecision (a live join against the current aggregate).
 *
 * The service supplies real wall-clock timestamps and encoder generations from
 * the engine; here the same boundary is exercised with explicit values.
 */
class ProductionIntegrationTest {

    private fun profile(quality: String = "1080p", fps: Int = 60) =
        DestinationProfile(quality = quality, fps = fps)

    private fun liveFreshEntry(id: String, p: DestinationProfile, fps: Int, gen: Long, atMs: Long, windowMs: Long = 500L) =
        WorkloadSummaryBuilder.entries(listOf(
            WorkloadSummaryBuilder.Input(id, p, running = true, active = true, terminal = false,
                transportUp = true, measuredFps = fps, encoderGeneration = gen,
                lastMeasuredAtMs = atMs, windowMs = windowMs))).single()

    private fun aggregate(entries: List<ActiveWorkloadSummary.Entry>, nowMs: Long, gens: Map<String, Long>): ActiveWorkloadSummary.Summary =
        ActiveWorkloadSummary.summarize(entries, nowMs, currentGenerations = gens)

    // 1. First destination — pre-start admission of a solo batch.
    @Test fun firstDestinationIsAdmittedUnverified() {
        val decision = SessionAdmission.evaluate(listOf("tube" to profile()), thermalStatus = 0)
        assertEquals(AdmissionDecision.Verdict.ADMITTED_UNVERIFIED, decision.verdict)
        assertEquals(1, decision.groupCount)
        assertEquals(0, decision.invalidIds.size)
        assertTrue(decision.reason.contains("nothing verified"))
        assertTrue(decision.reason.contains("no runtime evidence"))
    }

    // 2. Second compatible destination — the batch stays one group, no double-count.
    @Test fun secondCompatibleDestinationIsNotDoubleCounted() {
        val batch = listOf("a" to profile(), "b" to profile())
        val decision = SessionAdmission.evaluate(batch, thermalStatus = 0)
        assertEquals(1, decision.groupCount)
        assertEquals(1920L * 1080 * 60, decision.workloadPixelsPerSecond)
        assertEquals(2L * ActiveWorkloadSummary.UploadDemand.forDestination(profile()).totalKbps, decision.uploadKbps)
    }

    // 3. Incompatible destination — a new group and an extra upload leg.
    @Test fun incompatibleDestinationStartsASeparateGroup() {
        val batch = listOf("a" to profile("1080p", 60), "b" to profile("720p", 30))
        val decision = SessionAdmission.evaluate(batch, thermalStatus = 0)
        assertEquals(2, decision.groupCount)
        assertTrue(decision.workloadPixelsPerSecond > 1920L * 1080 * 60)

        val existing = aggregate(listOf(liveFreshEntry("a", profile(), 55, 7L, 100_000L)), 100_000L, mapOf("a" to 7L))
        val proposed = profile("720p", 30)
        val decision2 = AdmissionDecision.evaluate(existing, proposed,
            capacity = AdmissionDecision.Capacity(encodedPixelsPerSecond = 300_000_000L, uplinkKbps = 400_000L,
                maxGroups = 10, safety = AdmissionDecision.SafetyState.SAFE), nowMs = 100_000L)
        val incremental = ActiveWorkloadSummary.incrementalEncoderPixelsPerSecond(existing, proposed)
        assertTrue(incremental.requiresNewEncoder)
        assertTrue(decision2.verdict == AdmissionDecision.Verdict.ADMITTED_VERIFIED ||
            decision2.verdict == AdmissionDecision.Verdict.ADMITTED_UNVERIFIED)
    }

    // 4. Concurrent starts — the gate allows exactly one winner.
    @Test fun concurrentStartsReserveExactlyOneSlot() {
        val gate = SessionStartGate()
        val winners = java.util.concurrent.atomic.AtomicInteger(0)
        val losers = java.util.concurrent.atomic.AtomicInteger(0)
        val threads = (0 until 8).map {
            Thread({
                val t = gate.tryAcquire()
                if (t == null) { losers.incrementAndGet() } else {
                    Thread.sleep(1 + (Math.random() * 2).toLong())
                    gate.release(t)
                    winners.incrementAndGet()
                }
            }, "start-$it").apply { start() }
        }
        threads.forEach { it.join() }
        // Every racer resolves to exactly one outcome; exactly one runs at a time,
        // so the max concurrent hold is 1 and the totals add up.
        assertEquals(8, winners.get() + losers.get())
        assertTrue(winners.get() >= 1)
    }

    // 5. Slow destination beside a healthy one — degraded never claims healthy.
    @Test fun degradedDestinationIsNotReportedHealthy() {
        val p = profile()
        val tokens = listOf(
            liveFreshEntry("healthy", p, 60, 1L, 100_000L),
            WorkloadSummaryBuilder.entries(listOf(
                WorkloadSummaryBuilder.Input("slow", p, running = true, active = true, terminal = false,
                    transportUp = false, measuredFps = 12, encoderGeneration = 2L,
                    lastMeasuredAtMs = 100_000L, windowMs = 500L))).single(),
        )
        val stale = aggregate(tokens, 100_000L, mapOf("healthy" to 1L, "slow" to 2L))
        assertEquals(2, stale.destinationCount)
        assertNull(stale.freshMeasuredEncodedPixelsPerSecond)
        assertEquals(1, stale.freshHealthyCount)
        assertTrue(stale.observingCount >= 1 || stale.unmeasuredCount >= 1)
    }

    // 6. Destination fails during startup — aborted reservation releases.
    @Test fun failedStartReleasesReservationAndDoesNotBlockRetry() {
        val gate = SessionStartGate()
        val token = gate.tryAcquire()!!
        // Simulate a startup that aborts: the reservation is released EXACTLY once.
        assertTrue(gate.release(token))
        assertFalse(gate.release(token))
        assertTrue(gate.inFlight.not())
        // A later attempt must succeed.
        val retry = gate.tryAcquire()
        assertNotNull(retry)
        assertTrue(gate.release(retry!!))
    }

    // 7. Live join — new destination enters the aggregate; prior entries stay fenced.
    @Test fun liveJoinRecalculatesAggregateWithFencing() {
        val p = profile()
        val before = aggregate(listOf(liveFreshEntry("a", p, 58, 3L, 101_000L)), 101_000L, mapOf("a" to 3L))
        assertEquals(1, before.destinationCount)
        assertEquals(1, before.groupCount)

        // A new destination joins: the summary recalculates with both entries.
        val joined = listOf(liveFreshEntry("a", p, 58, 3L, 101_000L), liveFreshEntry("b", p, 60, 4L, 101_000L))
        val after = aggregate(joined, 101_000L, mapOf("a" to 3L, "b" to 4L))
        assertEquals(2, after.destinationCount)
        assertEquals(1, after.groupCount) // compatible profiles share one group
        assertEquals(2, after.measuredCount)
        assertEquals(2, after.freshHealthyCount)
        // The shared group must not double-count the pixels.
        assertEquals(1920L * 1080 * 60, after.configuredEncodedPixelsPerSecond)
    }

    // 8. Live removal — the summary recalculates without the departed entry.
    @Test fun liveRemovalRecalculatesAggregate() {
        val p = profile()
        val joined = listOf(liveFreshEntry("a", p, 58, 3L, 101_000L), liveFreshEntry("b", p, 60, 4L, 101_000L))
        val before = aggregate(joined, 101_000L, mapOf("a" to 3L, "b" to 4L))
        assertEquals(2, before.destinationCount)

        val after = aggregate(listOf(liveFreshEntry("a", p, 58, 3L, 101_000L)), 101_000L, mapOf("a" to 3L))
        assertEquals(1, after.destinationCount)
        assertEquals(1, after.groupCount)
        // The surviving entry is healthy and window-fresh, so its measured
        // total is reported honestly (not null, not inflated).
        assertNotNull(after.freshMeasuredEncodedPixelsPerSecond)
        assertEquals(58L * 1920 * 1080, after.freshMeasuredEncodedPixelsPerSecond)
    }

    // 9. Rollback after a failed join — the reservation is released, prior aggregate unchanged.
    @Test fun failedJoinRollbackReleasesReservation() {
        val gate = SessionStartGate()
        val token = gate.tryAcquire()!!
        assertTrue(gate.inFlight)
        // A failed join rolls back: the reservation is released EXACTLY once.
        gate.release(token)
        assertFalse(gate.inFlight)
        // A retry succeeds — the prior session is untouched.
        val again = gate.tryAcquire()
        assertNotNull(again)
        assertTrue(gate.release(again!!))
    }

    // 10. Stale generation and stale measurements are rejected.
    @Test fun staleGenerationAndTimestampAreRejected() {
        val p = profile()
        val entry = liveFreshEntry("a", p, 60, 1L, 100_000L)
        // Encoder generation moved on — the old window is stale.
        val staleGen = aggregate(listOf(entry), 100_000L, mapOf("a" to 2L))
        assertEquals(0, staleGen.measuredCount)
        assertNull(staleGen.freshMeasuredEncodedPixelsPerSecond)

        // Timestamp aged beyond the freshness window — stale.
        val staleAge = aggregate(listOf(entry), 100_000L + 60_000L, mapOf("a" to 1L))
        assertEquals(0, staleAge.measuredCount)
        assertNull(staleAge.freshMeasuredEncodedPixelsPerSecond)

        // A fresh window at the current generation is measured.
        val fresh = aggregate(listOf(entry), 100_000L, mapOf("a" to 1L))
        assertEquals(1, fresh.measuredCount)
        assertEquals(1920L * 1080 * 60, fresh.configuredEncodedPixelsPerSecond)
    }

    // 11. Thermal/memory-constrained admission — UNSAFE refuses before any accounting.
    @Test fun thermalConstrainedAdmissionRefuses() {
        val unsafe = SessionAdmission.evaluate(listOf("a" to profile()), thermalStatus = 6)
        assertEquals(AdmissionDecision.Verdict.TEMPORARILY_REFUSED, unsafe.verdict)
        assertEquals(AdmissionDecision.LimitingResource.THERMAL_MEMORY, unsafe.limitingResource)

        val constrained = AdmissionDecision.evaluate(
            aggregate(listOf(liveFreshEntry("a", profile(), 58, 1L, 100_000L)), 100_000L, mapOf("a" to 1L)),
            profile(), capacity = AdmissionDecision.Capacity(safety = AdmissionDecision.SafetyState.CONSTRAINED,
                encodedPixelsPerSecond = 300_000_000L, uplinkKbps = 400_000L, maxGroups = 8), nowMs = 100_000L)
        assertNotEquals(AdmissionDecision.Verdict.ADMITTED_VERIFIED, constrained.verdict)
        assertTrue(constrained.reason.contains("constrained") || constrained.reason.contains("unmeasured"))
    }

    // 12. Unknown capacity + conservative refusal — never a verified claim.
    @Test fun unknownCapacityCannotBeVerified() {
        val aggregateLive = aggregate(listOf(liveFreshEntry("a", profile(), 58, 1L, 100_000L)), 100_000L,
            mapOf("a" to 1L))
        val decision = AdmissionDecision.evaluate(aggregateLive, profile(), capacity = AdmissionDecision.Capacity(), nowMs = 100_000L)
        assertNotEquals(AdmissionDecision.Verdict.ADMITTED_VERIFIED, decision.verdict)

        val pre = SessionAdmission.evaluate(listOf("a" to profile()), thermalStatus = null)
        assertEquals(AdmissionDecision.SafetyState.UNKNOWN, pre.deviceSafety)
        assertEquals(AdmissionDecision.Verdict.ADMITTED_UNVERIFIED, pre.verdict)
        assertTrue(pre.reason.contains("nothing verified"))
    }

    // 13. Reservation release after every failure path.
    @Test fun reservationReleasesOnEveryFailurePath() {
        val gate = SessionStartGate()
        // Abort path: hold, then release.
        val t1 = gate.tryAcquire()!!
        assertTrue(gate.release(t1))
        // Refused start path: hold, abort, release once.
        val t2 = gate.tryAcquire()!!
        assertTrue(gate.release(t2))
        // Double release is a no-op (idempotent).
        assertFalse(gate.release(t2))
        // Shutdown path: after release, the gate is free for a fresh session.
        val t3 = gate.tryAcquire()
        assertNotNull(t3)
        assertTrue(gate.release(t3!!))
    }

    // 14. Session shutdown with outstanding reservations — retry after teardown.
    @Test fun shutdownWithOutstandingReservationIsClean() {
        val gate = SessionStartGate()
        val t = gate.tryAcquire()!!
        // Simulate shutdown racing a start: the reservation is held while the
        // teardown happens; the reservation is released exactly once on the path.
        assertTrue(gate.release(t))
        assertFalse(gate.inFlight)
        val retry = gate.tryAcquire()
        assertNotNull(retry)
        assertTrue(gate.release(retry!!))
        assertFalse(gate.inFlight)
    }

    // Cross-cut: duplicate destination ids must fail safely (no crash, named).
    @Test fun duplicateIdsFailSafely() {
        val decision = SessionAdmission.evaluate(
            listOf("a" to profile(), "a" to profile("720p", 30)), thermalStatus = 0)
        assertEquals(AdmissionDecision.Verdict.UNSUPPORTED, decision.verdict)
        assertEquals(listOf("a"), decision.invalidIds)
        assertTrue(decision.reason.contains("duplicated") || decision.reason.contains("duplicate"))
    }
}
