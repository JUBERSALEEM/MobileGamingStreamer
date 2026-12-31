package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 07: bounded runtime encoder health and recovery.
 * Every expectation is a concrete value from the model.
 */
class EncoderHealthMonitorTest {

    private fun supporting(): AvcEncoderFacts =
        AvcEncoderFacts("hw.encoder", SizeRateQuery { w, h, f -> w * h <= 2560 * 1440 && f <= 60 }, 2)

    private fun evidence(): DeviceEncoderEvidence =
        DeviceEncoderEvidence(true, listOf(supporting()), false, emptyList(), emptyMap())

    private fun healthy(nowMs: Long, fps: Int = 30, windowMs: Long = 2_000, frames: Long = 60) =
        EncoderHealthSample(nowMs, fps, windowMs, framesEncoded = frames)

    private fun bad(nowMs: Long, fps: Int = 30, windowMs: Long = 2_000, frames: Long = 20) =
        EncoderHealthSample(nowMs, fps, windowMs, framesEncoded = frames)

    private fun monitor(
        maxAttempts: Int = 3,
        minCooldownMs: Long = 10_000L,
        minConsecutiveBadWindows: Int = 3
    ) = EncoderHealthMonitor(maxAttempts, minCooldownMs, minConsecutiveBadWindows)

    @Test
    fun freshMonitorIsHealthy() {
        val m = monitor()
        assertEquals(HealthStatus.HEALTHY, m.status().status)
        assertEquals(0, m.status().consecutiveBadWindows)
    }

    @Test
    fun singleBadWindowIsDegradedNotStallAndNotEligible() {
        val m = monitor()
        val obs = m.observe(bad(1_000))
        assertEquals(HealthStatus.DEGRADED, obs.status)
        val decision = m.decideRecovery("1080p", 30, false, evidence(), nowMs = 2_000)
        assertNull(decision.plan)
        assertEquals(0, decision.attemptsUsed)
        assertTrue(decision.reason.contains("No recovery warranted"))
    }

    @Test
    fun threeConsecutiveBadWindowsAreStall() {
        val m = monitor()
        m.observe(bad(1_000))
        m.observe(bad(2_100))
        val obs = m.observe(bad(3_200))
        assertEquals(HealthStatus.STALL, obs.status)
        assertEquals(3, obs.consecutiveBadWindows)
    }

    @Test
    fun isolatedBadWindowIsNotCounted() {
        val m = monitor()
        m.observe(bad(1_000))
        val obs = m.observe(healthy(2_100))
        assertEquals(HealthStatus.HEALTHY, obs.status)
        assertEquals(0, obs.consecutiveBadWindows)
    }

    @Test
    fun isolatedBadWindowThenBadAgainStaysBelowStallThreshold() {
        val m = monitor()
        m.observe(bad(1_000))
        m.observe(healthy(2_100))
        val obs = m.observe(bad(3_200))
        assertEquals(HealthStatus.DEGRADED, obs.status)
        assertEquals(1, obs.consecutiveBadWindows)
    }

    @Test
    fun repeatedInitFailuresAreFatal() {
        val m = monitor()
        val obs = m.observe(EncoderHealthSample(1_000, 30, 2_000, framesEncoded = 0, initFailures = 2))
        assertEquals(HealthStatus.FATAL, obs.status)
    }

    @Test
    fun repeatedDrainErrorsAreFatal() {
        val m = monitor()
        val obs = m.observe(EncoderHealthSample(1_000, 30, 2_000, framesEncoded = 0, drainErrors = 2))
        assertEquals(HealthStatus.FATAL, obs.status)
    }

    @Test
    fun invalidSampleIsIgnored() {
        val m = monitor()
        val obs = m.observe(EncoderHealthSample(0, 0, 2_000, framesEncoded = 0))
        assertEquals(HealthStatus.HEALTHY, obs.status)
        assertTrue(obs.reason.contains("invalid"))
    }

    @Test
    fun nonMonotonicClockIsIgnored() {
        val m = monitor()
        m.observe(bad(2_100))
        val obs = m.observe(bad(1_000))
        assertEquals(HealthStatus.DEGRADED, obs.status)
        assertTrue(obs.reason.contains("non-monotonic"))
    }

    @Test
    fun degenerateWindowIsIgnored() {
        val m = monitor()
        val obs = m.observe(EncoderHealthSample(1_000, 30, 500, framesEncoded = 0))
        assertEquals(HealthStatus.HEALTHY, obs.status)
        assertTrue(obs.reason.contains("degenerate"))
    }

    @Test
    fun recoveryBudgetIsBounded() {
        val m = monitor(maxAttempts = 3, minCooldownMs = 500L)
        repeat(3) { i ->
            m.observe(bad(1_000L + i * 2_000L))
            m.observe(bad(1_100L + i * 2_000L))
            m.observe(bad(1_200L + i * 2_000L))
            val decision = m.decideRecovery("1080p", 30, false, evidence(), nowMs = 1_500L + i * 2_000L)
            assertNotNull("attempt $i must plan", decision.plan)
            m.recordRecoveryAttempt(nowMs = 2_000L + i * 2_000L)
        }
        val obs = m.observe(bad(9_000))
        assertEquals(HealthStatus.STALL, obs.status)
        val finalDecision = m.decideRecovery("1080p", 30, false, evidence(), nowMs = 20_000)
        assertNull(finalDecision.plan)
        assertEquals(3, finalDecision.attemptsUsed)
        assertTrue(finalDecision.reason.contains("budget exhausted"))
    }

