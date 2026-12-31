package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 07 production integration: end-to-end behavioral recovery — real windows in,
 * bounded decision + plan + verified commit + bounded attempts out. No source-string
 * assertions; only concrete model outcomes.
 */
class RecoveryIntegrationTest {

    private fun evidence(): DeviceEncoderEvidence =
        DeviceEncoderEvidence(true, listOf(
            AvcEncoderFacts("hw.encoder", SizeRateQuery { w, h, f -> w * h <= 2560 * 1440 && f <= 60 }, 2)
        ))

    private fun profile(quality: String, fps: Int = 30) = com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile(
        quality = quality, fps = fps
    )

    /** Feed [n] windows of 60 frames over 2 s at the given fps (healthy). */
    private fun feedHealthy(controller: EncoderRecoveryController, now: Long, key: String, fps: Int, n: Int, gen: Long = 1) {
        for (i in 0 until n) {
            controller.noteWindow(now + i * 2_000, key, fps, 2_000, (fps * 2).toLong(), 0, 0, 0, 0, gen)
        }
    }

    /** Feed [n] windows that deliver far below the target rate (unhealthy). */
    private fun feedDegraded(controller: EncoderRecoveryController, now: Long, key: String, fps: Int, n: Int, gen: Long = 1) {
        for (i in 0 until n) {
            // 10 frames over 2 s at 30 fps = 0.167 ratio -> unhealthy, resets streaks.
            controller.noteWindow(now + i * 2_000, key, fps, 2_000, 10, 0, 0, 0, 0, gen)
        }
    }

    @Test
    fun healthySessionNeverProposesRecovery() {
        val c = EncoderRecoveryController("group", false)
        feedHealthy(c, 1_000, "1920x1080@30", 30, 4)
        assertNull(c.evaluate(10_000, "1080p", 30, evidence()))
    }

    @Test
    fun degradedSessionProducesAStrictlyCheaperPlan_thenCommitAdvancesKnownGood() {
        val c = EncoderRecoveryController("group", false)
        c.markKnownGood(profile("1080p", 30))
        feedHealthy(c, 1_000, "1920x1080@30", 30, 2)
        feedDegraded(c, 5_000, "1920x1080@30", 30, 3)
        val decision = c.evaluate(12_000, "1080p", 30, evidence())
        assertNotNull(decision?.plan)
        val plan = decision!!.plan!!
        val failedPx = 1920 * 1080
        val failedFpsSnap = 30
        val planWork = plan.targetWidth.toLong() * plan.targetHeight * plan.targetFps
        assertTrue("plan must be strictly cheaper", planWork < failedPx.toLong() * failedFpsSnap)
        // The plan targets a config at-or-below the failed rung — never above.
        assertTrue(plan.targetWidth * plan.targetHeight <= failedPx)
        assertTrue(plan.targetFps <= failedFpsSnap)
        // Exactly one pending transaction per group.
        c.markPending(profile(plan.targetQuality, plan.targetFps), 12_500, plan.attempt)
        assertTrue(c.isPending())
        // Second decision is fenced while pending.
        assertNull(c.evaluate(13_000, "1080p", 30, evidence()))
        // A verified commit advances known-good and consumes the attempt.
        c.markKnownGood(profile(plan.targetQuality, plan.targetFps))
        c.recordAttempt(13_500)
        assertEquals(1, c.attemptsUsed())
        assertEquals(plan.targetQuality, c.knownGoodProfile?.quality)
    }

    @Test
    fun failedAttemptsAreCountedAndAcceptedNeverLoops() {
        val c = EncoderRecoveryController("group", false, 3, 0L)
        feedDegraded(c, 1_000, "1920x1080@30", 30, 3)
        val seen = mutableListOf<String?>()
        for (i in 1..4) {
            val decision = c.evaluate(8_000L + i * 1_000, "1080p", 30, evidence())
            seen += decision?.plan?.targetKey
            if (decision?.plan != null) {
                c.markPending(profile("720p", 30), 8_500L + i * 1_000, decision.plan.attempt)
                c.recordAttempt(9_000L + i * 1_000)
            }
        }
        // Exactly three plans, then a refusal; attempts bounded at 3.
        val plans = seen.filterNotNull()
        assertEquals(3, plans.size)
        assertEquals(3, c.attemptsUsed())
        assertEquals(null, seen.last())
    }

    @Test
    fun rollbackKeepsThePriorKnownGood() {
        val c = EncoderRecoveryController("group", false)
        val initial = profile("1080p", 30)
        c.markKnownGood(initial)
        feedDegraded(c, 1_000, "1920x1080@30", 30, 3)
        val decision = c.evaluate(8_000, "1080p", 30, evidence())
        assertNotNull(decision?.plan)
        c.markPending(profile("720p", 30), 8_500, decision!!.plan!!.attempt)
        // Rollback: the replacement was not committed.
        c.recordAttempt(9_000)
        // known-good stays at the prior verified config; abstention is honest.
        assertEquals(initial, c.knownGoodProfile)
    }

    @Test
    fun unreadableEvidenceStillRefusesRatherThanInventing() {
        val c = EncoderRecoveryController("group", false)
        feedDegraded(c, 1_000, "1920x1080@30", 30, 3)
        val unreadable = DeviceEncoderEvidence(false, emptyList())
        val decision = c.evaluate(8_000, "1080p", 30, unreadable)
        // NEVER a plan on unreadable evidence; never a silent fit.
        assertNull(decision)
    }

    @Test
    fun sustainedEvidenceIsPurgedWhenGenerationChanges() {
        val c = EncoderRecoveryController("group", false)
        feedHealthy(c, 1_000, "1280x720@30", 30, 20, gen = 1)
        val before = c.ledger.runtimeMap()
        assertNotNull(before["1280x720@30"])
        // generation bump: the ledger invalidates all evidence; only the new
        // window survives.
        c.noteWindow(50_000, "1280x720@30", 30, 2_000, 60, 0, 0, 0, 0, 2)
        val w = c.ledger.snapshot()["1280x720@30"]!!
        assertEquals(2L, w.codecGeneration)
        assertEquals(2_000L, w.runtimeWindowMs)
    }
}
