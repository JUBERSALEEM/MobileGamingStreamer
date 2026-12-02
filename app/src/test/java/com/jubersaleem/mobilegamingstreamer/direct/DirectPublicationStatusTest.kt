package com.jubersaleem.mobilegamingstreamer.direct

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

class DirectPublicationStatusTest {
    private fun source(path: String): String = listOf("app/", "").map {
        java.io.File(it + "src/main/java/com/jubersaleem/mobilegamingstreamer/" + path)
    }.first { it.isFile }.readText()

    @Test fun outgoingTrafficDoesNotMeanYouTubeLive() {
        val text = DirectPublicationStatus.message("LIVE • 15213 kbps", true, false, DirectLifecycle.DirectPhase.STARTING)
        assertFalse(text.startsWith("LIVE"))
        assertTrue(text.contains("confirmation pending"))
    }
    @Test fun failedConfirmationRemainsFailedDuringLaterBitrateCallbacks() {
        val text = DirectPublicationStatus.message("LIVE • 15213 kbps", true, false, DirectLifecycle.DirectPhase.FAILED)
        assertTrue(text.startsWith("YouTube publication failed"))
        assertEquals(text, DirectPublicationStatus.message(text, true, false, DirectLifecycle.DirectPhase.FAILED))
    }
    @Test fun authoritativeConfirmationPromotesThePendingLine() {
        val waiting = DirectPublicationStatus.message("LIVE • 100 kbps", true, false, DirectLifecycle.DirectPhase.STARTING)
        assertTrue(DirectPublicationStatus.message(waiting, true, true, DirectLifecycle.DirectPhase.LIVE).startsWith("LIVE"))
    }
    @Test fun manualRtmpAndCaptureOrStopErrorsAreNotRewritten() {
        assertEquals("LIVE • 100 kbps", DirectPublicationStatus.message("LIVE • 100 kbps", false, false, ""))
        listOf("Stopped", "Screen capture failed", "Reconnecting…").forEach {
            assertEquals(it, DirectPublicationStatus.message(it, true, false, DirectLifecycle.DirectPhase.FAILED))
        }
    }
    @Test fun productionProvisioningUsesOneLifecycleAuthority() {
        val activity = source("MainActivity.kt")
        assertTrue(activity.contains("enableAutoStart = false"))
        assertFalse(activity.contains("enableAutoStart = !dualPlanned"))
        val service = source("capture/RtmpBroadcastService.kt")
        assertTrue(service.contains("val result = startup.poll("))
        assertTrue(service.contains("val live = transportLive && (directBroadcastId.isNullOrBlank() || directLiveConfirmed)"))
        assertFalse(service.contains("fun fireDirectTransition("))
    }
}
