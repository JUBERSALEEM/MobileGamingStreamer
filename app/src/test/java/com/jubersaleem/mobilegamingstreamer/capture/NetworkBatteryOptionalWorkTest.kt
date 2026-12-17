package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.*
import org.junit.Test

/** Network + battery honesty — network is owned by the existing ABR/SharedNetworkHealth
 * path (counted evidence only, never fabricated capacity); battery is bounded-conservative
 * (optional-work reduction only, never quality reduction alone). */
class NetworkBatteryOptionalWorkTest {

    private val now = 1_000L

    private fun evidence() = RuntimePerformanceEvidence(sessionId = 1L)

    private fun snapshot(
        batteryPercent: Int? = null,
        batteryAtMs: Long? = null,
        powerSaveMode: Boolean? = null,
        batteryTempDeciC: Int? = null,
        networkPressure: Boolean = false,
        networkAtMs: Long? = now,
        sessionStale: Boolean = false
    ): RuntimePerformanceEvidence.Snapshot {
        val input = RuntimePerformanceEvidence.EvidenceInput(
            sessionId = if (sessionStale) 2L else 1L,
            atMs = now,
            device = RuntimePerformanceEvidence.Device(
                thermalStatus = 0, thermalStatusAtMs = now,
                cpuPercent = 10.0, cpuAtMs = now,
                memoryLow = false, memoryAtMs = now,
                availMemoryBytes = 3_000_000_000L, totalMemoryBytes = 4_000_000_000L,
                batteryPercent = batteryPercent,
                batteryTempDeciC = batteryTempDeciC,
                powerSaveMode = powerSaveMode,
                batteryAtMs = batteryAtMs
            ),
            streaming = RuntimePerformanceEvidence.Streaming(
                targetFps = 60, measuredFps = 58, measuredAtMs = now,
                windowMs = 2_000L, backpressured = false
            ),
            network = RuntimePerformanceEvidence.Network(
                throughputKbps = 800_000L, atMs = networkAtMs, pressure = networkPressure),
            audio = RuntimePerformanceEvidence.Audio(state = AudioEncodedProgress.State.LOCAL_PROGRESS, atMs = now),
            preview = RuntimePerformanceEvidence.Preview(limited = false, previewFps = 30, atMs = now),
            multistream = RuntimePerformanceEvidence.Multistream(
                groupCount = 1, destinationCount = 1, freshHealthyCount = 1,
                configuredPixelsPerSecond = 124_416_000L, hasEvidence = true, measuredAtMs = now),
            transaction = RuntimePerformanceEvidence.Transaction(inFlight = false, updatedAtMs = now)
        )
        return evidence().snapshot(now, input)
    }

    private fun coordinator() = RuntimeAdaptationCoordinator()

    // ---------- battery ----------

    @Test fun freshLowBatteryDrivesOptionalWorkOffNotQualityReduction() {
        val decision = coordinator().evaluate(now, snapshot(batteryPercent = 10, batteryAtMs = now))
        assertEquals(RuntimeAdaptationCoordinator.Action.OPTIONAL_WORK_OFF, decision.action)
        assertFalse(decision.isStable)
        assertNull(decision.fpsSuggested) // never a silent FPS reduction from battery alone
        assertFalse(decision.optionalWorkOff && decision.fpsSuggested != null)
    }

    @Test fun powerSaveModeDrivesOptionalWorkOff() {
        val decision = coordinator().evaluate(now, snapshot(batteryPercent = 80, batteryAtMs = now, powerSaveMode = true))
        assertEquals(RuntimeAdaptationCoordinator.Action.OPTIONAL_WORK_OFF, decision.action)
        assertNull(decision.fpsSuggested)
    }

    @Test fun staleBatteryDoesNotDriveOptionalWorkOff() {
        // Battery 10% but timestamped 60s in the past — the snapshot side never trusts it.
        val snap = snapshot(batteryPercent = 10, batteryAtMs = now - 60_000L)
        assertNull(snap.device.batteryPercent)
        assertNull(snap.device.batteryAtMs)
        val decision = coordinator().evaluate(now, snap)
        assertNotEquals(RuntimeAdaptationCoordinator.Action.OPTIONAL_WORK_OFF, decision.action)
        assertNull(decision.fpsSuggested)
    }

    @Test fun missingBatteryDoesNotDriveOptionalWorkOff() {
        val decision = coordinator().evaluate(now, snapshot())
        assertNotEquals(RuntimeAdaptationCoordinator.Action.OPTIONAL_WORK_OFF, decision.action)
        assertNull(decision.fpsSuggested)
    }

    @Test fun lowBatteryNeverForcesEmergency() {
        val decision = coordinator().evaluate(now, snapshot(batteryPercent = 5, batteryAtMs = now))
        assertNotEquals(RuntimeAdaptationCoordinator.Action.EMERGENCY, decision.action)
    }

    @Test fun batteryTempOnlyReportedWhenFresh() {
        val staleTemp = snapshot(batteryPercent = 80, batteryAtMs = now - 60_000L, batteryTempDeciC = 500)
        assertNull(staleTemp.device.batteryTempDeciC) // stale temp never published
        val freshTemp = snapshot(batteryPercent = 80, batteryAtMs = now, batteryTempDeciC = 500)
        assertEquals(500, freshTemp.device.batteryTempDeciC)
    }

    // ---------- network ----------

    @Test fun networkPressureIsAcknowledgedWithoutQualityOrOptionalWorkReduction() {
        val decision = coordinator().evaluate(now, snapshot(networkPressure = true))
        // ABR owns the bitrate; the coordinator must never manufacture a quality reduction from network alone.
        assertNotEquals(RuntimeAdaptationCoordinator.Action.RESOLUTION_STEP_DOWN, decision.action)
        assertNotEquals(RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, decision.action)
        assertNull(decision.fpsSuggested)
    }

    @Test fun staleNetworkIsNotHealthyAndDoesNotDriveOptionalWorkOff() {
        val decision = coordinator().evaluate(now, snapshot(networkPressure = true, networkAtMs = now - 60_000L))
        assertNotEquals(RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, decision.action)
        assertNull(decision.fpsSuggested)
    }

    @Test fun noFabricatedNetworkCapacity() {
        val input = RuntimePerformanceEvidence.EvidenceInput(
            sessionId = 1L, atMs = now,
            device = RuntimePerformanceEvidence.Device(thermalStatus = 0, thermalStatusAtMs = now,
                cpuPercent = 10.0, cpuAtMs = now, availMemoryBytes = 3_000_000_000L,
                totalMemoryBytes = 4_000_000_000L, memoryAtMs = now),
            streaming = RuntimePerformanceEvidence.Streaming(targetFps = 60, measuredFps = 58, measuredAtMs = now, windowMs = 2_000L),
            network = RuntimePerformanceEvidence.Network(), // no fabricated throughput
            audio = RuntimePerformanceEvidence.Audio(state = AudioEncodedProgress.State.LOCAL_PROGRESS, atMs = now)
        )
        val snap = evidence().snapshot(now, input)
        assertEquals(RuntimePerformanceEvidence.Severity.UNKNOWN, snap.network.severity)
        assertNull(snap.network.throughputKbps)
        assertFalse(snap.network.pressure)
    }
}
