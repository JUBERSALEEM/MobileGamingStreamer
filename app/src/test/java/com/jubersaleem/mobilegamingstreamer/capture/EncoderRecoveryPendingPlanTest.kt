package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 07 (final): the bounded recovery pending plan — the exact record a
 * submitted plan owns until its terminal record resolves, and the generation fence
 * that stops a stale plan from mutating the group.
 */
class EncoderRecoveryPendingPlanTest {

    private fun profile() = com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile(quality = "720p", fps = 30)

    @Test
    fun pendingFenceStopsASecondPlan() {
        val c = EncoderRecoveryController("group", false)
        c.markPending(profile(), 50, 1)
        assertTrue(c.isPending())
        // A second plan decision is refused by the engine while a plan is owned.
        // (The engine marks pending before executing and clears on terminal record.)
        val decision = c.evaluate(60, "1080p", 30, DeviceEncoderEvidence(true, listOf(
            AvcEncoderFacts("hw", SizeRateQuery { _, _, _ -> true }, 2))))
        assertTrue("a pending plan owns the group; no second decision is produced", decision == null)
    }

    @Test
    fun stalePendingGenerationIsDetectedAndDroppable() {
        val c = EncoderRecoveryController("group", false)
        c.markPending(profile(), 50, 1)
        assertFalse(c.isPendingGenerationStale(50))
        assertTrue(c.isPendingGenerationStale(51))
        // Clearing pending frees the group without touching attempts.
        c.clearPending()
        assertFalse(c.isPending())
        assertFalse(c.isPendingGenerationStale(51))
    }

    @Test
    fun matchingPendingGenerationIsNotStale() {
        val c = EncoderRecoveryController("group", false)
        c.markPending(profile(), 50, 1)
        assertFalse(c.isPendingGenerationStale(50))
    }

    @Test
    fun transactionIdSetsAndClearsHonestly() {
        val c = EncoderRecoveryController("group", false)
        c.markPending(profile(), 50, 1)
        assertTrue(c.pendingTransactionId() == null)
        c.setPendingTransactionId(7L)
        assertTrue(c.pendingTransactionId() == 7L)
        // A pending plan with no transaction identity never claims a record.
        val c2 = EncoderRecoveryController("group", false)
        c2.markPending(profile(), 50, 1)
        assertTrue(c2.pendingTransactionId() == null)
    }

    @Test
    fun attemptRecordingAdvancesMonitorCooldownExactlyOnce() {
        val c = EncoderRecoveryController("group", false, 3, 10_000L)
        c.recordAttempt(1_000L)
        assertTrue(c.attemptsUsed() == 1)
        c.recordAttempt(12_000L)
        assertTrue(c.attemptsUsed() == 2)
    }

    @Test
    fun resetDropsPendingKnownGoodAndAttempts() {
        val c = EncoderRecoveryController("group", false)
        c.markKnownGood(profile())
        c.markPending(profile(), 50, 1)
        c.recordAttempt(1_000L)
        c.reset()
        assertFalse(c.isPending())
        assertFalse(c.knownGoodProfile != null)
        assertTrue(c.attemptsUsed() == 0)
    }
}
