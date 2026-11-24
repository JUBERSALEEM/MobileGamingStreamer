package com.jubersaleem.mobilegamingstreamer.capture

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class DirectStopCompletionStructureTest {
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
    fun stopRequestsDirectCompletionWithRetriesAndTimeoutHandling() {
        val service = src("capture/RtmpBroadcastService.kt")
        assertTrue(service.contains("requestDirectCompleteAsync("))
        assertTrue(service.contains("YouTubeDirectApi.Transition.COMPLETE"))
        assertTrue(service.contains("for (attempt in 1..3)"))
        assertTrue(service.contains("DirectLifecycle.DirectPhase.STOPPING"))
        assertTrue(service.contains("DirectLifecycle.DirectPhase.COMPLETED"))
        assertTrue(service.contains("DirectLifecycle.DirectPhase.FAILED"))
    }

    @Test
    fun liveVerificationDoesNotTreatFirstFramesAsLiveProof() {
        val service = src("capture/RtmpBroadcastService.kt")
        assertTrue(service.contains("startDirectLiveVerification("))
        assertTrue(service.contains("YouTubeDirectApi.getBroadcast("))
        assertTrue(service.contains("Waiting for YouTube LIVE confirmation"))
        assertTrue(service.contains("directLiveConfirmed = true"))
        assertTrue(service.contains("DIRECT_LIVE_VERIFY_TIMEOUT_MS"))
    }
}
