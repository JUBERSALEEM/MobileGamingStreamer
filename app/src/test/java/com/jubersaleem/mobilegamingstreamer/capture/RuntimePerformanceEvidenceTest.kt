package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.*
import org.junit.Test

/**
 * Unified runtime performance evidence — identity fence, staleness, honest UNKNOWN,
 * severity composition and the preservation of the healthy-sibling rule.
 */
class RuntimePerformanceEvidenceTest {

    private fun input(
        now: Long = 100_000L,
        sessionId: Long = 7L,
        status: Int? = 0,
        headroom: Float? = null,
        cpuPercent: Double? = 10.0,
        memoryLow: Boolean? = false,
        avail: Long? = 2_000L * 1024L * 1024L,
        total: Long? = 4_000L * 1024L * 1024L,
        networkKbps: Long? = 800_000L,
        networkPressure: Boolean = false,
        audioState: AudioEncodedProgress.State? = AudioEncodedProgress.State.LOCAL_PROGRESS,
        previewLimited: Boolean = false,
        msHasEvidence: Boolean = true,
        msHealthy: Int = 2,
        msUnmeasured: Int = 0,
        streamingMeasured: Int? = 58,
        backpressured: Boolean = false
    ) = RuntimePerformanceEvidence.EvidenceInput(
        sessionId = sessionId,
        atMs = now,
        device = RuntimePerformanceEvidence.Device(
            thermalStatus = status, thermalHeadroom = headroom,
            thermalStatusAtMs = now, thermalHeadroomAtMs = now,
            cpuPercent = cpuPercent, cpuAtMs = now,
            memoryLow = memoryLow, memoryAtMs = now,
            availMemoryBytes = avail, totalMemoryBytes = total
        ),
        streaming = RuntimePerformanceEvidence.Streaming(
            targetFps = 60, measuredFps = streamingMeasured, measuredAtMs = now,
            windowMs = 500L, backpressured = backpressured
        ),
        network = RuntimePerformanceEvidence.Network(throughputKbps = networkKbps, atMs = now, pressure = networkPressure),
        audio = RuntimePerformanceEvidence.Audio(state = audioState, atMs = now),
        preview = RuntimePerformanceEvidence.Preview(limited = previewLimited, previewFps = 30, atMs = now),
        multistream = RuntimePerformanceEvidence.Multistream(
            groupCount = 2, destinationCount = 2, freshHealthyCount = msHealthy,
            unmeasuredCount = msUnmeasured, reservationHeld = 0,
            configuredPixelsPerSecond = 124_416_000L, hasEvidence = msHasEvidence
        ),
        transaction = RuntimePerformanceEvidence.Transaction(inFlight = false)
    )

    private fun evidence(sessionId: Long = 7L, freshnessMs: Long = 15_000L) =
        RuntimePerformanceEvidence(sessionId, freshnessMs)

    @Test fun freshHealthyEvidenceComposesCleanOverall() {
        val snap = evidence().snapshot(100_000L, input())
        assertEquals(RuntimePerformanceEvidence.Severity.OK, snap.overallSeverity)
        assertFalse(snap.sessionStale)
        assertTrue(snap.isClean)
        assertTrue(snap.reasons.isEmpty() || snap.reasons.none { it.contains("stale") })
    }

    @Test fun sessionFenceDemotesWholeSnapshotToUnknown() {
        val snap = evidence(sessionId = 7L).snapshot(100_000L, input(sessionId = 9L))
        assertTrue(snap.sessionStale)
        assertEquals(RuntimePerformanceEvidence.Severity.UNKNOWN, snap.overallSeverity)
        assertTrue(snap.reasons.any { it.contains("session") })
    }

    @Test fun staleThermalEvidenceIsNotHealthyAndIsNamed() {
        val snap = evidence().snapshot(100_000L, input().copy(
            device = RuntimePerformanceEvidence.Device(
                thermalStatus = 0, thermalStatusAtMs = 100_000L - 30_000L, // 30 s stale
                cpuPercent = 10.0, cpuAtMs = 100_000L))
        )
        assertEquals(RuntimePerformanceEvidence.Severity.UNKNOWN, snap.device.thermalSeverity)
        assertTrue(snap.reasons.any { it.contains("thermal status") })
    }

    @Test fun outOfRangeThermalStatusIsRejectedNotClamped() {
        val snap = evidence().snapshot(100_000L, input(status = 42))
        assertEquals(RuntimePerformanceEvidence.Severity.UNKNOWN, snap.device.thermalSeverity)
        assertTrue(snap.reasons.any { it.contains("out of range") })
    }

    @Test fun criticalThermalComposesCriticalSeverity() {
        val snap = evidence().snapshot(100_000L, input(status = 4))
        assertEquals(RuntimePerformanceEvidence.Severity.CRITICAL, snap.device.thermalSeverity)
        assertEquals(RuntimePerformanceEvidence.Severity.CRITICAL, snap.overallSeverity)
        assertTrue(snap.reasons.any { it.contains("critical") })
    }

