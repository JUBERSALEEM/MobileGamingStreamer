package com.jubersaleem.mobilegamingstreamer.direct

import com.jubersaleem.mobilegamingstreamer.chat.YouTubeChatApi
import com.jubersaleem.mobilegamingstreamer.direct.GoLivePhasePolicy.Event
import com.jubersaleem.mobilegamingstreamer.direct.GoLivePhasePolicy.FailureRecord
import com.jubersaleem.mobilegamingstreamer.direct.GoLivePhasePolicy.Stage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P0 GO-LIVE startup phase policy: every activity-side transition, the
 * stale-callback rejection, duplicate-tap rejection, honest failure
 * classification (Google quota vs local guardrail vs auth vs consent),
 * and the deterministic retry path. Pure JVM.
 */
class GoLivePhasePolicyTest {

    private val P = GoLivePhasePolicy
    private val IDLE = P.PHASE_IDLE
    private val PROVISIONING = P.PHASE_PROVISIONING
    private val STARTING = P.PHASE_STARTING
    private val FAILED = P.PHASE_FAILED
    private val COMPLETED = P.PHASE_COMPLETED

    private fun decide(current: String, event: Event) = GoLivePhasePolicy.decide(current, event)

    @Test
    fun provisionStartOpensFromIdleFailedAndCompleted() {
        for (from in listOf(IDLE, FAILED, COMPLETED)) {
            val out = decide(from, Event.ProvisionStart)
            assertEquals(PROVISIONING, out.phase)
            assertTrue(out.detail.isNotBlank())
            assertNull(out.failureStage)
        }
    }

    @Test
    fun duplicateGoLiveWhilePreparingIsRejected() {
        // A second GO LIVE tap while a startup is already preparing
        // must NOT restart the phase (deterministic single owner).
        val out = decide(PROVISIONING, Event.ProvisionStart)
        assertEquals(PROVISIONING, out.phase)
        assertEquals("", out.detail)
    }

    @Test
    fun authWaitKeepsProvisioningWithTheSignInDetail() {
        val out = decide(PROVISIONING, Event.AuthWait)
        assertEquals(PROVISIONING, out.phase)
        assertTrue(out.detail.contains("sign-in", ignoreCase = true))
    }

    @Test
    fun terminalAuthBecomesFailedWithTheReason() {
        val out = decide(PROVISIONING, Event.AuthTerminal("Re-link the account, then try again."))
        assertEquals(FAILED, out.phase)
        assertEquals("Re-link the account, then try again.", out.detail)
        assertEquals(Stage.AUTH, out.failureStage)
    }

    @Test
    fun googleQuotaAndLocalGuardrailAreDistinctFailuresBothHonest() {
        // Google's ACTUAL quotaExceeded answer:
        val google = DirectErrors.fromApi(
            YouTubeChatApi.ApiError(403, "quotaExceeded", "daily quota")
        )
        // MGS's LOCAL safety cap (NOT YouTube's limit):
        val local = DirectErrors.quotaGuardrail()
        assertNotEquals(google.message, local.message)
        assertTrue(google.message.contains("YouTube API quota", ignoreCase = true))
        assertTrue(
            "the local guardrail must never masquerade as Google's limit",
            local.message.contains("NOT YouTube's own", ignoreCase = true)
        )
        // Both surface through the policy as FAILED with their own words.
        val googleOut = decide(PROVISIONING, Event.ProvisionFailed(google.message))
        val localOut = decide(PROVISIONING, Event.ProvisionFailed(local.message))
        assertEquals(FAILED, googleOut.phase)
        assertEquals(FAILED, localOut.phase)
        assertEquals(google.message, googleOut.detail)
        assertEquals(local.message, localOut.detail)
        assertEquals(Stage.DIRECT_PROVISIONING, googleOut.failureStage)
    }

    @Test
    fun provisionOkHoldsProvisioningUntilConsent() {
        val out = decide(PROVISIONING, Event.ProvisionOk)
        assertEquals(PROVISIONING, out.phase)
        assertTrue(out.detail.contains("consent", ignoreCase = true))
    }

    @Test
    fun startDispatchedMovesToServiceOwnedStarting() {
        val out = decide(PROVISIONING, Event.StartDispatched)
        assertEquals(STARTING, out.phase)
        assertNull(out.failureStage)
    }

