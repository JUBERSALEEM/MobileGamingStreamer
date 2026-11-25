package com.jubersaleem.mobilegamingstreamer.direct

import com.jubersaleem.mobilegamingstreamer.direct.DirectLifecycle.DirectPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DirectLiveConfirmationTest {

    @Test
    fun lifecycleMayConfirmFromPhasesAwaitingAVerdict() {
        assertTrue(DirectLiveConfirmation.canConfirmFromLifecycle(DirectPhase.STARTING))
        assertTrue(DirectLiveConfirmation.canConfirmFromLifecycle(DirectPhase.RECONNECTING))
        assertTrue(DirectLiveConfirmation.canConfirmFromLifecycle(DirectPhase.PROVISIONING))
    }

    @Test
    fun failedVerifierCanStillRecoverToLiveWhenYouTubeReportsLive() {
        // The verifier gave up (deadline or sign-in). A later lifecycle poll
        // that reads "live" must still move the overlay to LIVE.
        assertTrue(DirectLiveConfirmation.canConfirmFromLifecycle(DirectPhase.FAILED))
    }

    @Test
    fun lifecycleNeverOverridesTerminalOrNonDirectPhases() {
        assertFalse(DirectLiveConfirmation.canConfirmFromLifecycle(DirectPhase.LIVE))
        assertFalse(DirectLiveConfirmation.canConfirmFromLifecycle(DirectPhase.COMPLETED))
        assertFalse(DirectLiveConfirmation.canConfirmFromLifecycle(DirectPhase.STOPPING))
        assertFalse(DirectLiveConfirmation.canConfirmFromLifecycle(DirectPhase.IDLE))
    }

    @Test
    fun deadlineIsEnforcedAtAndAfterTheLimit() {
        assertFalse(DirectLiveConfirmation.verifyDeadlinePassed(nowMs = 999L, deadlineMs = 1_000L))
        assertTrue(DirectLiveConfirmation.verifyDeadlinePassed(nowMs = 1_000L, deadlineMs = 1_000L))
        assertTrue(DirectLiveConfirmation.verifyDeadlinePassed(nowMs = 5_000L, deadlineMs = 1_000L))
    }

    @Test
    fun signInUnavailableDetailNamesStatusAsUnavailable() {
        assertEquals(
            "YouTube LIVE status unavailable: sign-in needed to verify the broadcast.",
            DirectLiveConfirmation.SIGN_IN_UNAVAILABLE_DETAIL
        )
    }
}