    @Test
    fun recoveryCooldownIsEnforced() {
        val m = monitor(minCooldownMs = 10_000)
        m.observe(bad(1_000)); m.observe(bad(2_100)); m.observe(bad(3_200))
        val first = m.decideRecovery("1080p", 30, false, evidence(), nowMs = 4_000)
        assertNotNull(first.plan)
        m.recordRecoveryAttempt(nowMs = 4_000)
        val early = m.decideRecovery("1080p", 30, false, evidence(), nowMs = 9_000)
        assertNull(early.plan)
        assertTrue(early.reason.contains("cooldown"))
        val later = m.decideRecovery("1080p", 30, false, evidence(), nowMs = 15_000)
        assertNotNull(later.plan)
        assertEquals(2, later.plan!!.attempt)
    }

    @Test
    fun decideRecoveryDoesNotConsumeBudget() {
        val m = monitor()
        m.observe(bad(1_000)); m.observe(bad(2_100)); m.observe(bad(3_200))
        m.decideRecovery("1080p", 30, false, evidence(), nowMs = 4_000)
        assertEquals(0, m.attemptsUsed())
    }

    @Test
    fun resetRestoresBudgetAndStatus() {
        val m = monitor(maxAttempts = 1)
        m.observe(bad(1_000)); m.observe(bad(2_100)); m.observe(bad(3_200))
        m.recordRecoveryAttempt(nowMs = 4_000)
        assertEquals(1, m.attemptsUsed())
        val exhausted = m.decideRecovery("1080p", 30, false, evidence(), nowMs = 20_000)
        assertNull(exhausted.plan)
        m.reset()
        val fresh = m.decideRecovery("1080p", 30, false, evidence(), nowMs = 20_100)
        assertNull(fresh.plan) // reset re-initializes status; recovery requires a failing state
        assertEquals(0, m.attemptsUsed())
        m.observe(bad(20_200)); m.observe(bad(20_300)); m.observe(bad(20_400))
        val again = m.decideRecovery("1080p", 30, false, evidence(), nowMs = 20_500)
        assertNotNull(again.plan)
        assertEquals(1, again.plan!!.attempt)
    }

    @Test
    fun planTargetsKnownSafeAlternativeAndHonestlyLabels() {
        val m = monitor()
        m.observe(bad(1_000)); m.observe(bad(2_100)); m.observe(bad(3_200))
        val decision = m.decideRecovery("1080p", 30, false, evidence(), nowMs = 4_000)
        assertNotNull(decision.plan)
        assertEquals("720p", decision.plan!!.targetQuality) // 1080p30 was excluded by failure policy; 720p30/60 are advertised
        assertEquals("1", decision.plan.attempt.toString())
        assertTrue(decision.plan.verificationHint.contains("Commit only after"))
        assertTrue(decision.plan.rollbackHint.contains("last known-good"))
    }

    @Test
    fun planExcludesFailedConfigItselfAndAnyInitFailedRung() {
        val m = monitor()
        m.observe(bad(1_000)); m.observe(bad(2_100)); m.observe(bad(3_200))
        // 1280x720@30 cannot be added to candidates because it equals the failed config.
        val decision = m.decideRecovery("720p", 30, false, evidence(), nowMs = 4_000)
        assertNull(decision.plan)
        assertTrue(decision.reason.contains("No known-safe alternative"))
    }

    @Test
    fun attemptsRemainingDecreasesHonestly() {
        val m = monitor(maxAttempts = 3)
        m.observe(bad(1_000)); m.observe(bad(2_100)); m.observe(bad(3_200))
        val d1 = m.decideRecovery("1080p", 30, false, evidence(), nowMs = 4_000)
        assertNotNull(d1.plan)
        assertEquals(2, d1.plan!!.attemptsRemaining)
        m.recordRecoveryAttempt(nowMs = 4_000)
        val d2 = m.decideRecovery("1080p", 30, false, evidence(), nowMs = 30_000)
        assertNotNull(d2.plan)
        assertEquals(1, d2.plan!!.attemptsRemaining)
        assertEquals(2, d2.plan.attempt)
    }

    @Test
    fun cooldownResetsAfterRecordOnlyWhenCooldownElapsed() {
        val m = monitor(minCooldownMs = 5_000)
        m.observe(bad(1_000)); m.observe(bad(2_100)); m.observe(bad(3_200))
        m.recordRecoveryAttempt(nowMs = 4_000)
        val early = m.decideRecovery("1080p", 30, false, evidence(), nowMs = 6_000)
        assertNull(early.plan)
        val ok = m.decideRecovery("1080p", 30, false, evidence(), nowMs = 9_500)
        assertNotNull(ok.plan)
    }
}
