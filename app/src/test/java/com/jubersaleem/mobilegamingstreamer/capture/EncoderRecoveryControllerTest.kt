package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 07 production integration: the bounded recovery controller.
 * Behavioral cases only — a controller driven by a scripted sequence of real-style windows.
 */
class EncoderRecoveryControllerTest {

    private fun evidence(): DeviceEncoderEvidence =
        DeviceEncoderEvidence(true, listOf(
            AvcEncoderFacts("hw.encoder", SizeRateQuery { w, h, f -> w * h <= 2560 * 1440 && f <= 60 }, 2)
        ))

    private fun controller(minCooldownMs: Long = 10_000L) =
        EncoderRecoveryController("group", false, 3, minCooldownMs)

    /** Feed [n] healthy windows (60 frames each, 2 s) followed by the given window. */
    private fun driveToStall(c: EncoderRecoveryController, startNow: Long = 1_000L) {
        // 3 consecutive below-threshold windows -> STALL (minConsecutiveBadWindows = 3).
        c.noteWindow(startNow, "1920x1080@30", 30, 2_000, 10, 0, 0, 0, 0, 1)
        c.noteWindow(startNow + 2_000, "1920x1080@30", 30, 2_000, 10, 0, 0, 0, 0, 1)
        c.noteWindow(startNow + 4_000, "1920x1080@30", 30, 2_000, 10, 0, 0, 0, 0, 1)
    }

    private fun profile(quality: String, fps: Int = 30) = com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile(
        quality = quality, fps = fps
    )

    @Test
    fun freshControllerHasNoPendingNorKnownGood() {
        val c = controller()
        assertFalse(c.isPending())
        assertNull(c.knownGoodProfile)
        assertNull(c.lastRefusal)
    }

    @Test
    fun stallingFeedProducesPlanAndFenceBlocksSecondDecision() {
        val c = controller()
        driveToStall(c)
        val decision = c.evaluate(6_000, "1080p", 30, evidence())
        assertNotNull("STALL must produce a plan", decision)
        assertNotNull(decision!!.plan)
        c.markPending(profile("720p"), 6_500, decision.plan!!.attempt)
        assertSamePendingFenceAndDecision(c, 6_500)
    }

    private fun assertSamePendingFenceAndDecision(c: EncoderRecoveryController, now: Long) {
        // A second evaluate while pending must refuse silently.
        assertNull(c.evaluate(now, "1080p", 30, evidence()))
    }

    @Test
    fun recordAttemptConsumesBoundedAttemptAndClearsPending() {
        val c = controller()
        driveToStall(c)
        val decision = c.evaluate(6_000, "1080p", 30, evidence())!!
        c.markPending(profile("720p"), 6_500, decision.plan!!.attempt)
        c.recordAttempt(7_000)
        assertFalse(c.isPending())
        assertEquals(1, c.attemptsUsed())
    }

    @Test
    fun verifiedCommitAdvancesKnownGoodAndRollbackKeepsPrior() {
        val c = controller()
        val initial = profile("1080p")
        c.markKnownGood(initial)
        assertEquals(initial, c.knownGoodProfile)
        // rollback path: attempt recorded, known-good unchanged
        c.markPending(profile("720p"), 5_000, 1)
        c.recordAttempt(6_000)
        assertEquals(initial, c.knownGoodProfile)
        // verified commit: known-good advances
        val alt = profile("720p", 30)
        c.markKnownGood(alt)
        assertEquals(alt, c.knownGoodProfile)
    }

    @Test
    fun resetForgetsAllEvidence() {
        val c = controller()
        driveToStall(c)
        assertTrue(c.ledger.snapshot().isNotEmpty() || c.monitor.status().status == HealthStatus.STALL)
        c.reset()
        assertTrue(c.ledger.snapshot().isEmpty())
        assertFalse(c.isPending())
        assertNull(c.knownGoodProfile)
        assertNull(c.lastRefusal)
    }

    @Test
    fun exhaustedAttemptBudgetIsExplicitRefusal() {
        val c = controller(minCooldownMs = 0L)
        driveToStall(c)
        // Fresh STALL + 3 attempts -> 4th plan is refused.
        for (i in 1..3) {
            val decision = c.evaluate(6_000L + i * 1_000, "1080p", 30, evidence())
            assertNotNull("attempt $i must plan", decision)
            c.markPending(profile("720p"), 6_500L + i * 1_000, decision!!.plan!!.attempt)
            c.recordAttempt(7_000L + i * 1_000)
        }
        val refused = c.evaluate(10_000, "1080p", 30, evidence())
        assertNull(refused)
        assertNotNull(c.lastRefusal)
        assertTrue(c.lastRefusal!!.contains("budget"))
    }

    @Test
    fun healthyFeedProducesNoPlan() {
        val c = controller()
        c.noteWindow(1_000, "1920x1080@30", 30, 2_000, 60, 0, 0, 0, 0, 1)
        c.noteWindow(3_000, "1920x1080@30", 30, 2_000, 60, 0, 0, 0, 0, 1)
        assertNull(c.evaluate(4_000, "1080p", 30, evidence()))
    }

    @Test
    fun generationFencesStaleLedgerEvidence() {
        val c = controller()
        c.noteWindow(1_000, "1280x720@30", 30, 2_000, 60, 0, 0, 0, 0, 1)
        c.noteWindow(3_000, "1280x720@30", 30, 2_000, 60, 0, 0, 0, 0, 1)
        // generation-2 window invalidates every carried entry and starts the run fresh.
        c.noteWindow(5_000, "1280x720@30", 30, 2_000, 60, 0, 0, 0, 0, 2)
        val w = c.ledger.snapshot()["1280x720@30"]!!
        assertEquals(2L, w.codecGeneration)
        assertEquals(2_000L, w.runtimeWindowMs)
    }
}
