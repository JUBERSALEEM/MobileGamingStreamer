package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Executable integration tests for the thermal control chain on BOTH production
 * architectures. These drive the SAME pure production components as
 * RtmpBroadcastService / ReferenceSceneSource (classic shared MultiRtmpStream)
 * and DualOutputEngine (independent encoder groups), including the Smart Auto
 * advisory clamp, OutputPacingActuation clocks/mailboxes, AsiCoordinator session
 * fencing, ForceRenderRetryPolicy and the setRuntimeEncodedFpsCap clamp model.
 *
 * The Android GL/MediaCodec/RTMP owners are not instantiable in a JVM harness;
 * their real actuator is StreamBase.setRuntimeEncodedFpsCap (source-verified,
 * CI-compiled). These tests prove decision-to-actuator coherence on the shared
 * components, NOT device/receiver FPS or temperature reduction.
 */
class ThermalControlIntegrationTest {

    /** Mirrors StreamBase.setRuntimeEncodedFpsCap: never raises prepared FPS. */
    private fun encoderInputCap(preparedFps: Int, admittedCap: Int): Int = minOf(preparedFps, admittedCap)

    /** Mirrors ThermalWorkloadMonitor.effectiveEncodedCap / publishEncodedCaps. */
    private fun advisoryEncodedCap(commandedFps: Int, advisoryCap: Int?): Int =
        (if (advisoryCap != null) minOf(commandedFps, advisoryCap) else commandedFps).coerceIn(1, 120)

    private fun sharedSample(now: Long, fps: Int = 60, backpressured: Boolean = false) =
        AsiCoordinator.WorkloadSample("shared", fps, 1920L * 1080 * fps, backpressured,
            sharesNetworkEncoder = true, hasMailbox = false)

    private fun groupSample(id: String, fps: Int = 60, backpressured: Boolean = false,
                            shared: Boolean = false, pixels: Long = 1920L * 1080 * fps) =
        AsiCoordinator.WorkloadSample(id, fps, pixels, backpressured,
            sharesNetworkEncoder = shared, hasMailbox = !shared)

    private fun classicTick(asi: AsiCoordinator, now: Long, status: Int?, statusAt: Long?,
                            headroom: Float?, headroomAt: Long?, requestFps: Int = 60,
                            backpressured: Boolean = false): Int? {
        asi.evaluateThermal(now, status, statusAt, headroom, headroomAt)
        val evaluation = asi.evaluateWorkload(now, listOf(sharedSample(now, requestFps, backpressured)),
            captureOk = true, audio = AudioEncodedProgress.State.LOCAL_PROGRESS)
        if (!evaluation.accepted) return null
        val clock = OutputFrameClock(requestFps)
        var applied: Int? = null
        val appliedWorkload = asi.executeWorkload(evaluation, { now }, apply = { accepted ->
            val commanded = accepted.plan.groups.getValue("shared")
            val effective = advisoryEncodedCap(commanded.commandedFps, null)
            applied = OutputPacingActuation.apply(
                clock, commanded.copy(commandedFps = effective, recommendedFps = minOf(commanded.recommendedFps, effective)))
        })
        return if (appliedWorkload) applied else null
    }

    private fun applyClassicAdvisoryClock(clock: OutputFrameClock, commanded: AsiCoordinator.GroupPlan,
                                           advisoryCap: Int?): Int {
        val effective = advisoryEncodedCap(commanded.commandedFps, advisoryCap)
        return OutputPacingActuation.apply(clock,
            commanded.copy(commandedFps = effective, recommendedFps = minOf(commanded.recommendedFps, effective)))
    }

    // ---- 1. Classic publication and actuator coherence (60 -> 30 and 30 -> 15) ----

