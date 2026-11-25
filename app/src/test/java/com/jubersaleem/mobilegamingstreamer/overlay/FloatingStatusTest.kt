package com.jubersaleem.mobilegamingstreamer.overlay

import com.jubersaleem.mobilegamingstreamer.classifyBroadcastStatus
import com.jubersaleem.mobilegamingstreamer.isStartingBroadcastMessage
import org.junit.Assert.assertEquals
import org.junit.Test

class FloatingStatusTest {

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
}
