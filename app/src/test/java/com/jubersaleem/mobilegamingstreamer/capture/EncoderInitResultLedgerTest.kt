package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EncoderInitResultLedgerTest {
    @Test
    fun concurrentSameConfigurationFailuresRemainUnknown() {
        val ledger = EncoderInitResultLedger()
        ledger.beginSession(7L)
        val first = ledger.beginAttempt(7L, 1920, 1080, 60)!!
        val second = ledger.beginAttempt(7L, 1920, 1080, 60)!!

        assertTrue(ledger.complete(first, CapabilityState.UNSUPPORTED))
        assertEquals(CapabilityState.UNKNOWN, ledger.snapshot()["1920x1080@60"])
        assertEquals(1, ledger.activeAttemptCount("1920x1080@60"))
        assertTrue(ledger.complete(second, CapabilityState.UNSUPPORTED))
        assertEquals(CapabilityState.UNKNOWN, ledger.snapshot()["1920x1080@60"])
    }

    @Test
    fun aConcurrentSuccessResolvesUnknownAndCannotBeDowngradedBySiblingFailure() {
        val ledger = EncoderInitResultLedger()
        ledger.beginSession(3L)
        val failed = ledger.beginAttempt(3L, 1280, 720, 30)!!
        val succeeded = ledger.beginAttempt(3L, 1280, 720, 30)!!

        assertTrue(ledger.complete(failed, CapabilityState.UNSUPPORTED))
        assertEquals(CapabilityState.UNKNOWN, ledger.snapshot()["1280x720@30"])
        assertTrue(ledger.complete(succeeded, CapabilityState.SUPPORTED))
        assertEquals(CapabilityState.SUPPORTED, ledger.snapshot()["1280x720@30"])

        val laterFailure = ledger.beginAttempt(3L, 1280, 720, 30)!!
        assertTrue(ledger.complete(laterFailure, CapabilityState.UNSUPPORTED))
        assertEquals(CapabilityState.SUPPORTED, ledger.snapshot()["1280x720@30"])
    }

    @Test
    fun explicitUnknownCompletesWithoutLeavingAnAttemptPending() {
        val ledger = EncoderInitResultLedger()
        ledger.beginSession(4L)
        val token = ledger.beginAttempt(4L, 1280, 720, 30)!!

        assertTrue(ledger.complete(token, CapabilityState.UNKNOWN))

        assertEquals(CapabilityState.UNKNOWN, ledger.snapshot()["1280x720@30"])
        assertEquals(0, ledger.activeAttemptCount("1280x720@30"))
        assertFalse(ledger.complete(token, CapabilityState.SUPPORTED))
    }

    @Test
    fun overlapAcrossDifferentConfigurationsDoesNotPoisonEitherResult() {
        val ledger = EncoderInitResultLedger()
        ledger.beginSession(10L)
        val landscape = ledger.beginAttempt(10L, 1920, 1080, 60)!!
        val portrait = ledger.beginAttempt(10L, 1080, 1920, 60)!!

        assertTrue(ledger.complete(landscape, CapabilityState.UNSUPPORTED))
        assertEquals(CapabilityState.UNSUPPORTED, ledger.snapshot()["1920x1080@60"])
        assertEquals(0, ledger.activeAttemptCount("1920x1080@60"))
        assertEquals(1, ledger.activeAttemptCount("1080x1920@60"))
        assertTrue(ledger.complete(portrait, CapabilityState.SUPPORTED))
        assertEquals(CapabilityState.SUPPORTED, ledger.snapshot()["1080x1920@60"])
    }

    @Test
    fun staleDuplicateAndUnissuedTokensAreRejected() {
        val ledger = EncoderInitResultLedger()
        ledger.beginSession(1L)
        val stale = ledger.beginAttempt(1L, 1280, 720, 30)!!
        ledger.beginSession(2L)
        assertFalse(ledger.complete(stale, CapabilityState.SUPPORTED))
        assertNull(ledger.beginAttempt(1L, 1920, 1080, 60))

        val current = ledger.beginAttempt(2L, 1280, 720, 30)!!
        val forged = EncoderInitResultLedger.AttemptToken(
            current.sessionId, current.sessionGeneration, current.attemptId, current.configKey
        )
        assertFalse(ledger.complete(forged, CapabilityState.SUPPORTED))
        assertTrue(ledger.complete(current, CapabilityState.SUPPORTED))
        assertFalse(ledger.complete(current, CapabilityState.UNSUPPORTED))
        assertEquals(CapabilityState.SUPPORTED, ledger.snapshot()["1280x720@30"])
    }

    @Test
    fun aNewSessionClearsOldEvidenceAndFencesPendingAttempts() {
        val ledger = EncoderInitResultLedger()
        ledger.beginSession(11L)
        val good = ledger.beginAttempt(11L, 1280, 720, 30)!!
        assertTrue(ledger.complete(good, CapabilityState.SUPPORTED))
        val late = ledger.beginAttempt(11L, 1920, 1080, 60)!!

        ledger.beginSession(12L)

        assertFalse(ledger.complete(late, CapabilityState.UNSUPPORTED))
        assertFalse(ledger.snapshot().containsKey("1280x720@30"))
        assertFalse(ledger.snapshot().containsKey("1920x1080@60"))
        assertNull(ledger.beginAttempt(11L, 1920, 1080, 60))
    }

    @Test
    fun retirementPreservesCompletedSnapshotButRejectsLateCompletion() {
        val ledger = EncoderInitResultLedger()
        ledger.beginSession(13L)
        val good = ledger.beginAttempt(13L, 1280, 720, 30)!!
        assertTrue(ledger.complete(good, CapabilityState.SUPPORTED))
        val late = ledger.beginAttempt(13L, 1920, 1080, 60)!!

        assertTrue(ledger.retireSession(13L))
        assertEquals(CapabilityState.SUPPORTED, ledger.snapshot()["1280x720@30"])
        assertFalse(ledger.complete(late, CapabilityState.UNSUPPORTED))
        assertNull(ledger.currentSessionId())
        assertFalse(ledger.retireSession(13L))
    }

    @Test
    fun reusingSessionIdCreatesANewFenceGeneration() {
        val ledger = EncoderInitResultLedger()
        ledger.beginSession(14L)
        val old = ledger.beginAttempt(14L, 1280, 720, 30)!!
        assertTrue(ledger.retireSession(14L))
        ledger.beginSession(14L)

        assertFalse(ledger.complete(old, CapabilityState.SUPPORTED))
        val current = ledger.beginAttempt(14L, 1280, 720, 30)!!
        assertTrue(ledger.complete(current, CapabilityState.UNSUPPORTED))
        assertEquals(CapabilityState.UNSUPPORTED, ledger.snapshot()["1280x720@30"])
    }

    @Test
    fun cancelDoesNotInventAnInitResult() {
        val ledger = EncoderInitResultLedger()
        ledger.beginSession(15L)
        val token = ledger.beginAttempt(15L, 1280, 720, 30)!!

        assertTrue(ledger.cancel(token))
        assertTrue(ledger.snapshot().isEmpty())
        assertFalse(ledger.cancel(token))
    }

    @Test
    fun ledgerIsBoundedAndDoesNotEvictPositiveEvidence() {
        val ledger = EncoderInitResultLedger(maxConfigurations = 2)
        ledger.beginSession(5L)
        val positive = ledger.beginAttempt(5L, 1280, 720, 30)!!
        assertTrue(ledger.complete(positive, CapabilityState.SUPPORTED))
        val negative = ledger.beginAttempt(5L, 1920, 1080, 60)!!
        assertTrue(ledger.complete(negative, CapabilityState.UNSUPPORTED))

        val newest = ledger.beginAttempt(5L, 2560, 1440, 30)
        assertNotNull(newest)
        assertTrue(ledger.complete(newest, CapabilityState.UNKNOWN))

        assertEquals(2, ledger.snapshot().size)
        assertEquals(CapabilityState.SUPPORTED, ledger.snapshot()["1280x720@30"])
        assertFalse(ledger.snapshot().containsKey("1920x1080@60"))
        assertEquals(CapabilityState.UNKNOWN, ledger.snapshot()["2560x1440@30"])
    }

    @Test
    fun concurrentPendingAttemptsAreBounded() {
        val ledger = EncoderInitResultLedger(maxConfigurations = 1)
        ledger.beginSession(16L)
        val attempts = (0 until EncoderInitResultLedger.MAX_PENDING_ATTEMPTS).map {
            ledger.beginAttempt(16L, 1280, 720, 30)!!
        }

        assertNull(ledger.beginAttempt(16L, 1280, 720, 30))
        assertEquals(EncoderInitResultLedger.MAX_PENDING_ATTEMPTS,
            ledger.activeAttemptCount("1280x720@30"))
        assertTrue(ledger.complete(attempts.first(), CapabilityState.SUPPORTED))
        assertNotNull(ledger.beginAttempt(16L, 1280, 720, 30))
        assertEquals(EncoderInitResultLedger.MAX_PENDING_ATTEMPTS,
            ledger.activeAttemptCount("1280x720@30"))
    }

    @Test
    fun aFullLedgerOfPositiveEvidenceStopsRecordingWithoutEviction() {
        val ledger = EncoderInitResultLedger(maxConfigurations = 1)
        ledger.beginSession(9L)
        val token = ledger.beginAttempt(9L, 1280, 720, 30)!!
        assertTrue(ledger.complete(token, CapabilityState.SUPPORTED))

        assertNull(ledger.beginAttempt(9L, 1920, 1080, 60))
        assertEquals(mapOf("1280x720@30" to CapabilityState.SUPPORTED), ledger.snapshot())
    }
}