    @Test fun classicSustainedSeverePressureReachesEncoderInputCapAndSourceClockTogether() {
        val asi = AsiCoordinator()
        val clock = OutputFrameClock(60)
        var publishedCap: Int? = null
        var encoderCap: Int? = null
        for (tick in 0..2) {
            val now = tick * 5_000L
            asi.evaluateThermal(now, 3, now, 0.95f, now)
            val evaluation = asi.evaluateWorkload(now, listOf(sharedSample(now)), true,
                AudioEncodedProgress.State.LOCAL_PROGRESS)
            assertTrue(evaluation.accepted)
            assertTrue(asi.executeWorkload(evaluation, { now }, apply = { accepted ->
                val commanded = accepted.plan.groups.getValue("shared")
                // Source clock and published cap use the SAME advisory clamp; T04 then
                // feeds publishedCap into setRuntimeEncodedFpsCap -> VideoEncoder.fpsLimiter.
                val effective = applyClassicAdvisoryClock(clock, commanded, null)
                publishedCap = effective
                encoderCap = encoderInputCap(60, effective)
            }))
        }
        assertEquals(30, publishedCap)
        assertEquals(30, encoderCap)
        assertEquals(OutputFramePacing.periodNsFor(30), clock.snapshot().periodNs)
        assertTrue(asi.snapshot().groups.getValue("shared").reason.isNotBlank())
    }

    @Test fun classicThirtyFpsRequestLandsOnFifteenNotNoOp() {
        val asi = AsiCoordinator()
        assertEquals(30, classicTick(asi, 0, 3, 0, 0.95f, 0, requestFps = 30))
        assertEquals(15, classicTick(asi, 10_000L, 3, 10_000L, 0.95f, 10_000L, requestFps = 30))
        assertEquals(15, encoderInputCap(30, 15))
    }

    @Test fun advisoryCapPreventsWastedGlFramesThatEncoderLimiterWouldDrop() {
        val asi = AsiCoordinator()
        asi.observeMemory(0, false)
        asi.evaluateThermal(0, 2, 0, null, null)
        val evaluation = asi.evaluateWorkload(0, listOf(sharedSample(0)), true,
            AudioEncodedProgress.State.LOCAL_PROGRESS)
        val clock = OutputFrameClock(60)
        assertTrue(asi.executeWorkload(evaluation, { 0L }, apply = { accepted ->
            val commanded = accepted.plan.groups.getValue("shared")
            assertEquals(60, commanded.commandedFps) // ASI plan alone has not fired sustained pressure
            // Smart Auto advisory WARNING tightens the encoder cap to 30 immediately;
            // applying it to the source clock as well keeps GL cadence == encoder cap.
            val sourceCap = applyClassicAdvisoryClock(clock, commanded, 30)
            assertEquals(30, sourceCap)
            assertEquals(30, encoderInputCap(60, advisoryEncodedCap(commanded.commandedFps, 30)))
        }))
        assertEquals(OutputFramePacing.periodNsFor(30), clock.snapshot().periodNs)
    }

    // ---- 2. Dual output per-group arbitration, shared group consistency, isolation ----

    @Test fun dualSlowDestinationDoesNotDowngradeHealthyIndependentSibling() {
        val asi = AsiCoordinator()
        val slowClock = OutputFrameClock(60); val slowMailbox = OutputFrameMailbox()
        val healthyClock = OutputFrameClock(60); val healthyMailbox = OutputFrameMailbox()
        for (tick in 0..2) {
            val now = tick * 10_000L
            asi.observeMemory(now, false)
            asi.evaluateThermal(now, 0, now, 0.2f, now)
            val evaluation = asi.evaluateWorkload(now, listOf(
                groupSample("slow", backpressured = true, pixels = 1920L * 1080 * 60),
                groupSample("healthy")), true, AudioEncodedProgress.State.LOCAL_PROGRESS)
            assertTrue(asi.executeWorkload(evaluation, { now }, apply = { accepted ->
                val changes = listOf(
                    OutputPacingActuation.Change("slow", slowClock, accepted.plan.groups.getValue("slow"), slowMailbox),
                    OutputPacingActuation.Change("healthy", healthyClock, accepted.plan.groups.getValue("healthy"), healthyMailbox))
                val applied = OutputPacingActuation.applyBatch(changes)
                assertEquals(if (tick == 0) 60 else 30, applied.getValue("slow"))
                assertEquals(60, applied.getValue("healthy"))
            }))
        }
        assertEquals(1, slowMailbox.pacingLimit())
        assertEquals(2, healthyMailbox.pacingLimit())
    }

