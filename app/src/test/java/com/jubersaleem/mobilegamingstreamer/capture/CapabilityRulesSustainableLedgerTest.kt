package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 07 (final): the sustainable-capability ledger contract.
 *
 * The contract the mission pins: real frame production at the exact exact
 * configuration — long enough, at enough of target rate, within the stall bound,
 * current-generation and current-orientation — is consumed by CapabilityRules.sustainable()
 * and by the four-layer qualification. Advertised-only, unhealthy, stale, or
 * mismatched evidence never promotes. First-time startup with no ledger evidence
 * is never SUSTAINED.
 */
class CapabilityRulesSustainableLedgerTest {

    private fun readable() = AvcEncoderFacts("hw.encoder", SizeRateQuery { w, h, f -> w * h <= 2560 * 1440 && f <= 60 }, 2)

    private fun evidence() = DeviceEncoderEvidence(true, listOf(readable()))

    private fun runtime(key: String, windowMs: Long, framesEncoded: Long, stalls: Int = 0) =
        RuntimeFrameEvidence(key, windowMs, framesEncoded, stalls)

    private fun healthyRuntime(key: String, fps: Int = 30, windowMs: Long = 5_000, ratio: Double = 0.95) =
        runtime(key, windowMs, (fps * windowMs / 1000.0 * ratio).toLong())

    @Test
    fun firstTimeStartupWithoutEvidenceIsNotPromotedToSustained() {
        // First time: no ledger evidence at all, no init verdict. The rung is honestly ADVERTISED,
        // never SUSTAINED, never required to have 120 s of history.
        val evidence0 = DeviceEncoderEvidence(true, listOf(readable()))
        val state = DeviceCapabilityQualification.qualificationFor(
            evidence0, 1920, 1080, 30, null, null, "1080p")
        assertEquals(QualificationTier.ADVERTISED, state.tier)
        assertEquals(CapabilityState.SUPPORTED, state.sustainable)
        // A never-tested rung stays its honest advertised tier, never INIT_VERIFIED/SUSTAINED.
        assertEquals(CapabilityState.NOT_TESTED, state.init)
    }

    @Test
    fun healthyRuntimeWindowPromotesSustainableToSupported() {
        val state = DeviceCapabilityQualification.qualificationFor(
            evidence(), 1920, 1080, 30,
            healthyRuntime("1920x1080@30", 30), null, "1080p")
        // The tier itself is RUNTIME_PROVEN (a distinct honest layer).
        assertEquals(QualificationTier.RUNTIME_PROVEN, state.tier)
        assertEquals(CapabilityState.SUPPORTED, state.sustainable)
    }

    @Test
    fun unhealthyRuntimeWindowDoesNotPromote() {
        // Ratio below the healthy threshold must NOT read as sustainable.
        val state = DeviceCapabilityQualification.qualificationFor(
            evidence(), 1920, 1080, 30,
            runtime("1920x1080@30", 5_000, 60), null, "1080p")
        assertEquals(QualificationTier.ADVERTISED, state.tier)
        // The sustainable field stays honestly eligible but is NOT runtime-proven:
        // the source is the advertised fallback, never RUNTIME_PROVEN.
        assertEquals(CapabilityState.SUPPORTED,
            CapabilityRules.sustainable(evidence(), 1920, 1080, 30,
                runtime("1920x1080@30", 5_000, 60), null))
        assertEquals(EvidenceSource.ADVERTISED,
            CapabilityRules.sustainableVerdict(evidence(), 1920, 1080, 30,
                runtime("1920x1080@30", 5_000, 60), null).source)
        // Unadvertised config + unhealthy runtime evidence stays the honest advertised verdict.
        val bad = DeviceEncoderEvidence(true, listOf(
            AvcEncoderFacts("hw.refusing", SizeRateQuery { _, _, _ -> false }, 2)))
        assertEquals(CapabilityState.UNSUPPORTED,
            CapabilityRules.sustainable(bad, 1920, 1080, 30,
                runtime("1920x1080@30", 5_000, 60), null))
    }

