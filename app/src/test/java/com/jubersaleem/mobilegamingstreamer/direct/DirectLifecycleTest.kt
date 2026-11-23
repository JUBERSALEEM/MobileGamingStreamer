package com.jubersaleem.mobilegamingstreamer.direct

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * N3 lifecycle pins: the IDLE → PROVISIONING → READY → GOING_LIVE →
 * LIVE → COMPLETING → IDLE path, fatal-only-while-provisioning
 * failures, best-effort transitions (a failed transition warns but
 * never kills a live session), and quota accounting. No key
 * material may enter the session state.
 */
class DirectLifecycleTest {
    private val netFail = DirectErrors.transport()

    @Test fun happyPathReachesLiveAndCompletes() {
        var s = DirectLifecycle.Session()
        s = DirectLifecycle.reduce(s, DirectLifecycle.Event.StartProvision)
        assertEquals(DirectLifecycle.Phase.PROVISIONING, s.phase)
        s = DirectLifecycle.reduce(
            s,
            DirectLifecycle.Event.Provisioned("b1", null, "Title", 152)
        )
        assertEquals(DirectLifecycle.Phase.READY, s.phase)
        assertEquals("b1", s.broadcastId)
        assertEquals(152, s.quotaSpent)
        s = DirectLifecycle.reduce(s, DirectLifecycle.Event.Handoff)
        assertEquals(DirectLifecycle.Phase.GOING_LIVE, s.phase)
        assertTrue(DirectLifecycle.isOnAir(s))
        s = DirectLifecycle.reduce(s, DirectLifecycle.Event.VideoId("v1"))
        assertEquals("v1", s.videoId)
        s = DirectLifecycle.reduce(s, DirectLifecycle.Event.ConfirmLive)
        assertEquals(DirectLifecycle.Phase.LIVE, s.phase)
        assertEquals("b1", DirectLifecycle.liveBroadcastId(s))
        s = DirectLifecycle.reduce(s, DirectLifecycle.Event.Stop)
        assertEquals(DirectLifecycle.Phase.COMPLETING, s.phase)
        s = DirectLifecycle.reduce(s, DirectLifecycle.Event.CompleteAck)
        assertEquals(DirectLifecycle.Phase.IDLE, s.phase)
        assertNull(s.broadcastId)
        // Quota accounting survives the reset (day-capped ledger input).
        assertEquals(152, s.quotaSpent)
    }

    @Test fun provisioningFailureIsFatalAndRetryable() {
        var s = DirectLifecycle.reduce(
            DirectLifecycle.Session(),
            DirectLifecycle.Event.StartProvision
        )
        s = DirectLifecycle.reduce(s, DirectLifecycle.Event.Fail(netFail))
        assertEquals(DirectLifecycle.Phase.FAILED, s.phase)
        assertEquals(netFail, s.failure)
        assertFalse(DirectLifecycle.isOnAir(s))
        assertNull(DirectLifecycle.liveBroadcastId(s))
        // Retry reopens provisioning; the failure clears.
        s = DirectLifecycle.reduce(s, DirectLifecycle.Event.StartProvision)
        assertEquals(DirectLifecycle.Phase.PROVISIONING, s.phase)
        assertNull(s.failure)
    }

    @Test fun liveFailureWarnsButNeverKills() {
        var s = DirectLifecycle.Session(phase = DirectLifecycle.Phase.LIVE, broadcastId = "b1")
        s = DirectLifecycle.reduce(s, DirectLifecycle.Event.Fail(netFail))
        assertEquals(DirectLifecycle.Phase.LIVE, s.phase)
        assertNull(s.failure)
        assertEquals(netFail.message, s.warning)
        // A stop from a warned live session still completes cleanly.
        s = DirectLifecycle.reduce(s, DirectLifecycle.Event.Stop)
        assertEquals(DirectLifecycle.Phase.COMPLETING, s.phase)
        assertNull(s.warning)
    }

    @Test fun strayEventsNeverMoveTheSession() {
        val idle = DirectLifecycle.Session()
        assertEquals(
            idle,
            DirectLifecycle.reduce(idle, DirectLifecycle.Event.ConfirmLive)
        )
        assertEquals(idle, DirectLifecycle.reduce(idle, DirectLifecycle.Event.Handoff))
        assertEquals(idle, DirectLifecycle.reduce(idle, DirectLifecycle.Event.Fail(netFail)))
        val ready = DirectLifecycle.Session(phase = DirectLifecycle.Phase.READY, broadcastId = "b")
        assertEquals(
            ready,
            DirectLifecycle.reduce(ready, DirectLifecycle.Event.StartProvision)
        )
        // A late provision answer for a dead round never resurrects it.
        assertEquals(
            idle,
            DirectLifecycle.reduce(
                idle,
                DirectLifecycle.Event.Provisioned("bX", null, "stray", 50)
            )
        )
    }

    @Test fun stopFromIdlePhasesClearsHome() {
        val ready = DirectLifecycle.Session(phase = DirectLifecycle.Phase.READY, broadcastId = "b")
        val cleared = DirectLifecycle.reduce(ready, DirectLifecycle.Event.Stop)
        assertEquals(DirectLifecycle.Phase.IDLE, cleared.phase)
        assertNull(cleared.broadcastId)
    }

    @Test fun confirmLiveBeforeHandoffNeverGoesLive() {
        // Provisioning alone can never reach LIVE: only a frames
        // confirmation after the handoff moves the session there.
        val provisioning = DirectLifecycle.Session(phase = DirectLifecycle.Phase.PROVISIONING)
        assertEquals(
            provisioning,
            DirectLifecycle.reduce(provisioning, DirectLifecycle.Event.ConfirmLive)
        )
        val failed = DirectLifecycle.Session(
            phase = DirectLifecycle.Phase.FAILED,
            failure = netFail
        )
        assertEquals(
            failed,
            DirectLifecycle.reduce(failed, DirectLifecycle.Event.ConfirmLive)
        )
        val completing = DirectLifecycle.Session(
            phase = DirectLifecycle.Phase.COMPLETING,
            broadcastId = "b1"
        )
        assertEquals(
            completing,
            DirectLifecycle.reduce(completing, DirectLifecycle.Event.ConfirmLive)
        )
    }
}