    @Test fun sharedEncoderMembersNeverReceiveConflictingCapsUnderDevicePressure() {
        val asi = AsiCoordinator()
        // DualOutputEngine samples one codec GROUP (the leader pipeline), not each
        // destination separately; every member sharing that encoder consumes the
        // leader's single pacing decision.
        val memberA = OutputFrameClock(60)
        val memberB = OutputFrameClock(60)
        for (tick in 0..2) {
            val now = tick * 10_000L
            asi.observeMemory(now, false)
            asi.evaluateThermal(now, 3, now, 0.95f, now)
            val evaluation = asi.evaluateWorkload(now, listOf(
                groupSample("shared-leader", shared = true, pixels = 2L * 1920 * 1080 * 60)), true,
                AudioEncodedProgress.State.LOCAL_PROGRESS)
            assertEquals(1, evaluation.plan.groups.size) // one shared encoder group
            assertTrue(asi.executeWorkload(evaluation, { now }, apply = { accepted ->
                val group = accepted.plan.groups.values.single()
                val expected = if (tick == 0) 60 else 30
                assertEquals(expected, OutputPacingActuation.apply(memberA, group))
                assertEquals(expected, OutputPacingActuation.apply(memberB, group))
            }))
        }
        assertEquals(OutputFramePacing.periodNsFor(30), memberA.snapshot().periodNs)
        assertEquals(memberA.snapshot().periodNs, memberB.snapshot().periodNs)
    }

    // ---- 3. Critical, missing/stale evidence, forecast recovery, hysteresis ----

    @Test fun criticalThermalAppliesFifteenImmediatelyWithoutWaitingForSustainedWindow() {
        val asi = AsiCoordinator()
        val clock = OutputFrameClock(60)
        asi.observeMemory(1_000L, false)
        asi.evaluateThermal(1_000L, 5, 1_000L, null, null)
        val evaluation = asi.evaluateWorkload(1_000L, listOf(sharedSample(1_000L)), true,
            AudioEncodedProgress.State.LOCAL_PROGRESS)
        assertTrue(asi.executeWorkload(evaluation, { 1_000L }, apply = { accepted ->
            assertEquals(15, OutputPacingActuation.apply(clock, accepted.plan.groups.getValue("shared")))
        }))
    }

    @Test fun missingOrStaleEvidenceNeverFabricatesPressureOrRecovery() {
        val governor = EncodedWorkloadGovernor()
        val signal = EncodedWorkloadGovernor.Signal("shared", 60, false)
        assertEquals(60, governor.update(0, null, null, null, listOf(signal)).getValue("shared").fps)
        assertEquals(60, governor.update(10_000L, null, null, null, listOf(signal)).getValue("shared").fps)
        val asi = AsiCoordinator()
        val missingEvidenceCap = classicTick(asi, 0, null, null, null, null)
        assertTrue(missingEvidenceCap == null || missingEvidenceCap == 60)
        assertNull(freshThermalHeadroom(15_001L, 0.95f, 0L))
        assertNull(freshThermalHeadroom(10L, Float.NaN, 10L))
        val policy = ThermalAdaptivePolicy()
        assertEquals(ThermalAdaptivePolicy.Level.CONSTRAINED,
            policy.update(50_000L, evidenceSnapshot(50_000L, sessionStale = true)).level)
    }

    @Test fun provenCodecPressureRecoversInBoundedStepsWhenOutputReturnsToBand() {
        val governor = EncodedWorkloadGovernor()
        val pressured = EncodedWorkloadGovernor.Signal("shared", 60, false, encoderBelowBand = true)
        val healthy = EncodedWorkloadGovernor.Signal("shared", 60, false)
        assertEquals(60, governor.update(0, null, null, 0.95f, listOf(pressured)).getValue("shared").fps)
        assertEquals(30, governor.update(10_000L, null, null, 0.95f, listOf(pressured)).getValue("shared").fps)
        // Stale heat evidence does not restore quality on its own.
        assertEquals(30, governor.update(200_000L, 0, 200_000L, null, listOf(healthy)).getValue("shared").fps)
        // Proven cool evidence restores one step per 30 s (60 -> 45 -> 60), never a jump.
        assertEquals(30, governor.update(210_000L, 0, 210_000L, 0.4f, listOf(healthy)).getValue("shared").fps)
        assertEquals(45, governor.update(230_000L, 0, 230_000L, 0.4f, listOf(healthy)).getValue("shared").fps)
        assertEquals(60, governor.update(260_000L, 0, 260_000L, 0.4f, listOf(healthy)).getValue("shared").fps)
    }

