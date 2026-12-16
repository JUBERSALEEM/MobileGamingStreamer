package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.*
import org.junit.Test

/** Advisory → viewable-surface application is a clamp; it never loosens limits. */
class SmartAutoAdvisoryTest {

    @Test fun previewCapIsMinOfPlanAndAdvisory() {
        val decision = decisionOf(action = RuntimeAdaptationCoordinator.Action.OPTIONAL_WORK_OFF,
            previewCapFps = 30, encodedCapFps = null, optionalWorkOff = true)
        assertEquals(30, SmartAutoAdvisory.previewCap(60, decision))
        assertEquals(20, SmartAutoAdvisory.previewCap(20, decision)) // never raises above plan
        assertEquals(60, SmartAutoAdvisory.previewCap(60, null))
    }

    @Test fun encodedCapFollowsDecisionOnly() {
        val decision = decisionOf(action = RuntimeAdaptationCoordinator.Action.EMERGENCY,
            previewCapFps = 15, encodedCapFps = 15, optionalWorkOff = true)
        assertEquals(15, SmartAutoAdvisory.encodedCap(decision))
        assertNull(SmartAutoAdvisory.encodedCap(null))
        val planOnly = decisionOf(action = RuntimeAdaptationCoordinator.Action.HOLD,
            previewCapFps = 60, encodedCapFps = null, optionalWorkOff = false)
        assertNull(SmartAutoAdvisory.encodedCap(planOnly))
    }

    @Test fun optionalWorkOffAndSceneEffectsFollowDecision() {
        val on = decisionOf(action = RuntimeAdaptationCoordinator.Action.HOLD, previewCapFps = 60,
            encodedCapFps = null, optionalWorkOff = false)
        assertFalse(SmartAutoAdvisory.optionalWorkOff(on))
        assertTrue(SmartAutoAdvisory.sceneEffectsAllowed(on))
        val off = decisionOf(action = RuntimeAdaptationCoordinator.Action.EMERGENCY, previewCapFps = 15,
            encodedCapFps = 15, optionalWorkOff = true)
        assertTrue(SmartAutoAdvisory.optionalWorkOff(off))
        assertFalse(SmartAutoAdvisory.sceneEffectsAllowed(off))
        assertTrue(SmartAutoAdvisory.optionalWorkOff(null).not())
        assertTrue(SmartAutoAdvisory.sceneEffectsAllowed(null))
    }

    @Test fun staleSessionRefusesActing() {
        val stale = decisionOf(action = RuntimeAdaptationCoordinator.Action.HOLD, previewCapFps = 60,
            encodedCapFps = null, optionalWorkOff = false, sessionStale = true)
        assertTrue(SmartAutoAdvisory.sessionStale(stale))
        assertTrue(SmartAutoAdvisory.sessionStale(null))
        val fresh = decisionOf(action = RuntimeAdaptationCoordinator.Action.HOLD, previewCapFps = 60,
            encodedCapFps = null, optionalWorkOff = false, sessionStale = false)
        assertFalse(SmartAutoAdvisory.sessionStale(fresh))
    }

    private fun decisionOf(action: RuntimeAdaptationCoordinator.Action, previewCapFps: Int,
                           encodedCapFps: Int?, optionalWorkOff: Boolean, sessionStale: Boolean = false): RuntimeAdaptationCoordinator.Decision {
        val ev = RuntimePerformanceEvidence(1L)
        val snapshot = ev.snapshot(1_000L, RuntimePerformanceEvidence.EvidenceInput(
            sessionId = if (sessionStale) 2L else 1L, atMs = 1_000L,
            device = RuntimePerformanceEvidence.Device(thermalStatus = 0, thermalStatusAtMs = 1_000L)))
        return RuntimeAdaptationCoordinator.Decision(
            action = action, reason = "", previewCapFps = previewCapFps, encodedCapFps = encodedCapFps,
            optionalWorkOff = optionalWorkOff, fpsSuggested = null, resolutionSuggested = null,
            restoreEligible = false, evidence = snapshot,
            thermalLevel = ThermalAdaptivePolicy.Level.NORMAL,
            memoryLevel = MemoryPressurePolicy.Level.OK,
            cpuGpuLevel = CpuGpuPressurePolicy.Level.NORMAL
        )
    }

    private fun Boolean.not() = !this
}
