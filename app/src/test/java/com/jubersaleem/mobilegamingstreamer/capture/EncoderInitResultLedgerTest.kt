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
    fun aNewSessionRetainsSameDeviceEvidenceButFencesPendingAttempts() {
        val ledger = EncoderInitResultLedger()
        ledger.beginSession(11L, "device-a")
        val good = ledger.beginAttempt(11L, 1280, 720, 30)!!
        assertTrue(ledger.complete(good, CapabilityState.SUPPORTED))
        val late = ledger.beginAttempt(11L, 1920, 1080, 60)!!

        ledger.beginSession(12L, "device-a")

        assertFalse(ledger.complete(late, CapabilityState.UNSUPPORTED))
        assertEquals(CapabilityState.SUPPORTED, ledger.snapshot()["1280x720@30"])
        assertFalse(ledger.snapshot().containsKey("1920x1080@60"))
        assertNull(ledger.beginAttempt(11L, 1920, 1080, 60))
    }

    @Test
    fun deviceOrCodecContextChangeInvalidatesResultsAndFencesTheCurrentGeneration() {
        val ledger = EncoderInitResultLedger()
        ledger.beginSession(18L, "device-a-codecs-1")
        val old = ledger.beginAttempt(18L, 1280, 720, 30)!!
        assertTrue(ledger.complete(old, CapabilityState.SUPPORTED))
        val pending = ledger.beginAttempt(18L, 1920, 1080, 60)!!

        ledger.beginSession(18L, "device-a-codecs-2")

        assertTrue(ledger.snapshot().isEmpty())
        assertFalse(ledger.complete(pending, CapabilityState.SUPPORTED))
        val current = ledger.beginAttempt(18L, 1280, 720, 30)!!
        assertTrue(ledger.complete(current, CapabilityState.UNSUPPORTED))
        assertEquals(CapabilityState.UNSUPPORTED, ledger.snapshot()["1280x720@30"])
    }

    @Test
    fun overlappingOwnersCannotRetireOrCompleteTheNewOwnersWork() {
        val ledger = EncoderInitResultLedger()
        ledger.beginSession(31L, "device-a")
        val firstOwnerAttempt = ledger.beginAttempt(31L, 1280, 720, 30)!!
        assertTrue(ledger.complete(firstOwnerAttempt, CapabilityState.SUPPORTED))
        val staleOwnerAttempt = ledger.beginAttempt(31L, 1920, 1080, 60)!!

        ledger.beginSession(32L, "device-a")
        val currentOwnerAttempt = ledger.beginAttempt(32L, 1920, 1080, 60)!!

        assertFalse(ledger.retireSession(31L))
        assertFalse(ledger.complete(staleOwnerAttempt, CapabilityState.UNSUPPORTED))
        assertEquals(1, ledger.activeAttemptCount("1920x1080@60"))
        assertTrue(ledger.complete(currentOwnerAttempt, CapabilityState.SUPPORTED))
        assertEquals(CapabilityState.SUPPORTED, ledger.snapshot()["1280x720@30"])
        assertEquals(CapabilityState.SUPPORTED, ledger.snapshot()["1920x1080@60"])
    }

    @Test
    fun exactFormatContextPreventsStaleEvidenceReuseWhenBitrateOrKeyframeIntervalChanges() {
        val ledger = EncoderInitResultLedger()
        val firstContext = EncoderInitConfigurationContext.forEncoder("vendor.avc.encoder", 6_000_000, 2)!!
        val changedContext = EncoderInitConfigurationContext.forEncoder("vendor.avc.encoder", 8_000_000, 2)!!
        val keyframeContext = EncoderInitConfigurationContext.forEncoder("vendor.avc.encoder", 6_000_000, 3)!!
        ledger.beginSession(33L, "device-a")
        val first = ledger.beginAttempt(33L, 1920, 1080, 30, firstContext)!!
        assertTrue(ledger.complete(first, CapabilityState.SUPPORTED))

        val originalKey = EncoderInitConfigurationContext.evidenceKey(
            1920, 1080, 30, "vendor.avc.encoder", 6_000_000, 2)!!
        val changedBitrateKey = EncoderInitConfigurationContext.evidenceKey(
            1920, 1080, 30, "vendor.avc.encoder", 8_000_000, 2)!!
        val changedKeyframeKey = EncoderInitConfigurationContext.evidenceKey(
            1920, 1080, 30, "vendor.avc.encoder", 6_000_000, 3)!!
        assertEquals(CapabilityState.SUPPORTED, ledger.snapshot()[originalKey])
        assertNull(ledger.snapshot()[changedBitrateKey])
        assertNull(ledger.snapshot()[changedKeyframeKey])

        val changed = ledger.beginAttempt(33L, 1920, 1080, 30, changedContext)!!
        assertTrue(ledger.complete(changed, CapabilityState.UNSUPPORTED))
        val keyframe = ledger.beginAttempt(33L, 1920, 1080, 30, keyframeContext)!!
        assertTrue(ledger.complete(keyframe, CapabilityState.UNKNOWN))
        assertEquals(3, ledger.snapshot().size)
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
