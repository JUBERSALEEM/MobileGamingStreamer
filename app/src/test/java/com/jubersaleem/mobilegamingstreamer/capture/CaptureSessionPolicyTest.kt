package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P0-C capture/broadcast state-split behavior. The policy is the only
 * decider the service consults for capture-phase moves, so these JVM
 * tests execute the real continuity logic: every transition below runs
 * in production through the service's interrupt/attach/deny paths.
 */
class CaptureSessionPolicyTest {
    private val fresh = CaptureSessionState()

    @Test fun initialStartGoesActive() {
        assertEquals(
            CapturePhase.ACTIVE,
            CaptureSessionPolicy.onCaptureStarted(fresh).phase
        )
    }

    @Test fun startIsIdempotent() {
        val active = CaptureSessionState(CapturePhase.ACTIVE)
        assertEquals(active, CaptureSessionPolicy.onCaptureStarted(active))
    }

    /** BGMI closed from Recents: undifferentiated session end. */
    @Test fun projectionStopInterruptsFromActive() {
        val next = CaptureSessionPolicy.onProjectionStopped(
            CaptureSessionState(CapturePhase.ACTIVE)
        )
        assertEquals(CapturePhase.TEMPORARILY_UNAVAILABLE, next.phase)
    }

    /** A fresh projection may die before its first frame: retreat, never stick. */
    @Test fun projectionStopRetreatsFromRecovering() {
        val next = CaptureSessionPolicy.onProjectionStopped(
            CaptureSessionState(CapturePhase.RECOVERING)
        )
        assertEquals(CapturePhase.TEMPORARILY_UNAVAILABLE, next.phase)
    }

    @Test fun strayStopChangesNothing() {
        for (phase in listOf(
            CapturePhase.NOT_STARTED,
            CapturePhase.REQUESTING_PERMISSION,
            CapturePhase.TEMPORARILY_UNAVAILABLE,
            CapturePhase.REAUTHORIZATION_REQUIRED
        )) {
            val state = CaptureSessionState(phase)
            assertEquals(state, CaptureSessionPolicy.onProjectionStopped(state))
        }
    }

    @Test fun reauthRequestEntersRequesting() {
        for (phase in listOf(
            CapturePhase.TEMPORARILY_UNAVAILABLE,
            CapturePhase.REAUTHORIZATION_REQUIRED
        )) {
            assertEquals(
                CapturePhase.REQUESTING_PERMISSION,
                CaptureSessionPolicy.onReauthRequested(CaptureSessionState(phase)).phase
            )
        }
    }

    @Test fun reauthRequestFromLivePhasesIsIgnored() {
        for (phase in listOf(
            CapturePhase.NOT_STARTED,
            CapturePhase.REQUESTING_PERMISSION,
            CapturePhase.ACTIVE,
            CapturePhase.RECOVERING
        )) {
            val state = CaptureSessionState(phase)
            assertEquals(state, CaptureSessionPolicy.onReauthRequested(state))
        }
    }

    /** Fresh consent in hand: the attach attempt begins. */
    @Test fun reauthStartEntersRecovering() {
        for (phase in listOf(
            CapturePhase.TEMPORARILY_UNAVAILABLE,
            CapturePhase.REAUTHORIZATION_REQUIRED,
            CapturePhase.REQUESTING_PERMISSION
        )) {
            assertEquals(
                CapturePhase.RECOVERING,
                CaptureSessionPolicy.onReauthStarted(CaptureSessionState(phase)).phase
            )
        }
    }

    /** Double consent results / reauth while live or already recovering: ignore. */
    @Test fun duplicateReauthStartIsIgnored() {
        for (phase in listOf(
            CapturePhase.NOT_STARTED,
            CapturePhase.ACTIVE,
            CapturePhase.RECOVERING
        )) {
            val state = CaptureSessionState(phase)
            assertEquals(state, CaptureSessionPolicy.onReauthStarted(state))
        }
    }