    @Test
    fun staleProvisionFailureCannotRewriteAStartingSession() {
        // The start action was dispatched; a LATE provisioning-failure
        // callback from the abandoned attempt must be ignored.
        val out = decide(STARTING, Event.ProvisionFailed("late failure"))
        assertEquals(STARTING, out.phase)
        assertEquals("", out.detail)
    }

    @Test
    fun consentDeniedIsFailedAndNeverIdle() {
        val out = decide(PROVISIONING, Event.ConsentDenied)
        assertEquals(FAILED, out.phase)
        assertTrue(out.detail.contains("permission", ignoreCase = true))
        assertEquals(Stage.CONSENT, out.failureStage)
    }

    @Test
    fun micDeniedFailsTheYouTubeLegOnly() {
        val youTubeLeg = decide(PROVISIONING, Event.MicDenied)
        assertEquals(FAILED, youTubeLeg.phase)
        assertEquals(Stage.MIC_PERMISSION, youTubeLeg.failureStage)
        // A manual RTMP leg (Direct IDLE = NOT_REQUIRED) is untouched:
        // YouTube was never part of that session.
        val manualLeg = decide(IDLE, Event.MicDenied)
        assertEquals(IDLE, manualLeg.phase)
    }

    @Test
    fun routingRefusalIsFailedWithTheRefusalText() {
        val out = decide(PROVISIONING, Event.RoutingRefused("Dual output refused: mismatched fps"))
        assertEquals(FAILED, out.phase)
        assertEquals(Stage.OUTPUT_ROUTING, out.failureStage)
    }

    @Test
    fun serviceStartFailureReclaimsOwnershipFromStarting() {
        val out = decide(STARTING, Event.ServiceStartFailed("Could not start streaming service"))
        assertEquals(FAILED, out.phase)
        assertEquals(Stage.START_DISPATCH, out.failureStage)
    }

    @Test
    fun stoppedBeforeStartIsCompletedNotFailed() {
        assertEquals(COMPLETED, decide(PROVISIONING, Event.StoppedBeforeStart).phase)
        assertEquals(COMPLETED, decide(STARTING, Event.StoppedBeforeStart).phase)
        // IDLE (nothing in flight) stays IDLE.
        assertEquals(IDLE, decide(IDLE, Event.StoppedBeforeStart).phase)
    }

    @Test
    fun failedNeverSilentlyDecaysToIdleWithoutAFlowEvent() {
        // The core defect this policy exists for: no event combination
        // may turn FAILED into IDLE except an explicit Reset.
        for (event in listOf(
            Event.AuthWait, Event.ProvisionOk, Event.StartDispatched,
            Event.ConsentDenied, Event.MicDenied,
            Event.StoppedBeforeStart
        ) as List<Event>) {
            assertNotEquals(IDLE, decide(FAILED, event).phase)
        }
        assertEquals(IDLE, decide(FAILED, Event.Reset).phase)
    }

    @Test
    fun retryAfterRecoverableFailureRestartsCleanly() {
        val failed = decide(PROVISIONING, Event.ProvisionFailed("Couldn't reach YouTube."))
        val retry = decide(failed.phase, Event.ProvisionStart)
        assertEquals(PROVISIONING, retry.phase)
        assertNull(retry.failureStage)
    }

    @Test
    fun theFailureLineNamesStageAndDispatchTruth() {
        val line = P.failureLine(FailureRecord(Stage.DIRECT_PROVISIONING, "quota", false))
        assertTrue(line.contains("DIRECT_PROVISIONING"))
        assertTrue(line.contains("dispatched: no"))
        assertTrue(line.contains("quota"))
        val dispatched = P.failureLine(FailureRecord(Stage.CONSENT, "denied", true))
        assertTrue(dispatched.contains("dispatched: yes"))
    }

    @Test
    fun theLifecycleFieldNamesMatchTheServiceContract() {
        // The policy must emit the SAME phase strings the service
        // publishes on EXTRA_STATUS_DIRECT_PHASE (one contract).
        val phases = DirectLifecycle.DirectPhase
        assertEquals(phases.IDLE, IDLE)
        assertEquals(phases.PROVISIONING, PROVISIONING)
        assertEquals(phases.STARTING, STARTING)
        assertEquals(phases.FAILED, FAILED)
        assertEquals(phases.COMPLETED, COMPLETED)
    }
}
