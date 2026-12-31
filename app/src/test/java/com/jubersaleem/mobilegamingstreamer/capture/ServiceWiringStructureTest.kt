package com.jubersaleem.mobilegamingstreamer.capture

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Batch 2b structural pins: the service is device-gated (MediaCodec /
 * MediaProjection / FGS cannot run on the JVM), so the source-tree
 * contract pins the wiring instead — P2 STOP-before-START, P3 source
 * policy + no-frame fallback, conservative quota reservations, and
 * Part E extra outputs. Single/dual behavior pins live in the N-series
 * structure tests and stay untouched.
 */
class ServiceWiringStructureTest {
    private fun src(path: String): String {
        val candidates = listOf(
            File("app/src/main/java/com/jubersaleem/mobilegamingstreamer/$path"),
            File("src/main/java/com/jubersaleem/mobilegamingstreamer/$path")
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: throw AssertionError("missing source: $path")
        return file.readText()
    }

    @Test fun stopBeforeStartVetoesTheRacingStart() {
        val service = src("capture/RtmpBroadcastService.kt")
        // The latch exists; START consumes it first (before any
        // session state moves); only a session-less STOP arms it.
        assertTrue(service.contains("private val stopLatch = StopPendingLatch()"))
        assertTrue(service.contains("stopLatch.consumeStart(SystemClock.elapsedRealtime())"))
        assertTrue(service.contains("START vetoed by a racing STOP"))
        assertTrue(service.contains("stopLatch.markStopped(SystemClock.elapsedRealtime())"))
    }

    @Test fun referenceLibrarySelectsTheOnlyProgrammeSource() {
        val service = src("capture/RtmpBroadcastService.kt")
        assertTrue(service.contains("ReferenceScenes.beginProgramme(this, sharedCaptureProfile.sceneId)"))
        assertTrue(service.contains("ReferenceSceneSource(this, projection, sharedCaptureProfile)"))
        assertFalse(service.contains("VideoSourcePolicy.shouldUseSceneSource("))
    }

    @Test fun silentCompositorFallsBackInsteadOfWedging() {
        val service = src("capture/RtmpBroadcastService.kt")
        assertTrue(service.contains("maybeFallbackSilentSceneSource()"))
        assertTrue(service.contains("SceneNoFramePolicy.shouldFallbackToDirectSource("))
        assertTrue(service.contains("sceneNoFrameFallbackDone = true"))
        assertTrue(service.contains("restarted on direct capture"))
    }

    @Test fun directCallsKeepAttemptReservationsWithoutRefundHooks() {
        val service = src("capture/RtmpBroadcastService.kt")
        assertFalse(service.contains("directRefund"))
        assertFalse(service.contains("DirectQuota.refund("))
        assertFalse(service.contains("settleDirectRefund"))
        assertFalse(service.contains("refund ="))
        // The stats reservation goes through the stats partition; only an
        // accepted local reservation reaches the session estimate, while
        // HTTP-vs-ambiguous transport is recorded separately.
        assertTrue(service.contains("reserved = directStatsSpend(cost, sessionUnits, workerToken)"))
        assertTrue("stats spend from their own partition slot", service.contains("DirectQuota.STATS_CAP, DirectQuota.KEY_STATS_LEDGER"))
        assertTrue(service.contains("if (reserved && outcome.requestAttempted)"))
        assertTrue(service.contains("if (!directStatsGate.accepts(workerToken)) return false"))
        assertTrue(service.contains("cause = if (responseReceived) \"stats_http_response\" else \"stats_transport_unknown\""))
    }

    @Test fun extraOutputsAttachFailSampleAndStop() {
        val service = src("capture/RtmpBroadcastService.kt")
        assertTrue(service.contains("EXTRA_EXTRA_STREAM_URLS"))
        assertTrue(service.contains("startExtrasIfConfigured(stream)"))
        assertTrue(service.contains("stream.addExtraOutput(extraChecker(slotRef))"))
        assertTrue(service.contains("private fun failExtraOutput(slot: ExtraOutputSlot, message: String)"))
        assertTrue(service.contains("sampleExtraOutputs()"))
        // Teardown covers slots on both terminal paths.
        assertTrue(service.contains("stopExtraSlots()"))
    }

    @Test fun aggregateAndFailoverCoverEveryOutput() {
        val service = src("capture/RtmpBroadcastService.kt")
        // N-output aggregate, extras-aware failover, extras truth.
        assertTrue(service.contains("OutputAggregate.combineAll("))
        assertTrue(service.contains("OutputAggregate.sessionExhaustedAll("))
        assertTrue(service.contains("private fun anyOutputKeepsSession(): Boolean"))
        assertTrue(service.contains("EXTRA_STATUS_EXTRA_OUTPUTS"))
        assertTrue(service.contains("extrasCompactLine()"))
    }

    @Test fun overlayRestoresOnceOnFirstConfirmation() {
        val service = src("capture/RtmpBroadcastService.kt")
        assertTrue(service.contains("private fun maybeRestoreOverlayOnConfirm()"))
        assertTrue(service.contains("overlayRestoredOnConfirm = true"))
    }

    @Test fun serviceBreadcrumbsMarkStartStop() {
        val service = src("capture/RtmpBroadcastService.kt")
        assertTrue(service.contains("\"service start received\""))
        assertTrue(service.contains("\"service validation passed\""))
        assertTrue(service.contains("\"start vetoed by racing stop\""))
        assertTrue(service.contains("\"service stop\""))
    }

    @Test fun failedReferenceStartupNeverRetriesConsumedProjection() {
        val service = src("capture/RtmpBroadcastService.kt")
        assertTrue(service.contains("A consumed MediaProjection grant is never retried"))
        assertFalse(service.contains("requestedSceneSource = sceneSourceSelected,"))
        assertTrue(service.contains("Reference broadcast startup failed"))
    }
}
