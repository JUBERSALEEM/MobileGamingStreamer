package com.jubersaleem.mobilegamingstreamer

import org.junit.Assert.assertTrue
import java.io.File
import org.junit.Test

/**
 * Master engineering prompt, batch 2. TEST TYPE: SOURCE INSPECTION — the
 * runtime STOP path lives inside the AGP-only service (not compiled by the
 * JVM harness), so its contracts are pinned by source text; the taxonomy
 * itself has real unit tests in [capture.RtmpFailureTaxonomyTest].
 *
 * Workstreams pinned here:
 *  - STOP clears every session LIVE confirmation (including the batch-1
 *    RTMP proof) so no stale LIVE pill or running timer survives.
 *  - The failure taxonomy is wired into the terminal connection-failure
 *    message the user actually sees.
 *  - Race protection stays intact (STOP-before-START latch, session gate).
 */
class MasterPromptBatch2StructureTest {

    private fun src(path: String): String {
        val candidates = listOf(
            File("app/src/main/java/com/jubersaleem/mobilegamingstreamer/$path"),
            File("src/main/java/com/jubersaleem/mobilegamingstreamer/$path")
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: throw AssertionError("missing source: $path")
        return file.readText()
    }

    @Test
    fun stopClearsEverySessionLiveConfirmation() {
        val service = src("capture/RtmpBroadcastService.kt")
        // The stop path resets the YouTube-side confirmations...
        assertTrue(
            "stop resets direct confirmations",
            service.contains("directLiveConfirmed = false")
        )
        // ...and the batch-1 RTMP delivery proof must clear with them,
        // or a stopped session could still show a LIVE pill / timer.
        assertTrue(
            "stop clears the RTMP delivery proof",
            service.contains(
                "streamingConfirmed = false\n" +
                    "        primaryConfirmed = false\n" +
                    "        secondaryConfirmed = false\n" +
                    "        // Batch 2: a STOP clears the session's LIVE confirmations and\n" +
                    "        // timestamps — the RTMP delivery proof must never survive into\n" +
                    "        // the stopped state (no stale LIVE pill, no running timer).\n" +
                    "        rtmpConfirmedAtMs = 0L"
            )
        )
        // The final publish before teardown is inactive.
        assertTrue(
            "the terminal publish is inactive",
            service.contains("publishState(false, message, 0L)")
        )
    }

    @Test
    fun terminalConnectionFailuresUseTheTaxonomy() {
        val policy = src("capture/StreamConnectionPolicy.kt")
        assertTrue(
            "the terminal message comes from the taxonomy",
            policy.contains("RtmpFailureTaxonomy.terminalMessage(reason)")
        )
        assertTrue(
            "retryability comes from the taxonomy (shared by dual-output)",
            policy.contains("RtmpFailureTaxonomy.isRetryableReason(reason)")
        )
        // The old jargon interpolation must be gone.
        assertTrue(
            "the raw-reason interpolation is retired",
            !policy.contains("\"Connection failed: \$reason.")
        )
        val dual = src("capture/DualReconnectPolicy.kt")
        assertTrue(
            "dual-output recovery keeps using the same retryability rule",
            dual.contains("StreamConnectionPolicy.isRetryableReason")
        )
    }

    @Test
    fun raceProtectionStaysIntact() {
        val gate = src("capture/StartupSessionGate.kt")
        // STOP-before-START latch: armed only by a session-less STOP,
        // consumed exactly once, time-bounded.
        assertTrue(
            "the STOP-before-START latch exists with a bounded window",
            gate.contains("class StopPendingLatch") &&
                gate.contains("const val DEFAULT_WINDOW_MS = 5_000L") &&
                gate.contains("fun consumeStart")
        )
        val service = src("capture/RtmpBroadcastService.kt")
        // A session-less STOP arms the latch (racing START aborts); a real
        // teardown does not arm it (a later GO LIVE is an explicit request).
        assertTrue(
            "session-less STOP arms the racing-start veto",
            service.contains("stopLatch.markStopped(SystemClock.elapsedRealtime())")
        )
        // A fresh start suppresses callbacks from the previous session.
        assertTrue(
            "new sessions suppress stale callbacks",
            service.contains("Suppress callbacks from a previous stream")
        )
        val router = src("capture/StreamCallbackRouter.kt")
        assertTrue(
            "stale posts are dropped at the router boundary",
            router.contains("staleDropped++")
        )
    }

    @Test
    fun noSuccessIsClaimedFromConnectionAlone() {
        val policy = src("capture/StreamConnectionPolicy.kt")
        val service = src("capture/RtmpBroadcastService.kt")
        // A connection success is only "waiting for frames" — LIVE is
        // confirmed by delivered media (or YouTube's own lifecycle), never
        // by the socket coming up.
        assertTrue(
            "connection success is not LIVE",
            policy.contains("fun onConnectionSuccess") &&
                service.contains("BroadcastStatusMessages.RTMP_CONNECTED_WAITING")
        )
        assertTrue(
            "LIVE requires confirmed delivery",
            service.contains("primaryConfirmed = true")
        )
    }
}