    /** First post-attach frame signal restores ACTIVE. */
    @Test fun framesResumedRestoresActive() {
        assertEquals(
            CapturePhase.ACTIVE,
            CaptureSessionPolicy.onFramesResumed(
                CaptureSessionState(CapturePhase.RECOVERING)
            ).phase
        )
    }

    @Test fun strayFrameSignalChangesNothing() {
        for (phase in CapturePhase.values()) {
            if (phase == CapturePhase.RECOVERING) continue
            val state = CaptureSessionState(phase)
            assertEquals("$phase", state, CaptureSessionPolicy.onFramesResumed(state))
        }
    }

    /** Denied consent sticks the need for action. */
    @Test fun consentDeniedSticksReauthorizationRequired() {
        for (phase in listOf(
            CapturePhase.TEMPORARILY_UNAVAILABLE,
            CapturePhase.REQUESTING_PERMISSION,
            CapturePhase.RECOVERING
        )) {
            assertEquals(
                CapturePhase.REAUTHORIZATION_REQUIRED,
                CaptureSessionPolicy.onConsentDenied(CaptureSessionState(phase)).phase
            )
        }
    }

    @Test fun strayDenialChangesNothing() {
        for (phase in listOf(
            CapturePhase.NOT_STARTED,
            CapturePhase.ACTIVE,
            CapturePhase.REAUTHORIZATION_REQUIRED
        )) {
            val state = CaptureSessionState(phase)
            assertEquals(state, CaptureSessionPolicy.onConsentDenied(state))
        }
    }

    /** Attach threw or the reauth bound fired: retreat, broadcast alive. */
    @Test fun reauthFailedRetreatsFromRecovering() {
        assertEquals(
            CapturePhase.REAUTHORIZATION_REQUIRED,
            CaptureSessionPolicy.onReauthFailed(
                CaptureSessionState(CapturePhase.RECOVERING)
            ).phase
        )
    }

    @Test fun strayReauthFailureChangesNothing() {
        for (phase in CapturePhase.values()) {
            if (phase == CapturePhase.RECOVERING) continue
            val state = CaptureSessionState(phase)
            assertEquals("$phase", state, CaptureSessionPolicy.onReauthFailed(state))
        }
    }

    /** Explicit stop / disconnect / destroy always resets. */
    @Test fun stoppedResetsEveryPhase() {
        for (phase in CapturePhase.values()) {
            assertEquals(
                "$phase",
                CapturePhase.NOT_STARTED,
                CaptureSessionPolicy.onStopped(CaptureSessionState(phase)).phase
            )
        }
    }

    @Test fun videoFlowsOnlyWhenActive() {
        for (phase in CapturePhase.values()) {
            assertEquals(
                "$phase",
                phase == CapturePhase.ACTIVE,
                CaptureSessionPolicy.isVideoFlowing(phase)
            )
        }
    }

    @Test fun interruptionBannerShowsForDownOrUnconfirmedVideo() {
        val interrupted = setOf(
            CapturePhase.TEMPORARILY_UNAVAILABLE,
            CapturePhase.REAUTHORIZATION_REQUIRED,
            CapturePhase.RECOVERING
        )
        for (phase in CapturePhase.values()) {
            assertEquals(
                "$phase",
                phase in interrupted,
                CaptureSessionPolicy.isInterrupted(phase)
            )
        }
    }

    /** Full BGMI close → reopen → reauthorize → resume cycle. */
    @Test fun fullInterruptionCycleReturnsToActive() {
        var state = CaptureSessionPolicy.onCaptureStarted(fresh)
        state = CaptureSessionPolicy.onProjectionStopped(state)
        assertEquals(CapturePhase.TEMPORARILY_UNAVAILABLE, state.phase)
        state = CaptureSessionPolicy.onReauthRequested(state)
        assertEquals(CapturePhase.REQUESTING_PERMISSION, state.phase)
        state = CaptureSessionPolicy.onReauthStarted(state)
        assertEquals(CapturePhase.RECOVERING, state.phase)
        state = CaptureSessionPolicy.onFramesResumed(state)
        assertEquals(CapturePhase.ACTIVE, state.phase)
    }

