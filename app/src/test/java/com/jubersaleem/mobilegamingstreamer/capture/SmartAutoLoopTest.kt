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

    @Test fun validThenEarlierTimestampIsRefusedWithoutEvaluatorAndCacheUntouched() {
        var calls = 0
        val loop = SmartAutoLoop(5_000L) { _, _ -> calls++; Decision(RuntimeAdaptationCoordinator.Action.HOLD) }
        assertNotNull(loop.evaluate(3_000L, warmInputs()))   // first valid evaluation
        // A backwards timestamp must refuse: no evaluator call, no cache corruption.
        assertNull(loop.evaluate(2_000L, warmInputs()))
        assertEquals(1, calls)
        // The cached decision from the valid evaluation is still served to valid callers.
        assertNotNull(loop.evaluate(3_500L, warmInputs()))
        assertEquals(1, calls)
    }

    @Test fun repeatedEqualTimestampReusesCachedDecisionWithinInterval() {
        var calls = 0
        val loop = SmartAutoLoop(5_000L) { _, _ -> calls++; Decision(RuntimeAdaptationCoordinator.Action.HOLD) }
        val d1 = loop.evaluate(3_000L, warmInputs())
        val d2 = loop.evaluate(3_000L, warmInputs())  // same ms — cadence-satisfied
        val d3 = loop.evaluate(3_000L, warmInputs())
        assertNotNull(d1); assertNotNull(d2); assertNotNull(d3)
        assertSame(d1, d2); assertSame(d1, d3)
        assertEquals(1, calls)
    }

    @Test fun backwardsTimeAfterForceEvaluationIsRefusedAndCacheUntouched() {
        var calls = 0
        val loop = SmartAutoLoop(60_000L) { _, _ -> calls++; Decision(RuntimeAdaptationCoordinator.Action.HOLD) }
        val d1 = loop.evaluate(1_000L, warmInputs())
        // Force evaluates regardless of cadence (even within interval).
        val d2 = loop.evaluate(4_000L, warmInputs(), force = true)
        assertEquals(2, calls)
        assertNotSame(d1, d2)
        // Backwards timestamp after the force evaluation: refused, no new evaluation.
        assertNull(loop.evaluate(3_500L, warmInputs()))
        assertEquals(2, calls)
        // Cache still serves a valid later caller.
        assertNotNull(loop.evaluate(4_500L, warmInputs()))
        assertEquals(2, calls)
    }

    @Test fun retireAndHandoverNeverLeakOldCachedDecisions() {
        var calls = 0
        val loop = SmartAutoLoop(5_000L) { _, _ -> calls++; Decision(RuntimeAdaptationCoordinator.Action.HOLD) }
        assertNotNull(loop.evaluate(1_000L, warmInputs()))
        loop.retire()
        assertNull(loop.evaluate(2_000L, warmInputs()))  // retired: refused
        assertEquals(1, calls)
        // A fresh loop instance (session handover) starts uncached and evaluates.
        val handover = SmartAutoLoop(5_000L) { _, _ -> calls++; Decision(RuntimeAdaptationCoordinator.Action.HOLD) }
        assertNotNull(handover.evaluate(2_100L, warmInputs()))
        assertEquals(2, calls)
        assertNotNull(handover.evaluate(2_200L, warmInputs()))
        assertEquals(2, calls)  // cadence satisfied after handover evaluation
    }

    @Test fun fullNeverRidesShallowEvenAfterBackwardsThenValidTime() {
        var calls = 0
        val loop = SmartAutoLoop(5_000L) { _, _ -> calls++; Decision(RuntimeAdaptationCoordinator.Action.HOLD) }
        val shallow = loop.evaluate(1_000L, warmInputs())
        // Backwards refusal — should not change the cache state.
        assertNull(loop.evaluate(500L, warmInputs()))
        // FULL must never reuse the shallow cached decision — fresh evaluation.
        val full = loop.evaluate(1_500L, deepInputs())
        assertNotNull(shallow); assertNotNull(full)
        assertEquals(2, calls)
        assertNotSame(shallow, full)
        // A shallow caller after that inside cadence rides the FULL decision.
        val shallow2 = loop.evaluate(2_000L, warmInputs())
        assertSame(full, shallow2)
        assertEquals(2, calls)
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
