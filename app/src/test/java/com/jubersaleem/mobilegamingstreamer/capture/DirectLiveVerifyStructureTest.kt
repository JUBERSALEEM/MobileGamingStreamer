package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Structure pins for the YouTube LIVE verification loop (device-reported:
 * the broadcast stayed "ready" and the UI polled "waiting for YouTube LIVE
 * confirmation" for the whole window while the stream ran).
 *
 * The service is census-excluded from the JVM harness (android.app deps),
 * so these pins keep the FIX STRUCTURE from regressing:
 *  - transition attempts span the whole window (12), not the first 75 s;
 *  - a skipped or unreachable call does not consume the attempt budget;
 *  - the attempt counter only advances when YouTube actually answered.
 */
class DirectLiveVerifyStructureTest {

    private fun src(path: String): String {
        val candidates = listOf(
            File("app/src/main/java/com/jubersaleem/mobilegamingstreamer/$path"),
            File("src/main/java/com/jubersaleem/mobilegamingstreamer/$path")
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: throw AssertionError("missing source: $path")
        return file.readText()
    }

    private val service = src("capture/RtmpBroadcastService.kt")

    @Test
    fun transitionBudgetSpansTheWholeVerificationWindow() {
        // 180 s window / 15 s poll: one attempt per poll for the full window.
        assertTrue(service.contains("DIRECT_LIVE_TRANSITION_ATTEMPTS = 12"))
        assertTrue(
            "the verify loop must gate attempts on the budget constant",
            service.contains("transitionAttempts < DIRECT_LIVE_TRANSITION_ATTEMPTS")
        )
        // The old hard-coded cap must be gone.
        assertTrue(
            "the old 5-attempt cap is still present",
            !Regex("transitionAttempts\\s*<\\s*5").containsMatchIn(service)
        )
    }

    @Test
    fun skippedOrUnreachableTransitionsDoNotConsumeTheBudget() {
        // requestDirectTransition answers "did YouTube get called?" — quota
        // skips and transport failures return false, real answers true.
        assertTrue(
            "requestDirectTransition must report whether the call was attempted",
            service.contains("private fun requestDirectTransition(broadcastId: String, target: String, accessToken: String): Boolean")
        )
        assertTrue(
            "the counter must advance only when the call was attempted",
            service.contains("if (requestDirectTransition(broadcastId, YouTubeDirectApi.Transition.LIVE, token))")
        )
        assertTrue(
            "quota-guardrail skip must not consume the budget",
            service.contains("skipped: Direct quota guardrail\")\n                return false")
        )
        assertTrue(
            "transport failure must not consume the budget",
            Regex("TransportFailed -> \\{[^}]*return false", RegexOption.DOT_MATCHES_ALL)
                .containsMatchIn(service)
        )
    }

    // ---- Device-reported: starved uplink never confirmed LIVE -------------

    @Test
    fun aMovingSendExtendsTheWindowAndAFrozenSendFailsFast() {
        // While bytes keep flowing, the deadline moves (capped); two polls
        // without delivered bytes fail on the spot.
        assertTrue(
            "the confirmation window must extend while the upload sends",
            service.contains("deadlineMs = minOf(\n                                    sampleMs + DIRECT_LIVE_VERIFY_TIMEOUT_MS, hardDeadlineMs\n                                )")
        )
        assertTrue(
            "the extension needs a hard ceiling",
            service.contains("DIRECT_LIVE_VERIFY_MAX_MS = 600_000L")
        )
        assertTrue(
            "a stalled send must fail fast",
            service.contains("DIRECT_LIVE_VERIFY_STALL_POLLS = 2") &&
                service.contains("data stopped reaching YouTube (send stalled)")
        )
        // The stall check gates on real delivery evidence, not a guess.
        assertTrue(
            "stall detection reads the socket's delivered bytes",
            service.contains("private fun streamBytesSent(): Long? = try {\n        display?.getStreamClient()?.getBytesSend()")
        )
    }

    @Test
    fun theWaitingStatusCarriesMeasuredSendEvidence() {
        assertTrue(
            "the waiting line must keep its pinned wording",
            service.contains("Waiting for YouTube LIVE confirmation (status=")
        )
        assertTrue(
            "the measured kbps must appear in the waiting status",
            service.contains("\" Sending ≈\$lastSendKbps kbps")
        )
        assertTrue(
            "a slow upload is only claimed with the measured number behind it",
            service.contains("a slow upload delays LIVE; Auto bitrate is adapting")
        )
    }

    @Test
    fun theGovernorDescendsRapidlyWhileLiveIsUnconfirmed() {
        assertTrue(
            "the governor must be told when the session is still unconfirmed",
            service.contains("rapidDown = !directLiveConfirmed && requestedBitrateBps > 0")
        )
    }

    @Test
    fun thePreviousSessionsMeasuredUplinkIsPersistedForTheNextStart() {
        assertTrue(
            "the smoothed measurement must be persisted before the session resets it",
            service.contains("if (abrPolicy.measuredBps > 0.0) {")
        )
        assertTrue(
            "the persisted value goes through the network-memory codec",
            service.contains("NetworkMemory.encodeKbps((abrPolicy.measuredBps / 1000.0).toInt().coerceAtLeast(1))")
        )
    }
}
