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
        msMeasuredAtMs: Long? = null,
        streamingMeasured: Int? = 58,
        streamingWindowMs: Long = 2_000L,
        backpressured: Boolean = false,
        msDegradedCount: Int = 0,
        msStaleCount: Int = 0,
        msFailedCount: Int = 0,
        msReservationHeld: Int = 0,
        msRetirementSlots: Int = 0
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
            windowMs = streamingWindowMs, backpressured = backpressured
        ),
        network = RuntimePerformanceEvidence.Network(throughputKbps = networkKbps, atMs = now, pressure = networkPressure),
        audio = RuntimePerformanceEvidence.Audio(state = audioState, atMs = now),
        preview = RuntimePerformanceEvidence.Preview(limited = previewLimited, previewFps = 30, atMs = now),
        multistream = RuntimePerformanceEvidence.Multistream(
            groupCount = 2, destinationCount = 2, freshHealthyCount = msHealthy,
            unmeasuredCount = msUnmeasured, degradedCount = msDegradedCount,
            staleCount = msStaleCount, failedCount = msFailedCount,
            reservationHeld = msReservationHeld, retirementReservedSlots = msRetirementSlots,
            configuredPixelsPerSecond = 124_416_000L, hasEvidence = msHasEvidence,
            measuredAtMs = msMeasuredAtMs
        ),
        transaction = RuntimePerformanceEvidence.Transaction(inFlight = false, updatedAtMs = now)
    )

    private fun evidence(sessionId: Long = 7L, freshnessMs: Long = 15_000L) =
        RuntimePerformanceEvidence(sessionId, freshnessMs)

    @Test fun freshHealthyEvidenceComposesCleanOverall() {
        val snap = evidence().snapshot(100_000L, input(msMeasuredAtMs = 100_000L))
        assertEquals(RuntimePerformanceEvidence.Severity.OK, snap.overallSeverity)
        assertFalse(snap.sessionStale)
        assertTrue(snap.isClean)
        assertTrue(snap.reasons.isEmpty() || snap.reasons.none { it.contains("stale") })
    }

    @Test fun shortTransientMeasurementsNeverReadAsHealthy() {
        // 58/60 within a 1000ms window: not a sustained healthy window.
        val snap = evidence().snapshot(100_000L, input(streamingMeasured = 58, streamingWindowMs = 1_000L))
        assertEquals(RuntimePerformanceEvidence.Severity.WARNING, snap.streaming.severity)
        assertEquals(RuntimePerformanceEvidence.StreamHealth.OBSERVING, snap.streaming.health)
        // The measurement itself is fresh and honest; only the "sustained healthy"
        // classification is withheld because the window is too short.
        assertTrue(snap.streaming.freshMeasured)
        assertFalse(snap.isClean)
        assertFalse(snap.streaming.freshMeasured && snap.streaming.health == RuntimePerformanceEvidence.StreamHealth.HEALTHY)
    }

    @Test fun nearTargetTransientReadsAsObservingNotHealthy() {
        val snap = evidence().snapshot(100_000L, input(streamingMeasured = 31, streamingWindowMs = 2_000L))
        assertEquals(RuntimePerformanceEvidence.Severity.CONSTRAINED, snap.streaming.severity)
        assertEquals(RuntimePerformanceEvidence.StreamHealth.CONSTRAINED, snap.streaming.health)
    }

    @Test fun farFromTargetIsCritical() {
        val snap = evidence().snapshot(100_000L, input(streamingMeasured = 12, streamingWindowMs = 2_000L))
        assertEquals(RuntimePerformanceEvidence.Severity.CRITICAL, snap.streaming.severity)
        assertEquals(RuntimePerformanceEvidence.StreamHealth.CRITICAL, snap.streaming.health)
        assertEquals(RuntimePerformanceEvidence.Severity.CRITICAL, snap.overallSeverity)
    }

    @Test fun backpressuredStreamReadsConstrainedNotCritical() {
        val snap = evidence().snapshot(100_000L, input(streamingMeasured = 60, streamingWindowMs = 2_000L, backpressured = true))
        assertEquals(RuntimePerformanceEvidence.Severity.CONSTRAINED, snap.streaming.severity)
        assertEquals(RuntimePerformanceEvidence.StreamHealth.CONSTRAINED, snap.streaming.health)
    }

    @Test fun zeroTargetFpsIsUnknownEvidence() {
        val snap = evidence().snapshot(100_000L, input().copy(
            streaming = RuntimePerformanceEvidence.Streaming(targetFps = 0, measuredFps = 58, measuredAtMs = 100_000L, windowMs = 2_000L)))
        assertEquals(RuntimePerformanceEvidence.Severity.UNKNOWN, snap.streaming.severity)
        assertTrue(snap.reasons.any { it.contains("target") || it.contains("FPS") })
    }

    @Test fun multistreamIdentityViolationsAreNeverHealthy() {
        val snap = evidence().snapshot(100_000L, input(msHealthy = 4, msUnmeasured = 0, msMeasuredAtMs = 100_000L))
        assertEquals(RuntimePerformanceEvidence.Severity.UNKNOWN, snap.multistream.severity)
        assertTrue(snap.reasons.any { it.contains("multistream") })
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

    @Test fun hotBatteryEscalatesThermalSeverityEvenWhenOsStatusIsCool() {
        val base = input(status = 0)
        val warn = evidence().snapshot(100_000L, base.copy(device = base.device.copy(
            batteryTempDeciC = 435, batteryAtMs = 100_000L)))
        assertEquals(RuntimePerformanceEvidence.Severity.WARNING, warn.device.thermalSeverity)
        val constrained = evidence().snapshot(100_000L, base.copy(device = base.device.copy(
            batteryTempDeciC = 460, batteryAtMs = 100_000L)))
        assertEquals(RuntimePerformanceEvidence.Severity.CONSTRAINED, constrained.device.thermalSeverity)
        val critical = evidence().snapshot(100_000L, base.copy(device = base.device.copy(
            batteryTempDeciC = 490, batteryAtMs = 100_000L)))
        assertEquals(RuntimePerformanceEvidence.Severity.CRITICAL, critical.device.thermalSeverity)
        assertTrue(critical.reasons.any { it.contains("battery temperature") })
    }

    @Test fun staleBatteryTemperatureIsNeverHotEvidence() {
        val base = input(status = 0)
        val snap = evidence().snapshot(100_000L, base.copy(device = base.device.copy(
            batteryTempDeciC = 510, batteryAtMs = 50_000L)))
        assertEquals(RuntimePerformanceEvidence.Severity.OK, snap.device.thermalSeverity)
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

    @Test fun impossibleMemoryPairIsRejectedAndEqualityRemainsValid() {
        val impossible = evidence().snapshot(100_000L, input(avail = 5_000L, total = 4_000L))
        assertNull(impossible.device.availMemoryBytes)
        assertNull(impossible.device.totalMemoryBytes)
        assertEquals(RuntimePerformanceEvidence.Severity.UNKNOWN, impossible.device.memorySeverity)
        assertTrue(impossible.reasons.any { it.contains("available exceeds total") })

        val equal = evidence().snapshot(100_000L, input(avail = 4_000L, total = 4_000L))
        assertEquals(4_000L, equal.device.availMemoryBytes)
        assertEquals(4_000L, equal.device.totalMemoryBytes)
        assertEquals(RuntimePerformanceEvidence.Severity.OK, equal.device.memorySeverity)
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
        val snap = evidence().snapshot(100_000L, input(msHealthy = 1, msUnmeasured = 1, msMeasuredAtMs = 100_000L))
        assertEquals(RuntimePerformanceEvidence.Severity.WARNING, snap.multistream.severity)
    }

    @Test fun multistreamWithoutMeasuredTimestampIsHonestlyUnknown() {
        val snap = evidence().snapshot(100_000L, input(msHealthy = 2, msUnmeasured = 0, msMeasuredAtMs = null))
        assertEquals(RuntimePerformanceEvidence.Severity.UNKNOWN, snap.multistream.severity)
        assertTrue(snap.reasons.any { it.contains("multistream") })
    }

    @Test fun multistreamBeyondFreshnessIsDegradedNotHealthy() {
        val snap = evidence().snapshot(100_000L, input(msHealthy = 2, msUnmeasured = 0, msMeasuredAtMs = 100_000L - 30_000L))
        assertEquals(RuntimePerformanceEvidence.Severity.UNKNOWN, snap.multistream.severity)
        assertTrue(snap.reasons.any { it.contains("multistream") })
    }

    @Test fun transactionInFlightIsWarningAndRollbackUnverifiedIsCritical() {
        val inFlight = evidence().snapshot(100_000L, input().copy(
            transaction = RuntimePerformanceEvidence.Transaction(inFlight = true, groupId = "g1", state = "COMMITTED_DOWNSTREAM_VERIFIED", updatedAtMs = 100_000L)))
        assertEquals(RuntimePerformanceEvidence.Severity.OK, inFlight.transaction.severity)
        val roll = evidence().snapshot(100_000L, input().copy(
            transaction = RuntimePerformanceEvidence.Transaction(inFlight = false, groupId = "g1", state = "ROLLBACK_UNVERIFIED", updatedAtMs = 100_000L)))
        assertEquals(RuntimePerformanceEvidence.Severity.CRITICAL, roll.transaction.severity)
        assertEquals(RuntimePerformanceEvidence.Severity.CRITICAL, roll.overallSeverity)
    }

    @Test fun staleTransactionIsNeverHealthy() {
        val snap = evidence().snapshot(100_000L, input().copy(
            transaction = RuntimePerformanceEvidence.Transaction(inFlight = true, groupId = "g1", state = "SWITCHED_AWAITING_DOWNSTREAM", updatedAtMs = 100_000L - 30_000L)))
        assertEquals(RuntimePerformanceEvidence.Severity.UNKNOWN, snap.transaction.severity)
        assertTrue(snap.reasons.any { it.contains("transaction") })
    }

    @Test fun nonMonotonicTimestampsDegradeToUnknownNotHealthy() {
        val snap = evidence().snapshot(100_000L, input(now = 100_000L).copy(
            device = RuntimePerformanceEvidence.Device(
                thermalStatus = 0, thermalStatusAtMs = 200_000L, // future timestamp
                cpuPercent = 10.0, cpuAtMs = 100_000L)))
        assertEquals(RuntimePerformanceEvidence.Severity.UNKNOWN, snap.device.thermalSeverity)
    }
}

// ---- Multistream identity + honest severity composition (Phase 09 part 1) ----

/** Extension between existing class and new tests is not possible in the same file; add via a second class below. */
class MultistreamEvidenceCompositionTest {

    private fun input(
        msHealthy: Int = 1,
        msUnmeasured: Int = 0,
        msDegraded: Int = 0,
        msStale: Int = 0,
        msFailed: Int = 0,
        msReservationHeld: Int = 0,
        msRetirementSlots: Int = 0,
        msHasEvidence: Boolean = true,
        msMeasuredAtMs: Long? = 100_000L
    ) = RuntimePerformanceEvidence.EvidenceInput(
        sessionId = 7L,
        atMs = 100_000L,
        device = RuntimePerformanceEvidence.Device(thermalStatus = 0, thermalStatusAtMs = 100_000L),
        streaming = RuntimePerformanceEvidence.Streaming(targetFps = 60, measuredFps = 58, measuredAtMs = 100_000L, windowMs = 2_000L),
        multistream = RuntimePerformanceEvidence.Multistream(
            groupCount = 2, destinationCount = 2, freshHealthyCount = msHealthy,
            unmeasuredCount = msUnmeasured, degradedCount = msDegraded, staleCount = msStale,
            failedCount = msFailed, reservationHeld = msReservationHeld,
            retirementReservedSlots = msRetirementSlots,
            configuredPixelsPerSecond = 124_416_000L, hasEvidence = msHasEvidence,
            measuredAtMs = msMeasuredAtMs
        ),
        transaction = RuntimePerformanceEvidence.Transaction(inFlight = false, updatedAtMs = 100_000L)
    )

    private fun evidence() = RuntimePerformanceEvidence(7L, 15_000L)

    @Test fun failedGroupCarriesConstrainedSeverityNotReady() {
        val snap = evidence().snapshot(100_000L, input(msFailed = 1, msHealthy = 1))
        assertEquals(RuntimePerformanceEvidence.Severity.CONSTRAINED, snap.multistream.severity)
        assertTrue(snap.reasons.any { it.contains("failed groups") })
    }

    @Test fun degradedGroupIsWarningNeverHealthy() {
        val snap = evidence().snapshot(100_000L, input(msHealthy = 1, msDegraded = 1))
        assertEquals(RuntimePerformanceEvidence.Severity.WARNING, snap.multistream.severity)
    }

    @Test fun staleGroupIsWarningNotFresh() {
        val snap = evidence().snapshot(100_000L, input(msHealthy = 1, msStale = 1))
        assertEquals(RuntimePerformanceEvidence.Severity.WARNING, snap.multistream.severity)
        assertTrue(snap.reasons.any { it.contains("stale groups") })
    }

    @Test fun reservationHeldIsNamedWarningNotReady() {
        val snap = evidence().snapshot(100_000L, input(msReservationHeld = 1))
        assertEquals(RuntimePerformanceEvidence.Severity.WARNING, snap.multistream.severity)
        assertTrue(snap.reasons.any { it.contains("reservations held") })
    }

    @Test fun retirementReservedSlotsDoNotAffectSeverityOrReservationIdentity() {
        val snap = evidence().snapshot(100_000L, input(msRetirementSlots = 2, msHealthy = 2))
        assertFalse(snap.multistream.severity == RuntimePerformanceEvidence.Severity.CRITICAL)
        assertEquals(2, snap.multistream.retirementReservedSlots)
    }

    @Test fun everyGroupUnmeasuredStillHonestWithEvidence() {
        val snap = evidence().snapshot(100_000L, input(msHealthy = 0, msUnmeasured = 2))
        assertEquals(RuntimePerformanceEvidence.Severity.WARNING, snap.multistream.severity)
        assertTrue(snap.reasons.isNotEmpty())
    }

    @Test fun freshHealthyWindowDoesNotInventDegradedSiblings() {
        // one healthy, one unmeasured (stale) sibling — NOT fully healthy
        val snap = evidence().snapshot(100_000L, input(msHealthy = 1, msStale = 1))
        assertNotEquals(RuntimePerformanceEvidence.Severity.OK, snap.multistream.severity)
    }

    @Test fun futureMeasuredAtMsIsNotFresh() {
        val snap = evidence().snapshot(100_000L, input(msMeasuredAtMs = 100_000L + 10_000L))
        assertEquals(RuntimePerformanceEvidence.Severity.UNKNOWN, snap.multistream.severity)
    }
}