    /** Deny → retry → grant → resume: repeated cycles stay coherent. */
    @Test fun denyThenRetryCycleRecovers() {
        var state = CaptureSessionState(CapturePhase.ACTIVE)
        state = CaptureSessionPolicy.onProjectionStopped(state)
        state = CaptureSessionPolicy.onReauthRequested(state)
        state = CaptureSessionPolicy.onConsentDenied(state)
        assertEquals(CapturePhase.REAUTHORIZATION_REQUIRED, state.phase)
        // User taps Reconnect again after the denial.
        state = CaptureSessionPolicy.onReauthRequested(state)
        assertEquals(CapturePhase.REQUESTING_PERMISSION, state.phase)
        state = CaptureSessionPolicy.onReauthStarted(state)
        state = CaptureSessionPolicy.onFramesResumed(state)
        assertEquals(CapturePhase.ACTIVE, state.phase)
    }

    /** Failed attach → retry → resume: the phase never sticks. */
    @Test fun failedAttachThenRetryRecovers() {
        var state = CaptureSessionState(CapturePhase.ACTIVE)
        repeat(3) {
            state = CaptureSessionPolicy.onProjectionStopped(state)
            state = CaptureSessionPolicy.onReauthStarted(state)
            state = CaptureSessionPolicy.onReauthFailed(state)
            assertEquals(CapturePhase.REAUTHORIZATION_REQUIRED, state.phase)
        }
        state = CaptureSessionPolicy.onReauthStarted(state)
        state = CaptureSessionPolicy.onFramesResumed(state)
        assertEquals(CapturePhase.ACTIVE, state.phase)
    }

    /** The interruption line never claims video health or a cause. */
    @Test fun interruptionCopyStaysHonest() {
        val line = CaptureSessionPolicy.CAPTURE_INTERRUPTED_MESSAGE
        assertFalse(line.contains("still live"))
        assertTrue(line.contains("check destination status"))
        assertTrue(line.contains("Reconnect screen capture"))
        assertFalse(line.contains("BGMI"))
        assertFalse(line.contains("revoked"))
    }

    /** Reauth bound is positive and bounded (25 s). */
    @Test fun reauthBoundIsBounded() {
        assertEquals(25_000L, CaptureSessionPolicy.REAUTH_TIMEOUT_MS)
    }

    @Test fun downstreamMediaVerificationRequiresEveryActiveDestinationInCaptureGeneration() {
        var state = CaptureSessionPolicy.onCaptureStarted(fresh)
        assertEquals(1L, state.captureGeneration)
        assertTrue(state.awaitingDownstreamProof)
        assertFalse(state.isDownstreamRecoveryVerified)

        // Partial verification leaves awaitingDownstreamProof true
        state = CaptureSessionPolicy.onDownstreamMediaVerified(state, setOf("yt"), setOf("yt", "tw"))
        assertTrue(state.awaitingDownstreamProof)
        assertFalse(state.isDownstreamRecoveryVerified)
        assertEquals(setOf("yt"), state.verifiedDestinations)

        // All required active destinations verified clears awaitingDownstreamProof
        state = CaptureSessionPolicy.onDownstreamMediaVerified(state, setOf("tw"), setOf("yt", "tw"))
        assertFalse(state.awaitingDownstreamProof)
        assertTrue(state.isDownstreamRecoveryVerified)
        assertEquals(setOf("yt", "tw"), state.verifiedDestinations)

        // Interruption + reauth advances captureGeneration and resets downstream proof until re-verified
        state = CaptureSessionPolicy.onProjectionStopped(state)
        state = CaptureSessionPolicy.onReauthStarted(state)
        assertEquals(2L, state.captureGeneration)
        state = CaptureSessionPolicy.onFramesResumed(state)
        assertEquals(CapturePhase.ACTIVE, state.phase)
        assertTrue(state.awaitingDownstreamProof)
        assertFalse(state.isDownstreamRecoveryVerified)

        state = CaptureSessionPolicy.onDownstreamMediaVerified(state, setOf("yt", "tw"), setOf("yt", "tw"))
        assertTrue(state.isDownstreamRecoveryVerified)
    }
}