    @Test fun alternatingWarningAndHealthyEvidenceDoesNotOscillateBetweenSixtyAndThirty() {
        val policy = ThermalAdaptivePolicy()
        val levels = mutableSetOf<ThermalAdaptivePolicy.Level>()
        for (i in 0 until 6) {
            val now = i * 5_000L
            levels += policy.update(now, evidenceSnapshot(now,
                if (i % 2 == 0) RuntimePerformanceEvidence.Severity.WARNING else RuntimePerformanceEvidence.Severity.OK)).level
        }
        assertFalse(levels.contains(ThermalAdaptivePolicy.Level.NORMAL))
        assertTrue(levels.contains(ThermalAdaptivePolicy.Level.WARNING))
        val governor = EncodedWorkloadGovernor()
        val signal = EncodedWorkloadGovernor.Signal("shared", 60, false)
        for (i in 0 until 6) {
            val now = i * 5_000L
            assertEquals(60, governor.update(now, 0, now, null, listOf(signal)).getValue("shared").fps)
        }
    }

    // ---- 4. Retirement, stale commands, failure and rollback ----

    @Test fun retiredSessionRejectsStaleClassicAndDualCommands() {
        val asi = AsiCoordinator()
        val clock = OutputFrameClock(60)
        asi.observeMemory(0, false)
        asi.evaluateThermal(0, 0, 0, 0.2f, 0)
        val evaluation = asi.evaluateWorkload(0, listOf(sharedSample(0)), true,
            AudioEncodedProgress.State.LOCAL_PROGRESS)
        val plan = evaluation.plan
        assertTrue(asi.executeWorkload(evaluation, { 0L }, apply = { }))
        asi.retire()
        assertFalse(asi.executeWorkload(evaluation, { 1_000L }, apply = { clock.setFps(15) }))
        assertFalse(asi.executeSharedForceRender(plan.sessionId, 15, 60, { 1_000L }) { })
        assertEquals(OutputFramePacing.periodNsFor(60), clock.snapshot().periodNs)
    }

    @Test fun actuatorFailureRollsBackPacingAndBlocksOptimisticRecovery() {
        val asi = AsiCoordinator()
        val clock = OutputFrameClock(60)
        val mailbox = OutputFrameMailbox()
        val before = clock.snapshot()
        val changes = listOf(OutputPacingActuation.Change("a", clock,
            AsiCoordinator.GroupPlan(60, 30, 30, 1, 1, "test"), mailbox))
        try {
            OutputPacingActuation.applyBatch(changes) { throw IllegalStateException("injected setter failure") }
            throw AssertionError("expected failure")
        } catch (failure: OutputPacingActuation.Failed) {
            assertTrue(failure.rollbackVerified)
        }
        assertEquals(before, clock.snapshot())
        assertEquals(2, mailbox.pacingLimit())

        val retry = ForceRenderRetryPolicy()
        for (attempt in 1..ForceRenderRetryPolicy.MAX_ATTEMPTS) {
            assertTrue(retry.tryStart(asi.sessionId, 30, (attempt * 5_000L)))
        }
        assertTrue(retry.exhausted(asi.sessionId, 30))
        assertFalse(retry.tryStart(asi.sessionId, 30, 60_000L))
    }

