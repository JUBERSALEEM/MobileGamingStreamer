package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Executable JVM tests for multi-stream aggregate thermal optimizations.
 * These drive the real production policies ([MultiStreamThermalPressure],
 * [AsiCoordinator], [EncodedWorkloadGovernor], [PerOutputThermalPolicy],
 * [RuntimeAdaptationCoordinator], [SmartAutoAdvisory], [ThermalWorkloadPolicy])
 * with injected clocks and evidence. They prove decision coherence, NOT device
 * temperature or receiver-side encoded FPS.
 */
class MultiStreamThermalOptimizationTest {

    private fun sample(id: String, fps: Int = 60, pixels: Long = 1920L * 1080 * fps,
                       shared: Boolean = false, backpressured: Boolean = false) =
        AsiCoordinator.WorkloadSample(id, fps, pixels, backpressured,
            sharesNetworkEncoder = shared, hasMailbox = !shared)

    private fun tick(asi: AsiCoordinator, now: Long, status: Int?, headroom: Float?,
                     samples: List<AsiCoordinator.WorkloadSample>): AsiCoordinator.WorkloadEvaluation {
        asi.observeMemory(now, false)
        asi.evaluateThermal(now, status, now, headroom, now)
        return asi.evaluateWorkload(now, samples, true, AudioEncodedProgress.State.LOCAL_PROGRESS)
    }

    @Test fun sustainedAggregateMultiStreamPressureReducesBothHealthyGroupsWithoutBackpressure() {
        val asi = AsiCoordinator()
        val samples = listOf(sample("a"), sample("b"))
        // Same mild OS warning + forecast on all ticks; neither stream backpressured.
        assertEquals(60, tick(asi, 0, 2, 0.75f, samples).plan.groups.getValue("a").commandedFps)
        val at5s = tick(asi, 5_000L, 2, 0.75f, samples)
        assertEquals(60, at5s.plan.groups.getValue("a").commandedFps)
        val at10s = tick(asi, 10_000L, 2, 0.75f, samples)
        assertEquals(30, at10s.plan.groups.getValue("a").commandedFps)
        assertEquals(30, at10s.plan.groups.getValue("b").commandedFps)
        // Sustained device-wide aggregate excess bounds speculative work on every
        // active group (a single slow consumer would only affect its own slots).
        assertEquals(1, at10s.plan.groups.getValue("a").commandedSlots)
        assertEquals(1, at10s.plan.groups.getValue("b").commandedSlots)
        assertTrue(at10s.explanations.getValue("a").contains("multiStreamAggregatePressure=true"))
        assertTrue(at10s.explanations.getValue("b").contains("multiStreamAggregatePressure=true"))
    }

    @Test fun singleGroupOrSharedEncoderBatchNeverCountsAsAggregateMultiStreamExcess() {
        val detector = MultiStreamThermalPressure()
        assertFalse(detector.update(20_000L, listOf(sample("a", pixels = 4L * 1920 * 1080 * 60)), true, false))
        // Two destinations sharing ONE codec already submit ONE leader WorkloadSample.
        assertFalse(detector.update(20_000L, listOf(sample("shared-a", shared = true),
            sample("shared-b", shared = true)), true, false))
        val groups = listOf(sample("a"), sample("b"))
        assertFalse(detector.update(0L, groups, true, false))
        assertFalse(detector.update(9_999L, groups, true, false))
        assertTrue(detector.update(10_000L, groups, true, false))
    }

    @Test fun unknownEvidenceAndShortBurstsNeverTriggerAggregatePressure() {
        val detector = MultiStreamThermalPressure()
        val groups = listOf(sample("a"), sample("b"))
        for (tick in 0..8) {
            assertFalse(detector.update(tick * 5_000L, groups, false, false))
        }
        detector.reset()
        assertFalse(detector.update(0L, groups, true, false))
        assertFalse(detector.update(5_000L, groups, false, false))
        assertFalse(detector.update(10_000L, groups, false, false))
        detector.reset()
        // Aggregate under the conservative ceiling never triggers even with hot device.
        val light = listOf(sample("a", fps = 30, pixels = 1080L * 1920 * 30 / 3),
            sample("b", fps = 30, pixels = 1080L * 1920 * 30 / 3))
        assertFalse(detector.update(20_000L, light, true, true))
    }

    @Test fun hotBatteryAndHighEstimatedCpuEscalateMultiStreamEncodedAdmission() {
        val asi = AsiCoordinator()
        val samples = listOf(sample("a"), sample("b"))
        // OS status unavailable / cool; fresh battery proxy 45.0 C and CPU estimate 100%.
        asi.observeVitals(0L, batteryTempDeciC = 450, processCpuPercent = 100f)
        assertEquals(60, tick(asi, 0L, null, null, samples).plan.groups.getValue("a").commandedFps)
        asi.observeVitals(10_000L, batteryTempDeciC = 450, processCpuPercent = 100f)
        val pressured = tick(asi, 10_000L, null, null, samples)
        assertEquals(30, pressured.plan.groups.getValue("a").commandedFps)
        assertEquals(30, pressured.plan.groups.getValue("b").commandedFps)
        assertTrue(pressured.explanations.getValue("a").contains("deviceHeatPressure=true"))
    }

