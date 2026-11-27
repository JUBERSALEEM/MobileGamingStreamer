package com.jubersaleem.mobilegamingstreamer

import android.media.MediaRecorder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StudioStatusTest {
    @Test
    fun liveSessionAlwaysWinsClassification() {
        assertEquals(
            BroadcastStatusKind.LIVE,
            classifyBroadcastStatus("LIVE • 1080p @ 30fps", active = true, starting = false)
        )
    }

    @Test
    fun startingPhaseWinsOverStaleText() {
        assertEquals(
            BroadcastStatusKind.STARTING,
            classifyBroadcastStatus(
                BroadcastStatusMessages.encoderReadyMessage("1080p @ 30fps"),
                active = false,
                starting = true
            )
        )
    }

    @Test
    fun failureMessagesSurfaceAsError() {
        listOf(
            com.jubersaleem.mobilegamingstreamer.capture.StreamConnectionPolicy.terminalFailureMessage("auth error"),
            BroadcastStatusMessages.AUTH_FAILED,
            BroadcastStatusMessages.INVALID_SETUP,
            BroadcastStatusMessages.UNABLE_TO_START_PREFIX + "encoder error",
            BroadcastStatusMessages.STALL_STOP,
            BroadcastStatusMessages.SCENE_SWITCH_FAILED
        ).forEach { message ->
            assertEquals(message, BroadcastStatusKind.ERROR, classifyBroadcastStatus(message, active = false, starting = false))
        }
    }

    @Test
    fun idleMessagesStayStandby() {
        // BroadcastStatusMessages.STOPPED is the service line; the rest are
        // UI-owned initial texts that the generic classifier must also keep
        // on standby.
        listOf(
            "Ready to stream",
            BroadcastStatusMessages.STOPPED,
            BroadcastStatusMessages.SCENE_SWITCHED,
            "Capture stopped",
            "Broadcast setup ready",
            "Previous broadcast ended unexpectedly"
        ).forEach { message ->
            assertEquals(message, BroadcastStatusKind.STANDBY, classifyBroadcastStatus(message, active = false, starting = false))
        }
    }

    @Test
    fun startingKeywordsAreDetected() {
        listOf(
            BroadcastStatusMessages.PREPARING_ENCODER,
            BroadcastStatusMessages.encoderReadyMessage("1080p @ 30fps"),
            BroadcastStatusMessages.CONNECTING,
            BroadcastStatusMessages.RTMP_CONNECTED_WAITING,
            BroadcastStatusMessages.CONNECTED_WAITING,
            BroadcastStatusMessages.KEY_ACCEPTED,
            "60 FPS unavailable — continuing at 30"
        ).forEach { message ->
            assertTrue(message, isStartingBroadcastMessage(message))
        }
    }

    @Test
    fun steadyMessagesAreNotStarting() {
        listOf("Ready to stream", "LIVE • 8123 kbps", BroadcastStatusMessages.STOPPED).forEach { message ->
            assertFalse(message, isStartingBroadcastMessage(message))
        }
    }

    @Test
    fun singleOutputRetryKeepsItsExistingStartingKind() {
        // Custom RTMP and YouTube Direct publish this line. Its label must not change.
        listOf(
            com.jubersaleem.mobilegamingstreamer.capture.StreamConnectionPolicy.reconnectMessage(1),
            com.jubersaleem.mobilegamingstreamer.capture.StreamConnectionPolicy.reconnectMessage(5)
        ).forEach { message ->
            assertTrue(message, isStartingBroadcastMessage(message))
            assertEquals(
                message, BroadcastStatusKind.STARTING,
                classifyBroadcastStatus(message, active = false, starting = true)
            )
        }
    }

    @Test
    fun dualAggregateRetryLineIsReconnecting() {
        val message = BroadcastStatusMessages.DUAL_RECONNECTING_PREFIX + "yt: live • rtmp: reconnecting"
        assertTrue(message, isStartingBroadcastMessage(message))
        assertEquals(
            BroadcastStatusKind.RECONNECTING,
            classifyBroadcastStatus(message, active = false, starting = true)
        )
    }

    /** Recovered, but still waiting for frames: a startup-phase line, not an active retry. */
    @Test
    fun reconnectedWaitingForFramesStaysStarting() {
        assertEquals(
            BroadcastStatusKind.STARTING,
            classifyBroadcastStatus(BroadcastStatusMessages.RECONNECTED_WAITING, active = false, starting = true)
        )
    }

    /**
     * A partly live dual session is running, never LIVE and never CONNECTING.
     * Its message also contains per-output wording ("connecting", "failed") that
     * must not decide the kind.
     */
    @Test
    fun partlyLiveIsPartialWhateverTheOutputWording() {
        val message = BroadcastStatusMessages.partlyLive(1, 2) +
            " · yt: live • rtmp: failed (the stream connection dropped)"
        listOf(true, false).forEach { starting ->
            assertEquals(
                message, BroadcastStatusKind.PARTIAL,
                classifyBroadcastStatus(message, active = false, starting = starting)
            )
        }
        assertFalse(BroadcastStatusKind.PARTIAL == BroadcastStatusKind.LIVE)
        assertFalse(BroadcastStatusKind.PARTIAL == BroadcastStatusKind.STARTING)
    }

    @Test
    fun partlyLiveAnnouncementNeverSaysYouAreLive() {
        val text = broadcastAnnouncement(BroadcastStatusKind.PARTIAL, BroadcastStatusMessages.partlyLive(1, 2))
        assertFalse(text, text.equals("You are live", ignoreCase = true))
        assertTrue(text, text.startsWith("Partly live"))
    }

    @Test
    fun reconnectingDualSessionIsReconnectingKind() {
        val message = "Reconnecting · yt: live • rtmp: reconnecting (attempt 1 of 5)"
        assertEquals(
            BroadcastStatusKind.RECONNECTING,
            classifyBroadcastStatus(message, active = false, starting = true)
        )
    }

    @Test
    fun exhaustedRecoveryIsErrorNotStarting() {
        val exhausted = com.jubersaleem.mobilegamingstreamer.capture.StreamConnectionPolicy.exhaustedMessage()
        assertFalse(exhausted, isStartingBroadcastMessage(exhausted))
        assertEquals(
            BroadcastStatusKind.ERROR,
            classifyBroadcastStatus(exhausted, active = false, starting = false)
        )
    }

    @Test
    fun terminalFailureKeepsErrorClassification() {
        val terminal = com.jubersaleem.mobilegamingstreamer.capture.StreamConnectionPolicy.terminalFailureMessage(
            "Endpoint malformed, should be: rtmp://ip:port/appname/streamname"
        )
        assertFalse(terminal, isStartingBroadcastMessage(terminal))
        assertEquals(
            BroadcastStatusKind.ERROR,
            classifyBroadcastStatus(terminal, active = false, starting = false)
        )
    }

    /**
     * Pins the complete intended terminal-status set against the actual
     * production lines: every message the service or policy can publish as
     * a session's final status, with its expected classification. Disconnect
     * and the plain/destroy stops intentionally read as standby (preserved
     * behavior); failures read as error. P0-C: capture loss no longer ends
     * the session, so the old projection-ended line is replaced by the
     * capture-policy lines, which classify through the live flag in
     * production (active=true wins) and read here as text-only standby.
     */
    @Test
    fun terminalStatusSetIsPinned() {
        val policy = com.jubersaleem.mobilegamingstreamer.capture.StreamConnectionPolicy
        val capture = com.jubersaleem.mobilegamingstreamer.capture.CaptureSessionPolicy
        val expected = mapOf(
            BroadcastStatusMessages.STARTUP_TIMEOUT_STOP to BroadcastStatusKind.ERROR,
            BroadcastStatusMessages.STALL_STOP to BroadcastStatusKind.ERROR,
            BroadcastStatusMessages.DISCONNECTED to BroadcastStatusKind.STANDBY,
            BroadcastStatusMessages.AUTH_FAILED to BroadcastStatusKind.ERROR,
            capture.CAPTURE_INTERRUPTED_MESSAGE to BroadcastStatusKind.STANDBY,
            capture.CAPTURE_REAUTH_DENIED_MESSAGE to BroadcastStatusKind.STANDBY,
            capture.CAPTURE_REAUTH_FAILED_MESSAGE to BroadcastStatusKind.ERROR,
            policy.exhaustedMessage() to BroadcastStatusKind.ERROR,
            policy.terminalFailureMessage("No response from server") to BroadcastStatusKind.ERROR,
            BroadcastStatusMessages.UNABLE_TO_START_PREFIX + "encoder error" to BroadcastStatusKind.ERROR,
            BroadcastStatusMessages.INVALID_SETUP to BroadcastStatusKind.ERROR,
            BroadcastStatusMessages.STOPPED to BroadcastStatusKind.STANDBY,
            BroadcastStatusMessages.SERVICE_STOPPED to BroadcastStatusKind.STANDBY
        )
        assertEquals(13, expected.size)
        expected.forEach { (message, kind) ->
            assertEquals(message, kind, classifyBroadcastStatus(message, active = false, starting = false))
        }
    }

    /** Legitimate non-terminal lines keep their starting/standby behavior. */
    @Test
    fun nonTerminalStatusesBehave() {
        listOf(
            BroadcastStatusMessages.PREPARING_ENCODER,
            BroadcastStatusMessages.encoderReadyMessage("720p @ 30fps"),
            BroadcastStatusMessages.CONNECTING,
            BroadcastStatusMessages.RTMP_CONNECTED_WAITING,
            BroadcastStatusMessages.RECONNECTED_WAITING,
            BroadcastStatusMessages.CONNECTED_WAITING,
            BroadcastStatusMessages.KEY_ACCEPTED,
            com.jubersaleem.mobilegamingstreamer.capture.CaptureSessionPolicy.CAPTURE_RECOVERING_MESSAGE
        ).forEach { message ->
            assertTrue(message, isStartingBroadcastMessage(message))
            assertEquals(
                message, BroadcastStatusKind.STARTING,
                classifyBroadcastStatus(message, active = false, starting = true)
            )
        }
        assertEquals(
            BroadcastStatusKind.STANDBY,
            classifyBroadcastStatus(BroadcastStatusMessages.NO_ACTIVE_STREAM, active = false, starting = false)
        )
        assertFalse(BroadcastStatusMessages.NO_ACTIVE_STREAM, isStartingBroadcastMessage(BroadcastStatusMessages.NO_ACTIVE_STREAM))
    }

    @Test
    fun announcementsAreConcisePerState() {
        assertEquals("You are live", broadcastAnnouncement(BroadcastStatusKind.LIVE, "LIVE • 8123 kbps"))
        assertEquals(
            "Connecting to stream",
            broadcastAnnouncement(BroadcastStatusKind.STARTING, "Connecting to streaming server…")
        )
        assertEquals(
            "Broadcast error. Connection failed: auth error.",
            broadcastAnnouncement(BroadcastStatusKind.ERROR, "Connection failed: auth error.")
        )
        assertEquals("Broadcast stopped", broadcastAnnouncement(BroadcastStatusKind.STANDBY, "Broadcast stopped"))
    }

    @Test
    fun sourceConstantsMatchFramework() {
        assertEquals(MediaRecorder.AudioSource.DEFAULT, AudioRouteLabels.SOURCE_DEFAULT)
        assertEquals(MediaRecorder.AudioSource.MIC, AudioRouteLabels.SOURCE_MIC)
        assertEquals(MediaRecorder.AudioSource.VOICE_RECOGNITION, AudioRouteLabels.SOURCE_VOICE_RECOGNITION)
    }

    @Test
    fun sourceLabelsAreHumanReadable() {
        assertEquals("DEFAULT", AudioRouteLabels.micSourceLabel(0))
        assertEquals("MIC", AudioRouteLabels.micSourceLabel(1))
        assertEquals("VOICE_RECOGNITION", AudioRouteLabels.micSourceLabel(6))
        assertEquals("—", AudioRouteLabels.micSourceLabel(-1))
        assertEquals("—", AudioRouteLabels.micSourceLabel(999))
    }

    @Test
    fun sessionElapsedFormatsClockHonestly() {
        assertEquals("—", formatSessionElapsed(0L, 1_000L))
        assertEquals("—", formatSessionElapsed(-5L, 1_000L))
        assertEquals("00:00", formatSessionElapsed(1_000L, 1_000L))
        assertEquals("00:07", formatSessionElapsed(1_000L, 8_000L))
        assertEquals("04:37", formatSessionElapsed(0L + 1_000L, 1_000L + 277_000L))
        assertEquals("59:59", formatSessionElapsed(1_000L, 1_000L + 3_599_000L))
        assertEquals("1:00:00", formatSessionElapsed(1_000L, 1_000L + 3_600_000L))
        assertEquals("2:05:09", formatSessionElapsed(1_000L, 1_000L + 7_509_000L))
        // Clock skew never renders negative.
        assertEquals("00:00", formatSessionElapsed(5_000L, 1_000L))
    }

    @Test
    fun sessionChatLineCountsProvidersIndependently() {
        assertEquals("Chat this session: 0", sessionChatLine(0L, 0L))
        assertEquals("Chat this session: 0", sessionChatLine(-2L, -3L))
        assertEquals("Chat this session: 3 (YT 3 • TW 0)", sessionChatLine(3L, 0L))
        assertEquals("Chat this session: 5 (YT 2 • TW 3)", sessionChatLine(2L, 3L))
    }

    // ---- PARTLY LIVE is its own honest state (not CONNECTING, not ERROR) --

    @Test
    fun partlyLiveClassifiesAsPartialNeverConnecting() {
        assertEquals(
            BroadcastStatusKind.PARTIAL,
            classifyBroadcastStatus(
                BroadcastStatusMessages.partlyLive(1, 2) + " • youtube: live",
                active = false,
                starting = false
            )
        )
    }

    @Test
    fun partlyLiveWinsOverTheFailureWordingOfItsDroppedOutput() {
        // A PARTLY LIVE line names the failed output ("… kick: failed (…)").
        // The prefix is authoritative: it must never degrade to ERROR.
        assertEquals(
            BroadcastStatusKind.PARTIAL,
            classifyBroadcastStatus(
                BroadcastStatusMessages.partlyLive(1, 2) +
                    " • kick: failed (the stream connection dropped)",
                active = false,
                starting = false
            )
        )
    }

    @Test
    fun anActiveBroadcastStillWinsOverThePartlyPrefix() {
        assertEquals(
            BroadcastStatusKind.LIVE,
            classifyBroadcastStatus(BroadcastStatusMessages.partlyLive(1, 2), true, false)
        )
    }

    @Test
    fun thePartialAnnouncementSaysSomeDestinationsAreDown() {
        assertEquals(
            "Partly live. Some destinations are not streaming.",
            broadcastAnnouncement(BroadcastStatusKind.PARTIAL, "any")
        )
    }

    @Test
    fun theTopBarAndControlCentreRenderThePartialState() {
        // The in-app pill and the Live page must show PARTLY LIVE — the
        // documented limitation was an amber "CONNECTING" for a running
        // partly-live dual session. Structure pins (Compose runs on device).
        val shell = src("AppShell.kt")
        assertTrue(shell.contains("\"PARTLY LIVE\" to ClayTone.Warning"))
        val centre = src("StreamControlCentre.kt")
        assertTrue(centre.contains("BroadcastStatusKind.PARTIAL -> \"PARTLY LIVE\""))
        assertTrue(centre.contains("kind == BroadcastStatusKind.PARTIAL -> ClayTone.Warning"))
    }

    private fun src(path: String): String {
        val candidates = listOf(
            java.io.File("app/src/main/java/com/jubersaleem/mobilegamingstreamer/$path"),
            java.io.File("src/main/java/com/jubersaleem/mobilegamingstreamer/$path")
        )
        return candidates.firstOrNull { it.isFile }?.readText()
            ?: throw AssertionError("missing source: $path")
    }

    // ---- P0 GO-LIVE: the Direct phase line (GO LIVE card) ----

    @Test
    fun failedPhaseIsNeverRenderedAsIdle() {
        val line = directPhaseLine("FAILED", "YouTube API quota is exhausted for today.")
        assertNotNull(line)
        assertTrue(line!!.contains("FAILED"))
        assertTrue(line.contains("quota"))
        // Blank detail still names the failure honestly.
        assertTrue(directPhaseLine("FAILED", "  ")!!.contains("startup stopped"))
    }

    @Test
    fun inFlightPhasesShowTheirStage() {
        assertEquals(
            "YouTube Direct: PROVISIONING — Waiting for YouTube sign-in…",
            directPhaseLine("PROVISIONING", "Waiting for YouTube sign-in…")
        )
        assertEquals("YouTube Direct: STARTING", directPhaseLine("STARTING", ""))
    }

    @Test
    fun idleWithNoDetailRendersNothing() {
        assertNull(directPhaseLine("IDLE", ""))
        assertNotNull(directPhaseLine("IDLE", "leftover detail"))
    }
}