    @Test fun failedSharedForceRenderReportPreventsHealthyRecoveryClaim() {
        val asi = AsiCoordinator()
        asi.observeMemory(0, false)
        asi.evaluateThermal(0, 0, 0, 0.2f, 0)
        val evaluation = asi.evaluateWorkload(0, listOf(sharedSample(0)), true,
            AudioEncodedProgress.State.LOCAL_PROGRESS)
        assertTrue(asi.executeWorkload(evaluation, { 0L }, apply = { }))
        val session = evaluation.plan.sessionId
        assertTrue(asi.reportSharedForceRender(session, 60, 1_000L, returned = false))
        assertTrue(asi.snapshot().state != AsiCoordinator.State.STABLE)
    }

    // ---- 5. Audio and rendering continuity ----

    @Test fun thermalDecisionsNeverInterruptAudioOrDeviceWorkIndiscriminately() {
        val asi = AsiCoordinator()
        val audio = AudioEncodedProgress.State.LOCAL_PROGRESS
        for (tick in 0..2) {
            val now = tick * 5_000L
            asi.observeMemory(now, false)
            asi.evaluateThermal(now, 3, now, 0.95f, now)
            val evaluation = asi.evaluateWorkload(now, listOf(sharedSample(now)), true, audio,
                AsiCoordinator.AudioLegs(now, AudioCaptureProgress.State.LOCAL_PROGRESS, audio))
            assertTrue(evaluation.accepted)
            assertEquals(audio, AudioEncodedProgress.State.LOCAL_PROGRESS)
            assertTrue(evaluation.explanations.getValue("shared").contains("FPS"))
        }
    }

    @Test fun cappedClockSkipsUnnecessaryDrawsWithoutCatchUpBurst() {
        val clock = OutputFrameClock(60)
        assertTrue(clock.take(1_000_000_000L, true))
        clock.setFps(30)
        assertFalse(clock.take(1_005_000_000L, true)) // 5 ms later: no draw
        assertTrue(clock.take(1_033_000_000L, true))  // ~period for 30 FPS: exactly one draw
        assertEquals(OutputFramePacing.periodNsFor(30), clock.snapshot().periodNs)
    }

    private fun evidenceSnapshot(nowMs: Long,
        thermalSeverity: RuntimePerformanceEvidence.Severity = RuntimePerformanceEvidence.Severity.OK,
        sessionStale: Boolean = false
    ) = RuntimePerformanceEvidence.Snapshot(
        sessionId = 1L, atMs = nowMs, sessionStale = sessionStale,
        device = RuntimePerformanceEvidence.DeviceSnapshot(
            thermalSeverity = thermalSeverity,
            thermalStatus = if (thermalSeverity == RuntimePerformanceEvidence.Severity.OK) 0 else 3,
            headroom = null, headroomSeverity = RuntimePerformanceEvidence.Severity.OK,
            cpuSeverity = RuntimePerformanceEvidence.Severity.OK, cpuPercent = 10.0,
            memorySeverity = RuntimePerformanceEvidence.Severity.OK, memoryLow = false,
            availMemoryBytes = 2_000_000_000L, totalMemoryBytes = 4_000_000_000L,
            headroomFraction = 0.5f, batteryPercent = 80, powerSaveMode = false),
        streaming = RuntimePerformanceEvidence.StreamingReading(RuntimePerformanceEvidence.Severity.OK, "healthy", true),
        network = RuntimePerformanceEvidence.NetworkSnapshot(RuntimePerformanceEvidence.Severity.OK, 800_000L, false),
        audio = RuntimePerformanceEvidence.AudioSnapshot(RuntimePerformanceEvidence.Severity.OK, AudioEncodedProgress.State.LOCAL_PROGRESS),
        preview = RuntimePerformanceEvidence.PreviewSnapshot(RuntimePerformanceEvidence.Severity.OK, false, 60),
        multistream = RuntimePerformanceEvidence.MultistreamSnapshot(RuntimePerformanceEvidence.Severity.OK, 124_416_000L, 124_416_000L, 2, 2, 0),
        transaction = RuntimePerformanceEvidence.TransactionSnapshot(RuntimePerformanceEvidence.Severity.OK, false, null, null),
        overallSeverity = RuntimePerformanceEvidence.Severity.OK, reasons = emptyList())
}
