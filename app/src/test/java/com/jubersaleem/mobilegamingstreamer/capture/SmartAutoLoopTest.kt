package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.*
import org.junit.Test

/**
 * Smart Auto — ONE owned evaluation loop, bounded cadence, session-fenced.
 * Depth-aware: a shallow caller never re-triggers a fresh full evaluation within cadence,
 * but a FULL request never reuses a shallow cached decision (it drives a fresh evaluation).
 */
class SmartAutoLoopTest {

    private fun inputs(streaming: Boolean = false, multistream: Boolean = false) =
        RuntimeAdaptationBridge.Inputs().apply {
            measuredFps = if (streaming) 58 else null
            targetFps = if (streaming) 60 else 0
            multistreamHasEvidence = multistream
            multistreamMeasuredAtMs = if (multistream) 0L else null
            configuredPixelsPerSecond = if (multistream) 100_000L else 0L
        }

    private fun deepInputs() = inputs(streaming = true, multistream = true)

    private fun warmInputs() = inputs(streaming = false, multistream = false)

    @Test fun returnsFreshDecisionWhenCachedWithinInterval() {
        var calls = 0
        val loop = SmartAutoLoop(5_000L) { now, _ -> calls++; Decision(RuntimeAdaptationCoordinator.Action.HOLD) }
        val d1 = loop.evaluate(1_000L, warmInputs())
        val d2 = loop.evaluate(2_000L, warmInputs())
        assertNotNull(d1)
        assertNotNull(d2)
        assertEquals(1, calls)
        assertSame(d1, d2)
    }

    @Test fun reEvaluatesAfterCadenceElapses() {
        var calls = 0
        val loop = SmartAutoLoop(1_000L) { now, _ -> calls++; Decision(RuntimeAdaptationCoordinator.Action.HOLD) }
        val d1 = loop.evaluate(1_000L, warmInputs())
        val d2 = loop.evaluate(10_000L, warmInputs())
        assertNotNull(d1); assertNotNull(d2)
        assertEquals(2, calls)
        assertNotSame(d1, d2)
    }

    @Test fun shallowCallerRidesACachedFullDecision() {
        var calls = 0
        val loop = SmartAutoLoop(5_000L) { now, _ -> calls++; Decision(RuntimeAdaptationCoordinator.Action.HOLD) }
        val full = loop.evaluate(1_000L, deepInputs())
        val shallow = loop.evaluate(2_000L, warmInputs())
        assertNotNull(full); assertNotNull(shallow)
        assertSame(full, shallow)
        assertEquals(1, calls)
    }

    @Test fun fullRequestNeverReusesAShallowCachedDecision() {
        var calls = 0
        val loop = SmartAutoLoop(5_000L) { now, _ -> calls++; Decision(RuntimeAdaptationCoordinator.Action.HOLD) }
        val shallow = loop.evaluate(1_000L, warmInputs())
        val full = loop.evaluate(2_000L, deepInputs())
        assertNotNull(shallow); assertNotNull(full)
        // The deeper input drives a fresh evaluation even within the cadence window.
        assertEquals(2, calls)
        assertNotSame(shallow, full)
    }

    @Test fun retireDropsDecisionAndBlocksFutureCalls() {
        var calls = 0
        val loop = SmartAutoLoop(5_000L) { now, _ -> calls++; Decision(RuntimeAdaptationCoordinator.Action.HOLD) }
        assertNotNull(loop.evaluate(1_000L, warmInputs()))
        loop.retire()
        assertNull(loop.evaluate(2_000L, warmInputs()))
        assertEquals(1, calls)
    }

    @Test fun forceBypassesCadence() {
        var calls = 0
        val loop = SmartAutoLoop(60_000L) { now, _ -> calls++; Decision(RuntimeAdaptationCoordinator.Action.HOLD) }
        loop.evaluate(1_000L, warmInputs())
        loop.evaluate(1_500L, warmInputs(), force = true)
        assertEquals(2, calls)
    }

    @Test fun nonMonotonicTimeIsNull() {
        val loop = SmartAutoLoop(5_000L) { _, _ -> Decision(RuntimeAdaptationCoordinator.Action.HOLD) }
        assertNull(loop.evaluate(-1L, warmInputs()))
    }

    private fun Decision(action: RuntimeAdaptationCoordinator.Action): RuntimeAdaptationCoordinator.Decision =
        RuntimeAdaptationCoordinator.Decision(
            action = action, reason = "", previewCapFps = 60, encodedCapFps = null,
            optionalWorkOff = false, fpsSuggested = null, resolutionSuggested = null,
            restoreEligible = false,
            evidence = evidenceSnapshot(true),
            thermalLevel = ThermalAdaptivePolicy.Level.NORMAL,
            memoryLevel = MemoryPressurePolicy.Level.OK,
            cpuGpuLevel = CpuGpuPressurePolicy.Level.NORMAL
        )

    private fun evidenceSnapshot(clean: Boolean): RuntimePerformanceEvidence.Snapshot {
        val ev = RuntimePerformanceEvidence(1L)
        return ev.snapshot(1_000L, RuntimePerformanceEvidence.EvidenceInput(
            sessionId = 1L, atMs = 1_000L,
            device = RuntimePerformanceEvidence.Device(),
            streaming = RuntimePerformanceEvidence.Streaming(targetFps = 0)))
    }
}