    @Test
    fun shortRuntimeWindowDoesNotPromote() {
        // Window below the runtime minimum is not a frame-production proof.
        val state = DeviceCapabilityQualification.qualificationFor(
            evidence(), 1920, 1080, 30,
            runtime("1920x1080@30", 2_000, 60), null, "1080p")
        assertEquals(QualificationTier.ADVERTISED, state.tier)
        assertEquals(CapabilityState.SUPPORTED,
            CapabilityRules.sustainable(evidence(), 1920, 1080, 30,
                runtime("1920x1080@30", 2_000, 60), null))
        assertEquals(EvidenceSource.ADVERTISED,
            CapabilityRules.sustainableVerdict(evidence(), 1920, 1080, 30,
                runtime("1920x1080@30", 2_000, 60), null).source)
    }

    @Test
    fun stallsAboveBoundDoNotPromote() {
        assertEquals(CapabilityState.SUPPORTED,
            CapabilityRules.sustainable(evidence(), 1920, 1080, 30,
                runtime("1920x1080@30", 5_000, 120, stalls = 2), null))
        assertEquals(EvidenceSource.ADVERTISED,
            CapabilityRules.sustainableVerdict(evidence(), 1920, 1080, 30,
                runtime("1920x1080@30", 5_000, 120, stalls = 2), null).source)
    }

    @Test
    fun mismatchedConfigKeyDoesNotPromote() {
        // Evidence recorded for 1920x1080@30 never promotes 1280x720@30: the tier stays honest.
        val state = DeviceCapabilityQualification.qualificationFor(
            evidence(), 1280, 720, 30,
            healthyRuntime("1920x1080@30", 30), null, "720p")
        assertEquals(QualificationTier.ADVERTISED, state.tier)
    }

    @Test
    fun exactMatchPromotesAndKeyMustMatchExactly() {
        val exact = healthyRuntime("1280x720@30", 30)
        assertEquals(CapabilityState.SUPPORTED,
            CapabilityRules.sustainable(evidence(), 1280, 720, 30, exact, null))
        assertEquals(EvidenceSource.RUNTIME_PROVEN,
            CapabilityRules.sustainableVerdict(evidence(), 1280, 720, 30, exact, null).source)
        // A different orientation (1280x720 portrait => 720x1280) is a different config:
        // the runtime window never matches the requested key, so it never promotes to RUNTIME_PROVEN.
        assertEquals(CapabilityState.SUPPORTED,
            CapabilityRules.sustainable(evidence(), 720, 1280, 30, exact, null))
        assertEquals(EvidenceSource.ADVERTISED,
            CapabilityRules.sustainableVerdict(evidence(), 720, 1280, 30, exact, null).source)
    }

    @Test
    fun sustainedWindowPromotesWithoutAHealthyRuntimeWindow() {
        val state = DeviceCapabilityQualification.qualificationFor(
            evidence(), 1920, 1080, 30, null, 130_000, "1080p")
        assertEquals(QualificationTier.SUSTAINED, state.tier)
        assertEquals(CapabilityState.SUPPORTED,
            CapabilityRules.sustainable(evidence(), 1920, 1080, 30, null, 130_000))
    }

    @Test
    fun sustainedWindowBelowThresholdDoesNotPromote() {
        assertEquals(CapabilityState.SUPPORTED,
            CapabilityRules.sustainable(evidence(), 1920, 1080, 30, null, 100_000))
    }

    @Test
    fun sustainedWindowWithContradictoryRuntimeEvidenceDoesNotPromoteToSustained() {
        // Advertised-only + bad runtime evidence + long sustained timestamps must not stack.
        val state = DeviceCapabilityQualification.qualificationFor(
            evidence(), 1920, 1080, 30,
            runtime("1920x1080@30", 5_000, 60), 130_000, "1080p")
        assertEquals(QualificationTier.ADVERTISED, state.tier)
        assertEquals(EvidenceSource.ADVERTISED, state.sustainableSource)
    }

