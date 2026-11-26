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
}
