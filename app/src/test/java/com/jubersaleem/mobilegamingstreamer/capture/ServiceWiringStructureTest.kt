package com.jubersaleem.mobilegamingstreamer.capture

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Batch 2b structural pins: the service is device-gated (MediaCodec /
 * MediaProjection / FGS cannot run on the JVM), so the source-tree
 * contract pins the wiring instead — P2 STOP-before-START, P3 source
 * policy + no-frame fallback, P4 quota settlement, and Part E extra
 * outputs. Single/dual behavior pins live in the N-series structure
 * tests and stay untouched.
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

    @Test fun sceneSourceIsPolicyDecided() {
        val service = src("capture/RtmpBroadcastService.kt")
        // P3: no inline `explicit || specs` anymore — the pure policy
        // decides, fed by the pristine-default extra.
        assertTrue(service.contains("VideoSourcePolicy.shouldUseSceneSource("))
        assertTrue(service.contains("EXTRA_SCENE_PRISTINE_DEFAULT"))
        assertTrue(service.contains("pristineDefaultScene = "))
    }

    @Test fun silentCompositorFallsBackInsteadOfWedging() {
        val service = src("capture/RtmpBroadcastService.kt")
        assertTrue(service.contains("maybeFallbackSilentSceneSource()"))
        assertTrue(service.contains("SceneNoFramePolicy.shouldFallbackToDirectSource("))
        assertTrue(service.contains("sceneNoFrameFallbackDone = true"))
        assertTrue(service.contains("restarted on direct capture"))
    }

    @Test fun controlPlaneSettlesQuota() {
        val service = src("capture/RtmpBroadcastService.kt")
        // P4: transitions settle explicitly; stats polls refund
        // through the fetch seam; the ledger persists both ways.
        assertTrue(service.contains("private fun directRefund(cost: Int)"))
        assertTrue(service.contains("DirectQuota.refund("))
        assertTrue(service.contains("settleDirectRefund(outcome, YouTubeDirectApi.COST_TRANSITION)"))
        assertTrue(service.contains("refund = ::directStatsRefund"))
        // The stats reservation goes through the stats partition, and a
        // refused reservation never lands in the session ledger.
        assertTrue(service.contains("reserved = directStatsSpend(cost)"))
        assertTrue("stats spend from their own partition slot", service.contains("DirectQuota.STATS_CAP, DirectQuota.KEY_STATS_LEDGER"))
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

    @Test fun sceneExceptionFallbackKeysOffTheSelectedSource() {
        val service = src("capture/RtmpBroadcastService.kt")
        // The extra means explicit-only now, so the catch must ask
        // which source the POLICY selected — otherwise a scene
        // session that throws would lose its direct fallback.
        assertTrue(service.contains("var sceneSourceSelected = false"))
        assertTrue(service.contains("sceneSourceSelected = useSceneSource"))
        assertTrue(service.contains("requestedSceneSource = sceneSourceSelected,"))
    }
}