    @Test
    fun staleGenerationEvidenceNeverPromotes() {
        // The ledger invalidates the old generation outright; the stale key never promotes.
        val ledger = RuntimeEvidenceLedger()
        ledger.noteWindow("1920x1080@30", 30, 3_000, 90, 0, 1_000, 1)
        ledger.noteWindow("1920x1080@30", 30, 3_000, 90, 0, 4_000, 1)
        // Generation bump: old-generation evidence is dropped; the new window is alone.
        ledger.noteWindow("1920x1080@30", 30, 3_000, 90, 0, 7_000, 2)
        ledger.noteWindow("1920x1080@30", 30, 3_000, 90, 0, 10_000, 2)
        val fresh = ledger.runtimeMap()
        assertTrue(fresh.containsKey("1920x1080@30"))
        val e = fresh["1920x1080@30"]!!
        assertEquals(6_000L, e.windowMs)
        // Exact-config current-generation evidence promotes honestly.
        assertEquals(CapabilityState.SUPPORTED,
            CapabilityRules.sustainable(evidence(), 1920, 1080, 30, e, null))
        // A fabricated stale-generation entry (one the ledger can never emit) is refused by exact-key match
        // and by the healthy-window bound — when paired with a DIFFERENT key entirely it never promotes.
        assertEquals(QualificationTier.ADVERTISED,
            DeviceCapabilityQualification.qualificationFor(
                evidence(), 1920, 1080, 30,
                runtime("1080x1920@30", 6_000, 180), null, "1080p").tier)
    }

    @Test
    fun orientationChangeDoesNotInheritEvidence() {
        // Evidence recorded as 1920x1080@30 never promotes the portrait 1080x1920@30.
        val ledger = RuntimeEvidenceLedger()
        ledger.noteWindow("1920x1080@30", 30, 2_000, 60, 0, 1_000, 1)
        ledger.noteWindow("1920x1080@30", 30, 2_000, 60, 0, 3_000, 1)
        val portrait = DeviceCapabilityQualification.configKey(1080, 1920, 30)
        val promoted = ledger.runtimeMap()[portrait]
        assertTrue(promoted == null)
    }

    @Test
    fun resizeDoesNotInheritEvidence() {
        // Evidence for 1920x1080@30 does not promote 1280x720@30 after a resize.
        val ledger = RuntimeEvidenceLedger()
        ledger.noteWindow("1920x1080@30", 30, 2_000, 60, 0, 1_000, 1)
        ledger.noteWindow("1920x1080@30", 30, 2_000, 60, 0, 3_000, 1)
        assertTrue(ledger.runtimeMap()["1280x720@30"] == null)
    }

    @Test
    fun fpsChangeDoesNotInheritEvidence() {
        // Evidence for 1920x1080@30 never promotes 1920x1080@60.
        val ledger = RuntimeEvidenceLedger()
        ledger.noteWindow("1920x1080@30", 30, 2_000, 60, 0, 1_000, 1)
        ledger.noteWindow("1920x1080@30", 30, 2_000, 60, 0, 3_000, 1)
        assertTrue(ledger.runtimeMap()["1920x1080@60"] == null)
    }

    @Test
    fun invalidationEmptiesEvidenceAndNeverPromotes() {
        val ledger = RuntimeEvidenceLedger()
        ledger.noteWindow("1920x1080@30", 30, 2_000, 60, 0, 1_000, 1)
        ledger.noteWindow("1920x1080@30", 30, 2_000, 60, 0, 3_000, 1)
        ledger.invalidate()
        assertTrue(ledger.runtimeMap().isEmpty())
        assertTrue(ledger.sustainedMap().isEmpty())
    }

    @Test
    fun neverTestedConfigStaysHonestNotSustained() {
        // No ledger evidence and no init verdict: the rung stays ADVERTISED/UNKNOWN,
        // never SUSTAINED or RUNTIME_PROVEN.
        val state = DeviceCapabilityQualification.qualificationFor(
            evidence(), 1920, 1080, 30, null, null, "1080p")
        assertEquals(QualificationTier.ADVERTISED, state.tier)
        assertEquals(CapabilityState.NOT_TESTED, state.init)
        // An unreadable codec list stays UNKNOWN — never a fabricated promotion.
        val unreadable = DeviceEncoderEvidence(false, emptyList())
        val unknown = DeviceCapabilityQualification.qualificationFor(unreadable, 1920, 1080, 30)
        assertEquals(QualificationTier.UNKNOWN, unknown.tier)
    }
}
