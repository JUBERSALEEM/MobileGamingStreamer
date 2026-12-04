package com.jubersaleem.mobilegamingstreamer.overlay

import com.jubersaleem.mobilegamingstreamer.BroadcastStatusKind
import com.jubersaleem.mobilegamingstreamer.BroadcastStatusMessages
import com.jubersaleem.mobilegamingstreamer.classifyBroadcastStatus
import com.jubersaleem.mobilegamingstreamer.isStartingBroadcastMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class FloatingStatusTest {
    @org.junit.Test fun activeButStarvedPillShowsDegradedAndAllowsStop() {
        org.junit.Assert.assertEquals(FloatingStatus.DEGRADED,
            floatingStatusFor(com.jubersaleem.mobilegamingstreamer.BroadcastStatusKind.DEGRADED,
                true, com.jubersaleem.mobilegamingstreamer.BroadcastStatusMessages.DEGRADED_PREFIX + "video starved", false))
        org.junit.Assert.assertEquals("DEGRADED", FloatingStatus.DEGRADED.label())
        org.junit.Assert.assertEquals(FloatingStatus.STOPPING,
            floatingStatusFor(com.jubersaleem.mobilegamingstreamer.BroadcastStatusKind.DEGRADED,
                true, com.jubersaleem.mobilegamingstreamer.BroadcastStatusMessages.DEGRADED_PREFIX + "video starved", true))
    }


    /** Same derivation the service uses from its status broadcast. */
    private fun status(message: String, active: Boolean, stopRequested: Boolean = false): FloatingStatus {
        val starting = !active && isStartingBroadcastMessage(message)
        val kind = classifyBroadcastStatus(message, active, starting)
        return floatingStatusFor(kind, active, message, stopRequested)
    }

    @Test
    fun liveOnlyWhenTheServiceReportsActive() {
        assertEquals(FloatingStatus.LIVE, status("LIVE • 8123 kbps", active = true))
        // A "connected" line is not live. It must not show LIVE before the broadcast is active.
        assertEquals(FloatingStatus.STARTING, status("Connected • Waiting for outgoing video", active = false))
    }

    @Test
    fun idleIsTheDefaultSetupState() {
        assertEquals(FloatingStatus.IDLE, status("Broadcast stopped", active = false))
        assertEquals(FloatingStatus.IDLE, status("Broadcast service stopped", active = false))
    }

    @Test
    fun errorsMapToError() {
        assertEquals(FloatingStatus.ERROR, status("Stream authentication failed. Check the stream key.", active = false))
    }

    @Test
    fun reconnectingIsReportedDuringStartupRecovery() {
        assertEquals(FloatingStatus.RECONNECTING, status("Reconnecting…", active = false))
        assertEquals(FloatingStatus.RECONNECTING, status("Reconnecting…", active = false, stopRequested = false))
    }

    @Test
    fun stoppingIsShownOnlyAfterAConfirmedStopWhileLiveOrStarting() {
        assertEquals(FloatingStatus.STOPPING, status("LIVE • 8123 kbps", active = true, stopRequested = true))
        assertEquals(FloatingStatus.STOPPING, status("Connecting to streaming server…", active = false, stopRequested = true))
        // Stopped, so the request is over and it returns to Idle.
        assertEquals(FloatingStatus.IDLE, status("Broadcast stopped", active = false, stopRequested = true))
    }

    @Test
    fun aStopRequestDoesNotChangeAnErrorOrIdleState() {
        assertEquals(FloatingStatus.ERROR, status("Stream authentication failed. Check the stream key.", active = false, stopRequested = true))
    }

    @Test
    fun pillShowsTheTransitionalStatusAndNeverLiveWithoutTheFlag() {
        assertEquals("STOPPING", LiveDashboardState(streaming = true, live = true, floatingStatus = FloatingStatus.STOPPING).statusLine())
        assertEquals("ERROR", LiveDashboardState(streaming = false, floatingStatus = FloatingStatus.ERROR).statusLine())
        assertEquals("RECONNECTING", LiveDashboardState(streaming = true, floatingStatus = FloatingStatus.RECONNECTING).statusLine())
        // Streaming but not confirmed live: CONNECTING, never LIVE.
        assertEquals("CONNECTING", LiveDashboardState(streaming = true, live = false).statusLine())
    }

    // ---- Dual sessions: a partly live session is never LIVE ----------------

    private val partlyMessage =
        BroadcastStatusMessages.partlyLive(1, 2) +
            " · horizontal: live 8000 kbps • vertical: failed (the stream connection dropped)"

    @Test
    fun aPartlyLiveSessionIsPartialNotLive() {
        assertEquals(FloatingStatus.PARTIAL, status(partlyMessage, active = false))
    }

    @Test
    fun aPartlyLiveSessionKeepsAStopControl() {
        // Still on the air: a confirmed stop must reach STOPPING, not be dropped.
        assertEquals(FloatingStatus.STOPPING, status(partlyMessage, active = false, stopRequested = true))
    }

    @Test
    fun aPartlyLiveSessionWordedAsAFailureIsStillPartialNotError() {
        assertEquals(FloatingStatus.PARTIAL, status(partlyMessage, active = false))
        // The kind is PARTIAL, not STARTING: a STARTING kind is shown as CONNECTING
        // in the app bar, which would misreport a session that is already running.
        val kind = classifyBroadcastStatus(partlyMessage, active = false, starting = true)
        assertEquals(BroadcastStatusKind.PARTIAL, kind)
    }

    @Test
    fun aConnectingDualSessionIsStartingNotPartial() {
        val message = "Connecting, 1 of 2 live · horizontal: live 8000 kbps • vertical: connecting…"
        assertEquals(FloatingStatus.STARTING, status(message, active = false))
    }

    @Test
    fun onlyAnActiveSessionReportsLive() {
        assertFalse(status(partlyMessage, active = false) == FloatingStatus.LIVE)
        assertEquals(FloatingStatus.LIVE, status("LIVE · horizontal: live • vertical: live", active = true))
    }

    // ---- P0 GO-LIVE: activity-side Direct phases must be visible ----

    @Test
    fun provisioningPhasePromotesAnIdleChipToStarting() {
        // The armed overlay must not show a bare IDLE chip while the
        // activity is preparing/authenticating/provisioning.
        assertEquals(
            FloatingStatus.STARTING,
            FloatingStatus.IDLE.withDirectPhase(
                com.jubersaleem.mobilegamingstreamer.direct.DirectLifecycle.DirectPhase.PROVISIONING
            )
        )
    }

    @Test
    fun failedDirectPhaseShowsErrorEvenWhenWordingMissesKeywords() {
        // "Screen sharing permission was not granted" contains NO
        // classifier keyword — the phase itself decides, so a failed
        // GO LIVE can never decay into a misleading IDLE chip.
        assertEquals(
            FloatingStatus.ERROR,
            FloatingStatus.IDLE.withDirectPhase(
                com.jubersaleem.mobilegamingstreamer.direct.DirectLifecycle.DirectPhase.FAILED
            )
        )
        assertEquals(
            FloatingStatus.ERROR,
            FloatingStatus.STARTING.withDirectPhase(
                com.jubersaleem.mobilegamingstreamer.direct.DirectLifecycle.DirectPhase.FAILED
            )
        )
    }

    @Test
    fun withDirectPhaseNeverTouchestLiveOrReconnecting() {
        val phases = com.jubersaleem.mobilegamingstreamer.direct.DirectLifecycle.DirectPhase
        assertEquals(FloatingStatus.LIVE, FloatingStatus.LIVE.withDirectPhase(phases.PROVISIONING))
        assertEquals(
            FloatingStatus.RECONNECTING,
            FloatingStatus.RECONNECTING.withDirectPhase(phases.PROVISIONING)
        )
        assertEquals(FloatingStatus.IDLE, FloatingStatus.IDLE.withDirectPhase(phases.IDLE))
        assertEquals(FloatingStatus.IDLE, FloatingStatus.IDLE.withDirectPhase(phases.COMPLETED))
    }
}

