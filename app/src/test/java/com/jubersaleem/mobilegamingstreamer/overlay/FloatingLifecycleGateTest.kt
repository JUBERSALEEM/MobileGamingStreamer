package com.jubersaleem.mobilegamingstreamer.overlay

import com.jubersaleem.mobilegamingstreamer.direct.DirectLifecycle.DirectPhase
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * LIVE must reflect the destination's lifecycle. For a YouTube Direct session,
 * the socket being up (service `active`) is not enough: YouTube must confirm.
 */
class FloatingLifecycleGateTest {

    @Test
    fun aYouTubeSessionIsNotLiveUntilYouTubeConfirmsIt() {
        // The socket is sending media (active), but YouTube has not confirmed live yet.
        assertEquals(
            FloatingStatus.STARTING,
            FloatingStatus.LIVE.gatedByLifecycle(DirectPhase.STARTING, directLiveConfirmed = false)
        )
        assertEquals(
            FloatingStatus.STARTING,
            FloatingStatus.LIVE.gatedByLifecycle(DirectPhase.PROVISIONING, directLiveConfirmed = false)
        )
    }

    @Test
    fun aConfirmedYouTubeSessionIsLive() {
        assertEquals(
            FloatingStatus.LIVE,
            FloatingStatus.LIVE.gatedByLifecycle(DirectPhase.LIVE, directLiveConfirmed = true)
        )
    }

    @Test
    fun aYouTubeReconnectAndFailureAreNotLive() {
        assertEquals(
            FloatingStatus.RECONNECTING,
            FloatingStatus.LIVE.gatedByLifecycle(DirectPhase.RECONNECTING, directLiveConfirmed = false)
        )
        assertEquals(
            FloatingStatus.ERROR,
            FloatingStatus.LIVE.gatedByLifecycle(DirectPhase.FAILED, directLiveConfirmed = false)
        )
    }

    @Test
    fun aCustomRtmpSessionHasNoLifecycleSignalSoItsStatusIsNotChanged() {
        // IDLE is the phase for a custom RTMP destination. Nothing is gated.
        assertEquals(
            FloatingStatus.LIVE,
            FloatingStatus.LIVE.gatedByLifecycle(DirectPhase.IDLE, directLiveConfirmed = false)
        )
    }

    @Test
    fun theGateNeverChangesAStatusThatIsNotLive() {
        for (status in FloatingStatus.values().filter { it != FloatingStatus.LIVE }) {
            assertEquals(status, status.gatedByLifecycle(DirectPhase.STARTING, directLiveConfirmed = false))
        }
    }
}