    @Test fun deviceHeatRecoveryUsesGradualGovernorCooldown() {
        val governor = EncodedWorkloadGovernor()
        val signals = listOf(EncodedWorkloadGovernor.Signal("a", 60, false),
            EncodedWorkloadGovernor.Signal("b", 60, false))
        assertEquals(60, governor.update(0L, null, null, null, signals, deviceHeat = true).getValue("a").fps)
        assertEquals(30, governor.update(10_000L, null, null, null, signals, deviceHeat = true).getValue("a").fps)
        assertEquals(30, governor.update(20_000L, 0, 20_000L, 0.2f, signals).getValue("a").fps)
        assertEquals(45, governor.update(140_000L, 0, 140_000L, 0.2f, signals).getValue("a").fps)
        assertEquals(60, governor.update(260_000L, 0, 260_000L, 0.2f, signals).getValue("a").fps)
    }

    @Test fun smartAutoThermalWarningEncodedCapClampsBothDualGroups() {
        val coordinator = RuntimeAdaptationCoordinator()
        val now = 20_000L
        val inputs = RuntimeAdaptationBridge.Inputs().apply {
            thermalStatus = 2; thermalStatusAtMs = now
            thermalHeadroom = 0.75f; thermalHeadroomAtMs = now
            batteryPercent = 80; batteryAtMs = now; powerSaveMode = false
            cpuPercent = 20.0; cpuAtMs = now
            memoryLow = false; memoryAtMs = now
            availMemoryBytes = 2_000_000_000L; totalMemoryBytes = 4_000_000_000L
        }
        // Fresh warning evidence drives ThermalAdaptivePolicy to a 30 FPS encoded cap.
        val decision = RuntimeAdaptationBridge(1L, coordinator = coordinator).evaluate(now, inputs)
        val advisoryCap = SmartAutoAdvisory.encodedCap(decision)
        assertEquals(30, advisoryCap)
        // Mirrors ThermalWorkloadMonitor.effectiveEncodedCap applied in DualOutputEngine.
        fun effective(commanded: Int) = minOf(commanded, checkNotNull(advisoryCap))
        assertEquals(30, effective(60))
        assertEquals(30, effective(45))
        assertEquals(15, effective(15))
        assertEquals(RuntimeAdaptationCoordinator.Action.OPTIONAL_WORK_OFF, decision.action)
        assertTrue(decision.thermalLevel != ThermalAdaptivePolicy.Level.NORMAL)
        // WARNING applies the encoded cap without claiming critical emergency.
        assertFalse(SmartAutoAdvisory.optionalWorkOff(decision))
        assertTrue(SmartAutoAdvisory.sceneEffectsAllowed(decision))
    }

    @Test fun criticalStartupEvidenceRefusesNewGpuAndCodecAllocation() {
        assertNull(ThermalWorkloadPolicy.startRefusal(null))
        assertNull(ThermalWorkloadPolicy.startRefusal(3, SessionAdmission.ThermalEvidence(thermalStatus = 3)))
        assertNotNull(ThermalWorkloadPolicy.startRefusal(null,
            SessionAdmission.ThermalEvidence(batteryTempDeciC = 490)))
        assertNotNull(ThermalWorkloadPolicy.startRefusal(null,
            SessionAdmission.ThermalEvidence(thermalHeadroom = 0.96f)))
        assertNotNull(ThermalWorkloadPolicy.startRefusal(4))
    }

    @Test fun singleSlowDestinationStillDoesNotPunishHealthySiblingUnderAggregateRules() {
        val asi = AsiCoordinator()
        val samples = listOf(sample("slow", backpressured = true), sample("healthy"))
        asi.observeVitals(0L, batteryTempDeciC = 320, processCpuPercent = 20f)
        tick(asi, 0L, 0, 0.2f, samples)
        val now = 20_000L
        asi.observeVitals(now, batteryTempDeciC = 320, processCpuPercent = 20f)
        val evaluation = tick(asi, now, 0, 0.2f, samples)
        assertEquals(30, evaluation.plan.groups.getValue("slow").commandedFps)
        assertEquals(60, evaluation.plan.groups.getValue("healthy").commandedFps)
        assertEquals(1, evaluation.plan.groups.getValue("slow").commandedSlots)
        assertEquals(2, evaluation.plan.groups.getValue("healthy").commandedSlots)
    }
}
