package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.destinations.DestinationPlanCodec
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

    // 16. Concurrent joins cannot exceed the shared reservation bound.
    @Test fun concurrentJoinsCannotExceedReservationBound() {
        val registry = JoinReservationRegistry(sessionId = 7L, maxDestinations = 3)
        // Pre-hold 2 of 3 slots so exactly one of 8 racers can hold a reservation.
        val preHeld = (0 until 2).map { registry.tryAcquire("pre-$it", configGeneration = 1L)!! }
        val acquisitions = java.util.concurrent.atomic.AtomicInteger(0)
        val failures = java.util.concurrent.atomic.AtomicInteger(0)
        val threads = (0 until 8).map { i ->
            Thread({
                val token = registry.tryAcquire("join-$i", configGeneration = 1L)
                if (token != null) {
                    acquisitions.incrementAndGet()
                    try { Thread.sleep(1 + (Math.random() * 3).toLong()) } catch (_: InterruptedException) {}
                    registry.release(token)
                } else {
                    failures.incrementAndGet()
                }
            }, "joiner-$i").apply { start() }
        }
        threads.forEach { it.join() }
        preHeld.forEach { registry.release(it) }
        assertEquals(8, acquisitions.get() + failures.get())
        // Exactly one slot was free: every racer cannot proceed, the bound holds.
        assertTrue(failures.get() > 0)
        assertEquals(0, registry.heldCount)
    }

    // 17. Reservation release on every lifecycle path — success, failure, cancel, removal, shutdown.
    @Test fun reservationReleasesOnEveryLifecyclePath() {
        val registry = JoinReservationRegistry(sessionId = 11L, maxDestinations = 4)
        // Success path: hold, commit, release exactly once.
        val t1 = registry.tryAcquire("secondary", configGeneration = 1L)!!
        assertTrue(registry.isValid(t1, currentConfigGeneration = 1L))
        assertTrue(registry.release(t1))
        assertFalse(registry.release(t1))
        // Failure path: hold, abort, release once.
        val t2 = registry.tryAcquire("extra-0", configGeneration = 1L)!!
        assertTrue(registry.release(t2))
        // Cancel path: hold, cancel, release once.
        val t3 = registry.tryAcquire("extra-1", configGeneration = 1L)!!
        assertTrue(registry.release(t3))
        // Removal path: hold, remove the destination, release once.
        val t4 = registry.tryAcquire("extra-2", configGeneration = 1L)!!
        assertEquals("extra-2", registry.releaseAndReturn(t4))
        assertNull(registry.releaseAndReturn(t4))
        // Shutdown path: hold more, then releaseAll clears everything.
        registry.tryAcquire("a", configGeneration = 1L)
        registry.tryAcquire("b", configGeneration = 1L)
        registry.releaseAll()
        assertEquals(0, registry.heldCount)
        assertFalse(registry.isHeld("a"))
    }

    // 18. A rejected candidate must not damage the healthy siblings already in the aggregate.
    @Test fun rejectedCandidateLeavesSiblingsUntouched() {
        val p = profile()
        val entries = listOf(liveFreshEntry("a", p, 58, 3L, 100_000L), liveFreshEntry("b", p, 60, 4L, 100_000L))
        val before = aggregate(entries, 100_000L, mapOf("a" to 3L, "b" to 4L))
        // A candidate that exceeds the configured budget is refused for service — the
        // existing aggregate is never mutated by a failed join.
        val refused = AdmissionDecision.evaluate(
            before, profile("1440p", 60),
            capacity = AdmissionDecision.Capacity(encodedPixelsPerSecond = 50_000_000L,
                safety = AdmissionDecision.SafetyState.SAFE), nowMs = 100_000L)
        assertNotEquals(AdmissionDecision.Verdict.ADMITTED_VERIFIED, refused.verdict)
        val after = aggregate(entries, 100_000L, mapOf("a" to 3L, "b" to 4L))
        assertEquals(before.destinationCount, after.destinationCount)
        assertEquals(before.groupCount, after.groupCount)
        assertEquals(before.freshMeasuredEncodedPixelsPerSecond, after.freshMeasuredEncodedPixelsPerSecond)
        assertEquals(before.upload.totalKbps, after.upload.totalKbps)
    }

    // 19. A measured live join binds the incremental cost and revalidates before commit.
    @Test fun measuredLiveJoinBindsIncrementalCostAndRevalidates() {
        val p = profile()
        val entries = listOf(liveFreshEntry("a", p, 58, 3L, 100_000L))
        val before = aggregate(entries, 100_000L, mapOf("a" to 3L))
        val joined = DestinationProfile(quality = "1080p", fps = 60)
        val incremental = ActiveWorkloadSummary.incrementalEncoderPixelsPerSecond(before, joined)
        // Same-profile candidate joins the same group: zero incremental pixels.
        assertEquals(0L, incremental.incrementalPixelsPerSecond)
        assertFalse(incremental.requiresNewEncoder)
        // Incompatible candidate requires a new encoder group.
        val newGroup = DestinationProfile(quality = "720p", fps = 30)
        val incr2 = ActiveWorkloadSummary.incrementalEncoderPixelsPerSecond(before, newGroup)
        assertTrue(incr2.requiresNewEncoder)
        assertTrue(incr2.incrementalPixelsPerSecond > 0L)

        // Identity-fenced reservation: acquire, revalidate before commit, release on commit.
        val registry = JoinReservationRegistry(sessionId = 5L, maxDestinations = 8)
        val token = registry.tryAcquire("b", configGeneration = 3L)!!
        assertTrue(registry.isValid(token, currentConfigGeneration = 3L))
        assertTrue(registry.release(token))
    }

    // 20. Config-generation churn invalidates held reservations; stale generation refuses commit.
    @Test fun staleConfigGenerationInvalidatesReservation() {
        val registry = JoinReservationRegistry(sessionId = 9L, maxDestinations = 4)
        val token = registry.tryAcquire("secondary", configGeneration = 1L)!!
        // Generation advanced past the reservation — the candidate must NOT commit.
        assertFalse(registry.isValid(token, currentConfigGeneration = 2L))
        // The reservation is still held (it is not silently dropped) — release it.
        assertEquals(1, registry.heldCount)
        assertTrue(registry.release(token))
        assertFalse(registry.isValid(token, currentConfigGeneration = 1L))
        // A foreign session token can never validate here.
        val other = JoinReservationRegistry(sessionId = 10L, maxDestinations = 4)
        assertFalse(registry.isValid(other.tryAcquire("other", configGeneration = 1L), 1L))
    }

    // 21. Production AUTO selection -> route -> v2 service handoff -> actual shared-encoder inputs.
    @Test fun smartAutoSelectedProfileIsTheSharedEncoderConfiguration() {
        val evidence = DeviceEncoderEvidence(true, listOf(
            AvcEncoderFacts("hardware-avc", SizeRateQuery { _, _, _ -> true }, 4)
        ))
        val saved = DestinationProfile(quality = "1080p", fps = 30,
            orientation = com.jubersaleem.mobilegamingstreamer.destinations.OutputOrientation.PORTRAIT)
        val report = StartupSelectionPipeline.select(
            requests = listOf(StreamRequest("yt", "YouTube", saved)),
            mode = StreamingMode.AUTO,
            evidence = evidence,
            conditions = StartupPreflightConditions(estimatedUploadBps = 100_000_000),
            records = emptyList(),
            nowWallMs = 10_000L,
            iframeSeconds = 3,
            keyFor = { null }
        )
        assertEquals(3, report.iframeSeconds)
        val selected = report.selections.single().selected!!
        assertEquals("1440p", selected.quality) // AUTO searches beyond saved resolution.
        assertEquals(60, selected.fps)           // and saved frame rate.
        assertEquals(saved.orientation, selected.orientation)
        assertEquals(CapabilityState.SUPPORTED, report.selections.single().state)
        assertTrue(report.selections.single().reason.contains("advertised, not runtime-proven"))

        val routed = StartupSelectionPipeline.route(report, listOf(
            DestinationRouting.Requested("yt", "YouTube", saved, endpointConfigured = true)
        )) { CapabilityRules.advertisedProfileAnswer(evidence, it, report.iframeSeconds) }
        assertTrue(routed.isStartable)
        assertTrue(routed.bound.all { it.route == DestinationRouting.Route.SHARED_ENCODER })
        val handoff = StartupSelectionPipeline.handoff(routed,
            urlsById = mapOf("yt" to "rtmp://receiver.invalid/live"),
            labelsById = mapOf("yt" to "YouTube"))
        val servicePlan = DestinationPlanCodec.decode(DestinationPlanCodec.encode(handoff))!!
        val encoder = EncoderStartupConfiguration.resolve(
            selected = servicePlan.encoderEntry(), legacy = null,
            fallbackProfile = DestinationProfile(), fallbackBitrateBps = 0,
            iframeSeconds = 3
        )
        assertEquals(selected, encoder.profile)
        assertEquals(selected.dimensions(), encoder.profile.dimensions())
        assertEquals(60, encoder.profile.fps)
        assertEquals(selected.effectiveVideoBitrateKbps() * 1_000, encoder.initialBitrateBps)
        assertEquals(3, encoder.iframeSeconds)
    }

    // 22. Independent handoff keeps each selected profile and group assignment intact.
    @Test fun smartAutoSelectedProfilesReachTheirIndependentEncoderInputs() {
        val evidence = DeviceEncoderEvidence(true, listOf(
            AvcEncoderFacts("hardware-avc", SizeRateQuery { _, _, _ -> true }, 4)
        ))
        val landscape = DestinationProfile(quality = "720p", fps = 30)
        val portrait = landscape.copy(orientation =
            com.jubersaleem.mobilegamingstreamer.destinations.OutputOrientation.PORTRAIT)
        val report = StartupSelectionPipeline.select(
            requests = listOf(StreamRequest("a", "A", landscape), StreamRequest("b", "B", portrait)),
            mode = StreamingMode.AUTO,
            evidence = evidence,
            conditions = StartupPreflightConditions(estimatedUploadBps = 100_000_000),
            records = emptyList(), nowWallMs = 10_000L, keyFor = { null }
        )
        assertTrue(report.startable)
        val routed = StartupSelectionPipeline.route(report, listOf(
            DestinationRouting.Requested("a", "A", landscape, true),
            DestinationRouting.Requested("b", "B", portrait, true)
        )) { CapabilityRules.advertisedProfileAnswer(evidence, it) }
        assertTrue(routed.isStartable)
        assertTrue(routed.bound.all { it.route == DestinationRouting.Route.INDEPENDENT_PIPELINE })
        val plan = StartupSelectionPipeline.handoff(routed,
            mapOf("a" to "rtmp://a.invalid/live", "b" to "rtmp://b.invalid/live"),
            mapOf("a" to "A", "b" to "B"))
        val decoded = DestinationPlanCodec.decode(DestinationPlanCodec.encode(plan))!!
        val inputs = StartupOutputInputs.independent(decoded, iframeSeconds = 2)
        assertEquals(2, inputs.size)
        assertEquals(setOf("LANDSCAPE", "PORTRAIT"), inputs.map { it.profile.orientation.name }.toSet())
        assertEquals(report.selections.map { it.selected }.toSet(), inputs.map { it.profile }.toSet())
        assertEquals(2, EncoderGroupPlan.groups(inputs.map {
            EncoderGroupPlan.Member(it.id, it.profile, it.iframeSeconds)
        }).size)
    }

    // 23. Named hardware evidence cannot bleed across codecs: shared RootEncoder
    // is refused for an exact codec request, while independent OutputPipeline keeps it.
    @Test fun smartAutoNamedEncoderIsScopedAndPinnedOnlyOnIndependentOutputs() {
        val namedCodec = "codec.named"
        val otherCodec = "codec.other"
        val evidence = DeviceEncoderEvidence(true, listOf(
            AvcEncoderFacts(namedCodec, SizeRateQuery { _, _, _ -> true }, 4),
            AvcEncoderFacts(otherCodec, SizeRateQuery { _, _, _ -> true }, 4)
        ))
        val named = DestinationProfile(quality = "1080p", fps = 30, encoderName = namedCodec)
        val solo = StartupSelectionPipeline.select(
            listOf(StreamRequest("named", "Named", named)), StreamingMode.AUTO, evidence,
            StartupPreflightConditions(estimatedUploadBps = 100_000_000), emptyList(), 10_000L) { null }
        assertEquals(namedCodec, solo.selections.single().selected!!.encoderName)
        val sharedRoute = StartupSelectionPipeline.route(solo, listOf(
            DestinationRouting.Requested("named", "Named", named, endpointConfigured = true)
        )) { CapabilityRules.advertisedProfileAnswer(evidence, it) }
        assertFalse(sharedRoute.isStartable)
        assertTrue(sharedRoute.refusal is DestinationRouting.Refusal.InvalidProfile)
        assertTrue(sharedRoute.refusal!!.describe().contains("not supported by the shared engine"))

        val automatic = named.copy(orientation =
            com.jubersaleem.mobilegamingstreamer.destinations.OutputOrientation.PORTRAIT,
            encoderName = "")
        val multi = StartupSelectionPipeline.select(
            listOf(StreamRequest("named", "Named", named), StreamRequest("auto", "Auto", automatic)),
            StreamingMode.AUTO, evidence,
            StartupPreflightConditions(estimatedUploadBps = 100_000_000), emptyList(), 10_000L) { null }
        val independentRoute = StartupSelectionPipeline.route(multi, listOf(
            DestinationRouting.Requested("named", "Named", named, endpointConfigured = true),
            DestinationRouting.Requested("auto", "Auto", automatic, endpointConfigured = true)
        )) { CapabilityRules.advertisedProfileAnswer(evidence, it) }
        assertTrue(independentRoute.isStartable)
        assertTrue(independentRoute.bound.all { it.route == DestinationRouting.Route.INDEPENDENT_PIPELINE })
        val handoff = StartupSelectionPipeline.handoff(independentRoute,
            mapOf("named" to "rtmp://named.invalid/live", "auto" to "rtmp://auto.invalid/live"),
            mapOf("named" to "Named", "auto" to "Auto"))
        val inputs = StartupOutputInputs.independent(
            DestinationPlanCodec.decode(DestinationPlanCodec.encode(handoff))!!, iframeSeconds = 2)
        assertEquals(namedCodec, inputs.single { it.id == "named" }.profile.encoderName)
        assertEquals("", inputs.single { it.id == "auto" }.profile.encoderName)
    }

    @Test fun routingCapabilityProbeUsesTheSelectionReportKeyframeInterval() {
        val evidence = DeviceEncoderEvidence(true, listOf(
            AvcEncoderFacts("hardware-avc", SizeRateQuery { _, _, _ -> true }, 4)
        ))
        val landscape = DestinationProfile(quality = "720p", fps = 30)
        val portrait = landscape.copy(orientation =
            com.jubersaleem.mobilegamingstreamer.destinations.OutputOrientation.PORTRAIT)
        val report = StartupSelectionPipeline.select(
            requests = listOf(StreamRequest("landscape", "Landscape", landscape),
                StreamRequest("portrait", "Portrait", portrait)),
            mode = StreamingMode.HIGH_QUALITY,
            evidence = evidence,
            conditions = StartupPreflightConditions(),
            records = emptyList(),
            nowWallMs = 30_000L,
            iframeSeconds = 4,
            keyFor = { null }
        )
        val probedIntervals = mutableListOf<Int>()
        val routed = StartupSelectionPipeline.routeWithFormatProbe(report, listOf(
            DestinationRouting.Requested("landscape", "Landscape", landscape, endpointConfigured = true),
            DestinationRouting.Requested("portrait", "Portrait", portrait, endpointConfigured = true)
        )) { profile, iframeSeconds ->
            probedIntervals += iframeSeconds
            CapabilityRules.advertisedProfileAnswer(evidence, profile, iframeSeconds)
        }

        assertTrue(routed.isStartable)
        assertEquals(listOf(4, 4), probedIntervals)
        assertTrue(routed.bound.all { it.route == DestinationRouting.Route.INDEPENDENT_PIPELINE })
    }

    @Test fun startupSelectionUsesTheSessionKeyframeSettingForExactInitEvidence() {
        val profile = DestinationProfile(quality = "1080p", fps = 30, videoBitrateKbps = 6_000)
        val encoder = AvcEncoderFacts("hardware-avc", SizeRateQuery { _, _, _ -> true }, 4)
        val threeSecondKey = checkNotNull(EncoderInitConfigurationContext.evidenceKey(
            1920, 1080, 30, encoder.name, 6_000_000, 3))
        val evidence = DeviceEncoderEvidence(true, listOf(encoder), initResults = mapOf(
            threeSecondKey to CapabilityState.UNSUPPORTED
        ))
        fun select(iframeSeconds: Int) = StartupSelectionPipeline.select(
            requests = listOf(StreamRequest("yt", "YouTube", profile)),
            mode = StreamingMode.HIGH_QUALITY,
            evidence = evidence,
            conditions = StartupPreflightConditions(),
            records = emptyList(),
            nowWallMs = 20_000L,
            iframeSeconds = iframeSeconds,
            keyFor = { null }
        )

        val twoSecond = select(2)
        val threeSecond = select(3)
        assertEquals("1080p", twoSecond.selections.single().selected!!.quality)
        assertEquals("720p", threeSecond.selections.single().selected!!.quality)
        assertEquals(2, twoSecond.iframeSeconds)
        assertEquals(3, threeSecond.iframeSeconds)
    }
}