    @Test fun forecastHeadroomPressuresWithoutStatusStillComposes() {
        val snap = evidence().snapshot(100_000L, input(status = null, headroom = 0.95f))
        assertEquals(RuntimePerformanceEvidence.Severity.CONSTRAINED, snap.device.thermalSeverity)
    }

    @Test fun missingMeasuredFpsStaysUnknownNeverHealthy() {
        val snap = evidence().snapshot(100_000L, input(streamingMeasured = null))
        assertEquals(RuntimePerformanceEvidence.Severity.UNKNOWN, snap.streaming.severity)
        assertEquals(RuntimePerformanceEvidence.Severity.UNKNOWN, snap.overallSeverity)
    }

    @Test fun backpressuredEncoderComposesConstrained() {
        val snap = evidence().snapshot(100_000L, input(backpressured = true))
        assertEquals(RuntimePerformanceEvidence.Severity.CONSTRAINED, snap.streaming.severity)
    }

    @Test fun lowMemoryComposesConstrainedAndUnknownIsNotHealthy() {
        val snap = evidence().snapshot(100_000L, input(memoryLow = true))
        assertEquals(RuntimePerformanceEvidence.Severity.CONSTRAINED, snap.device.memorySeverity)
        val unknown = evidence().snapshot(100_000L, input(
            memoryLow = null, avail = null, total = null))
        assertEquals(RuntimePerformanceEvidence.Severity.UNKNOWN, unknown.device.memorySeverity)
        assertEquals(RuntimePerformanceEvidence.Severity.UNKNOWN, unknown.overallSeverity)
    }

    @Test fun networkPressureComposesAndStaleNetworkDegrades() {
        val pressured = evidence().snapshot(100_000L, input(networkPressure = true))
        assertEquals(RuntimePerformanceEvidence.Severity.CONSTRAINED, pressured.network.severity)
        val stale = evidence().snapshot(100_000L, RuntimePerformanceEvidence.EvidenceInput(
            sessionId = 7L, atMs = 100_000L,
            device = RuntimePerformanceEvidence.Device(thermalStatus = 0, thermalStatusAtMs = 100_000L, cpuPercent = null),
            network = RuntimePerformanceEvidence.Network(throughputKbps = 500_000L, atMs = 100_000L - 30_000L)))
        assertEquals(RuntimePerformanceEvidence.Severity.WARNING, stale.network.severity)
    }

    @Test fun audioHealthyComposesOkAndStalledComposesConstrained() {
        val healthy = evidence().snapshot(100_000L, input(audioState = AudioEncodedProgress.State.LOCAL_PROGRESS))
        assertEquals(RuntimePerformanceEvidence.Severity.OK, healthy.audio.severity)
        val stalled = evidence().snapshot(100_000L, input(audioState = AudioEncodedProgress.State.STALLED))
        assertEquals(RuntimePerformanceEvidence.Severity.CONSTRAINED, stalled.audio.severity)
    }

    @Test fun multistreamWithAnyUnmeasuredIsHonestlyDegraded() {
        val snap = evidence().snapshot(100_000L, input(msHealthy = 1, msUnmeasured = 1))
        assertEquals(RuntimePerformanceEvidence.Severity.WARNING, snap.multistream.severity)
    }

    @Test fun transactionInFlightIsWarningAndRollbackUnverifiedIsCritical() {
        val inFlight = evidence().snapshot(100_000L, input().copy(
            transaction = RuntimePerformanceEvidence.Transaction(inFlight = true, groupId = "g1", state = "COMMITTED_DOWNSTREAM_VERIFIED")))
        assertEquals(RuntimePerformanceEvidence.Severity.OK, inFlight.transaction.severity)
        val roll = evidence().snapshot(100_000L, input().copy(
            transaction = RuntimePerformanceEvidence.Transaction(inFlight = false, groupId = "g1", state = "ROLLBACK_UNVERIFIED")))
        assertEquals(RuntimePerformanceEvidence.Severity.CRITICAL, roll.transaction.severity)
        assertEquals(RuntimePerformanceEvidence.Severity.CRITICAL, roll.overallSeverity)
    }

    @Test fun nonMonotonicTimestampsDegradeToUnknownNotHealthy() {
        val snap = evidence().snapshot(100_000L, input(now = 100_000L).copy(
            device = RuntimePerformanceEvidence.Device(
                thermalStatus = 0, thermalStatusAtMs = 200_000L, // future timestamp
                cpuPercent = 10.0, cpuAtMs = 100_000L)))
        assertEquals(RuntimePerformanceEvidence.Severity.UNKNOWN, snap.device.thermalSeverity)
    }
}
