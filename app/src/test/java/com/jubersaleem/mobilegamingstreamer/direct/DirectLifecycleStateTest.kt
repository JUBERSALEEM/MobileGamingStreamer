package com.jubersaleem.mobilegamingstreamer.direct

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DirectLifecycleStateTest {

    @Test
    fun provisioningSuccessMovesToReadyAndPreservesIds() {
        var s = DirectLifecycle.Session()
        s = DirectLifecycle.reduce(s, DirectLifecycle.Event.StartProvision)
        assertEquals(DirectLifecycle.Phase.PROVISIONING, s.phase)
        s = DirectLifecycle.reduce(
            s,
            DirectLifecycle.Event.Provisioned("bc1", "bc1", "Title", 52)
        )
        assertEquals(DirectLifecycle.Phase.READY, s.phase)
        assertEquals("bc1", s.broadcastId)
        assertEquals("bc1", s.videoId)
        assertEquals(52, s.quotaSpent)
    }

    @Test
    fun provisioningFailureIsFatal() {
        var s = DirectLifecycle.reduce(DirectLifecycle.Session(), DirectLifecycle.Event.StartProvision)
        s = DirectLifecycle.reduce(s, DirectLifecycle.Event.Fail(DirectErrors.quotaGuardrail()))
        assertEquals(DirectLifecycle.Phase.FAILED, s.phase)
        assertTrue(s.failure != null)
    }

    @Test
    fun handoffAndConfirmLiveReachLive() {
        var s = DirectLifecycle.reduce(DirectLifecycle.Session(), DirectLifecycle.Event.StartProvision)
        s = DirectLifecycle.reduce(s, DirectLifecycle.Event.Provisioned("bc1", "bc1", "T", 52))
        s = DirectLifecycle.reduce(s, DirectLifecycle.Event.Handoff)
        assertEquals(DirectLifecycle.Phase.GOING_LIVE, s.phase)
        s = DirectLifecycle.reduce(s, DirectLifecycle.Event.ConfirmLive)
        assertEquals(DirectLifecycle.Phase.LIVE, s.phase)
        assertTrue(DirectLifecycle.isOnAir(s))
    }

    @Test
    fun stopFromLiveMovesToCompletingThenCompleteAckResets() {
        var s = DirectLifecycle.reduce(DirectLifecycle.Session(), DirectLifecycle.Event.StartProvision)
        s = DirectLifecycle.reduce(s, DirectLifecycle.Event.Provisioned("bc1", "bc1", "T", 52))
        s = DirectLifecycle.reduce(s, DirectLifecycle.Event.Handoff)
        s = DirectLifecycle.reduce(s, DirectLifecycle.Event.ConfirmLive)
        s = DirectLifecycle.reduce(s, DirectLifecycle.Event.Stop)
        assertEquals(DirectLifecycle.Phase.COMPLETING, s.phase)
        assertEquals("bc1", DirectLifecycle.liveBroadcastId(s))
        s = DirectLifecycle.reduce(s, DirectLifecycle.Event.CompleteAck)
        assertEquals(DirectLifecycle.Phase.IDLE, s.phase)
        assertFalse(DirectLifecycle.isOnAir(s))
    }

    @Test
    fun nonFatalFailureDuringLiveIsWarningNotFatal() {
        var s = DirectLifecycle.reduce(DirectLifecycle.Session(), DirectLifecycle.Event.StartProvision)
        s = DirectLifecycle.reduce(s, DirectLifecycle.Event.Provisioned("bc1", "bc1", "T", 52))
        s = DirectLifecycle.reduce(s, DirectLifecycle.Event.Handoff)
        s = DirectLifecycle.reduce(s, DirectLifecycle.Event.ConfirmLive)
        s = DirectLifecycle.reduce(s, DirectLifecycle.Event.Fail(DirectErrors.transport()))
        assertEquals(DirectLifecycle.Phase.LIVE, s.phase)
        assertTrue(s.warning?.isNotBlank() == true)
        assertEquals(null, s.failure)
    }

    @Test
    fun directPhaseConstantsExposeDistinctStates() {
        assertEquals("IDLE", DirectLifecycle.DirectPhase.IDLE)
        assertEquals("PROVISIONING", DirectLifecycle.DirectPhase.PROVISIONING)
        assertEquals("STARTING", DirectLifecycle.DirectPhase.STARTING)
        assertEquals("LIVE", DirectLifecycle.DirectPhase.LIVE)
        assertEquals("RECONNECTING", DirectLifecycle.DirectPhase.RECONNECTING)
        assertEquals("STOPPING", DirectLifecycle.DirectPhase.STOPPING)
        assertEquals("FAILED", DirectLifecycle.DirectPhase.FAILED)
        assertEquals("COMPLETED", DirectLifecycle.DirectPhase.COMPLETED)
    }
}
