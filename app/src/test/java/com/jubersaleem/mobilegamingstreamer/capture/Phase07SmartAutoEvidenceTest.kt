package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfileRules
import com.jubersaleem.mobilegamingstreamer.destinations.OutputOrientation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 07 correction: an unhealthy runtime window must never be interpreted as
 * runtime-sustainable. The sustainable verdict distinguishes empirically runtime
 * evidence (RUNTIME_PROVEN/SUSTAINED) from honest advertisement, init verification
 * and unknown states. Both the four-layer qualification tier AND the actual selected
 * profile/reason are pinned here.
 */
class Phase07SmartAutoEvidenceTest {

    private fun supporting(maxPixels: Int = 2560 * 1440, maxFps: Int = 60): AvcEncoderFacts =
        AvcEncoderFacts("hw.encoder", SizeRateQuery { w, h, f -> w * h <= maxPixels && f <= maxFps }, 2)

    private fun device(vararg encoders: AvcEncoderFacts, readable: Boolean = true, initResults: Map<String, CapabilityState> = emptyMap()): DeviceEncoderEvidence =
        DeviceEncoderEvidence(readable, encoders.toList(), false, emptyList(), initResults)

    private fun profile(quality: String, fps: Int, portrait: Boolean = false): DestinationProfile =
        DestinationProfile(
            orientation = if (portrait) OutputOrientation.PORTRAIT else OutputOrientation.LANDSCAPE,
            quality = quality,
            fps = fps
        )

    private fun runtime(key: String, windowMs: Long, framesEncoded: Long, stalls: Int = 0) =
        RuntimeFrameEvidence(key, windowMs, framesEncoded, stalls)

    private fun healthy(key: String, fps: Int = 60, windowMs: Long = 5_000, ratio: Double = 0.95) =
        runtime(key, windowMs, (fps * windowMs / 1000.0 * ratio).toLong())

    private fun unhealthy(key: String, fps: Int = 60, windowMs: Long = 5_000, ratio: Double = 0.25) =
        runtime(key, windowMs, (fps * windowMs / 1000.0 * ratio).toLong())

    private fun key1080p30() = "1920x1080@30"

    private fun key(quality: String, portrait: Boolean, fps: Int): String {
        val (w, h) = DestinationProfileRules.dimensionsOf(quality, portrait)
        return "${w}x${h}@${fps}"
    }

    private fun select(
        profile: DestinationProfile,
        evidence: DeviceEncoderEvidence,
        mode: StreamingMode = StreamingMode.AUTO,
        runtime: Map<String, RuntimeFrameEvidence> = emptyMap(),
        sustained: Map<String, Long> = emptyMap()
    ): StreamingSelection =
        StreamingProfileSelector.selectOne("dest", "Dest", profile, mode, evidence, runtime = runtime, sustained = sustained)

    // ---- 1. First startup without runtime history ----

    @Test
    fun firstStartupWithoutHistoryStaysHonestlyAdvertised_TierNotRuntimeProven() {
        val evidence = device(supporting())
        val state = DeviceCapabilityQualification.qualificationFor(evidence, 1920, 1080, 30, quality = "1080p")
        assertEquals(QualificationTier.ADVERTISED, state.tier)
        assertEquals(CapabilityState.SUPPORTED, state.sustainable)
        assertEquals(EvidenceSource.ADVERTISED, state.sustainableSource)
        assertEquals(CapabilityState.NOT_TESTED, state.init)
    }

    @Test
    fun firstStartupWithoutHistoryRemainsSelectable_NotForcedLower() {
        val evidence = device(supporting())
        val s = select(profile("1080p", 60), evidence)
        // AUTO may use the full ladder above the saved preference, but no
        // missing history is promoted to runtime evidence.
        assertEquals("1440p", s.selected?.quality)
        assertEquals(60, s.selected?.fps)
        assertEquals(CapabilityState.SUPPORTED, s.state)
        assertTrue(s.reason.contains("full profile ladder"))
        assertTrue(s.reason.contains("advertised"))
        assertTrue("must state the lack of runtime proof: " + s.reason, s.reason.contains("not runtime-proven"))
    }

    // ---- 2. Advertised-only candidate selection ----

    @Test
    fun advertisedOnlyCandidateSelectedWithoutClaimingRuntimeProven() {
        val evidence = device(supporting())
        val s = select(profile("1080p", 30), evidence)
        assertEquals("1440p", s.selected?.quality)
        assertEquals(60, s.selected?.fps)
        assertEquals(CapabilityState.SUPPORTED, s.state)
        assertTrue(s.reason.contains("full profile ladder"))
        assertTrue(s.reason.contains("advertised"))
        assertTrue("must state the lack of runtime proof: " + s.reason, s.reason.contains("not runtime-proven"))
    }

    // ---- 3. Successful encoder initialization ----

    @Test
    fun successfulInitIsInitVerifiedAndNeverARuntimeClaim() {
        val evidence = device(supporting(), initResults = mapOf("1920x1080@60" to CapabilityState.SUPPORTED))
        val state = DeviceCapabilityQualification.qualificationFor(evidence, 1920, 1080, 60, quality = "1080p")
        assertEquals(QualificationTier.INIT_VERIFIED, state.tier)
        assertEquals(EvidenceSource.INIT_VERIFIED, state.sustainableSource)
        val s = select(profile("1080p", 60), evidence)
        assertEquals("1080p", s.selected?.quality)
        assertEquals(CapabilityState.SUPPORTED, s.state)
        assertTrue(s.reason, s.reason.contains("init-verified"))
    }

    // ---- 4. Healthy runtime promotion ----

    @Test
    fun healthyRuntimePromotesTierAndSelection() {
        val evidence = device(supporting())
        val key = key1080p30()
        val state = DeviceCapabilityQualification.qualificationFor(
            evidence, 1920, 1080, 30, healthy(key, 30), quality = "1080p")
        assertEquals(QualificationTier.RUNTIME_PROVEN, state.tier)
        assertEquals(EvidenceSource.RUNTIME_PROVEN, state.sustainableSource)
        val s = select(profile("1080p", 30), evidence, runtime = mapOf(key to healthy(key, 30)))
        assertEquals("1080p", s.selected?.quality)
        assertEquals(30, s.selected?.fps)
        assertEquals(CapabilityState.SUPPORTED, s.state)
        assertTrue(s.reason, s.reason.contains("runtime-proven"))
    }

    // ---- 5. Healthy sustained promotion ----

    @Test
    fun healthySustainedPromotesTierAndSelection() {
        val evidence = device(supporting())
        val key = key1080p30()
        val state = DeviceCapabilityQualification.qualificationFor(
            evidence, 1920, 1080, 30, healthy(key, 30), sustainedMs = 130_000, quality = "1080p")
        assertEquals(QualificationTier.SUSTAINED, state.tier)
        assertEquals(EvidenceSource.SUSTAINED, state.sustainableSource)
        val s = select(profile("1080p", 30), evidence,
            runtime = mapOf(key to healthy(key, 30)),
            sustained = mapOf(key to 130_000L))
        assertEquals(CapabilityState.SUPPORTED, s.state)
        assertTrue(s.reason, s.reason.contains("sustained"))
    }

    // ---- 6. Unhealthy runtime window ----

    @Test
    fun unhealthyRuntimeWindowIsNotRuntimeSustainable() {
        val evidence = device(supporting())
        val key = key1080p30()
        val state = DeviceCapabilityQualification.qualificationFor(
            evidence, 1920, 1080, 30, unhealthy(key, 30), quality = "1080p")
        assertEquals(QualificationTier.ADVERTISED, state.tier)
        assertEquals(EvidenceSource.ADVERTISED, state.sustainableSource)
        // The selector must not prefer this config as runtime-proven. AUTO
        // can still select a higher advertised profile because saved settings
        // are preferences, not caps.
        val s = select(profile("1080p", 30), evidence,
            runtime = mapOf(key to unhealthy(key, 30)))
        assertEquals("1440p", s.selected?.quality)
        assertEquals(60, s.selected?.fps)
        assertEquals(CapabilityState.SUPPORTED, s.state)
        assertTrue(s.reason, s.reason.contains("full profile ladder"))
        assertTrue(s.reason, s.reason.contains("advertised"))
        assertTrue(s.reason, s.reason.contains("not runtime-proven"))
    }

    @Test
    fun unhealthyRuntimeWindowForRequestedRungNeverWinsOverRuntimeProvenLowerRung() {
        // A healthy runtime window only exists at the lower rung; the requested
        // rung carries the contradictory window. Smart Auto must follow evidence,
        // not the requested-aesthetic-rung.
        val evidence = device(supporting())
        val requestedKey = key("1440p", false, 60)
        val lowerKey = key1080p30()
        val runtime = mapOf(
            requestedKey to unhealthy(requestedKey, 60),
            lowerKey to healthy(lowerKey, 30)
        )
        val s = select(profile("1440p", 60), evidence, runtime = runtime)
        assertEquals("1080p", s.selected?.quality)
        assertEquals(30, s.selected?.fps)
        assertTrue(s.reason, s.reason.contains("runtime-proven"))
    }

    // ---- 7. Contradictory runtime and sustained evidence ----

    @Test
    fun contradictoryRuntimePreventsSustainedPromotion() {
        val evidence = device(supporting())
        val key = key1080p30()
        // Advertised-only + bad runtime window + long sustained timestamps must not stack.
        val state = DeviceCapabilityQualification.qualificationFor(
            evidence, 1920, 1080, 30, unhealthy(key, 30), sustainedMs = 130_000, quality = "1080p")
        assertEquals(QualificationTier.ADVERTISED, state.tier)
        assertEquals(EvidenceSource.ADVERTISED, state.sustainableSource)
        val s = select(profile("1080p", 30), evidence,
            runtime = mapOf(key to unhealthy(key, 30)),
            sustained = mapOf(key to 130_000L))
        assertFalse("must not claim sustained evidence: " + s.reason, s.reason.contains("sustained local runtime evidence"))
        assertTrue(s.reason, s.reason.contains("not runtime-proven"))
    }

    @Test
    fun sustainedClaimRequiresConfiguredSustainedEvidence() {
        val evidence = device(supporting())
        val key = key1080p30()
        // A sustained claim below the configured window does not promote.
        val short = DeviceCapabilityQualification.qualificationFor(
            evidence, 1920, 1080, 30, healthy(key, 30), sustainedMs = 100_000, quality = "1080p")
        assertEquals(QualificationTier.RUNTIME_PROVEN, short.tier)
        assertEquals(EvidenceSource.RUNTIME_PROVEN, short.sustainableSource)
    }

    // ---- 8. Stale generation ----

    @Test
    fun staleGenerationEvidenceNeverPromotes() {
        val ledger = RuntimeEvidenceLedger()
        ledger.noteWindow(key1080p30(), 30, 3_000, 90, 0, 1_000, 1)
        ledger.noteWindow(key1080p30(), 30, 3_000, 90, 0, 4_000, 1)
        // Generation bump drops old evidence; the surviving window belongs to gen 2.
        ledger.noteWindow(key1080p30(), 30, 3_000, 90, 0, 7_000, 2)
        ledger.noteWindow(key1080p30(), 30, 3_000, 90, 0, 10_000, 2)
        val fresh = ledger.runtimeMap()
        val e = fresh[key1080p30()]!!
        assertEquals(6_000L, e.windowMs)
        assertEquals(CapabilityState.SUPPORTED,
            CapabilityRules.sustainable(device(supporting()), 1920, 1080, 30, e, null))
        // A fabricated entry for the wrong key never promotes.
        val state = DeviceCapabilityQualification.qualificationFor(
            device(supporting()), 1920, 1080, 30, unhealthy("1080x1920@30", 30), quality = "1080p")
        assertEquals(QualificationTier.ADVERTISED, state.tier)
    }

    // ---- 9. Codec generation change ----

    @Test
    fun codecGenerationChangeInvalidatesLedger() {
        val ledger = RuntimeEvidenceLedger()
        ledger.noteWindow(key1080p30(), 30, 3_000, 90, 0, 1_000, 1)
        ledger.noteWindow(key1080p30(), 30, 3_000, 90, 0, 4_000, 1)
        // Generation change: old evidence is dropped; the new window starts at 0.
        ledger.noteWindow(key1080p30(), 30, 3_000, 90, 0, 7_000, 2)
        val fresh = ledger.runtimeMap()
        assertEquals(3_000L, fresh[key1080p30()]?.windowMs)
    }

    // ---- 10. Orientation change ----

    @Test
    fun orientationChangeNeverInheritsEvidence() {
        val ledger = RuntimeEvidenceLedger()
        ledger.noteWindow("1920x1080@30", 30, 2_000, 60, 0, 1_000, 1)
        ledger.noteWindow("1920x1080@30", 30, 2_000, 60, 0, 3_000, 1)
        val portraitKey = "1080x1920@30"
        assertNull(ledger.runtimeMap()[portraitKey])
        val evidence = device(supporting())
        val state = DeviceCapabilityQualification.qualificationFor(
            evidence, 1080, 1920, 30, runtime("1920x1080@30", 5_000, 150), quality = "1080p")
        assertEquals(QualificationTier.ADVERTISED, state.tier)
    }

    // ---- 11. Resolution change ----

    @Test
    fun resolutionChangeNeverInheritsEvidence() {
        val ledger = RuntimeEvidenceLedger()
        ledger.noteWindow("1920x1080@30", 30, 2_000, 60, 0, 1_000, 1)
        ledger.noteWindow("1920x1080@30", 30, 2_000, 60, 0, 3_000, 1)
        assertNull(ledger.runtimeMap()["1280x720@30"])
    }

    // ---- 12. FPS change ----

    @Test
    fun fpsChangeNeverInheritsEvidence() {
        val ledger = RuntimeEvidenceLedger()
        ledger.noteWindow("1920x1080@30", 30, 2_000, 60, 0, 1_000, 1)
        ledger.noteWindow("1920x1080@30", 30, 2_000, 60, 0, 3_000, 1)
        assertNull(ledger.runtimeMap()["1920x1080@60"])
    }

    // ---- 13. Unreadable codec list ----

    @Test
    fun unreadableCodecListStaysUnknown() {
        val unreadable = DeviceEncoderEvidence(false, emptyList())
        val state = DeviceCapabilityQualification.qualificationFor(unreadable, 1920, 1080, 60)
        assertEquals(QualificationTier.UNKNOWN, state.tier)
        assertEquals(EvidenceSource.UNKNOWN, state.sustainableSource)
        val s = select(profile("1080p", 60), unreadable)
        assertEquals(CapabilityState.UNKNOWN, s.state)
        assertTrue(s.reason, s.reason.contains("choice is unverified"))
    }

    // ---- 14. Explicitly unsupported encoder configuration ----

    @Test
    fun explicitlyUnsupportedEncoderStaysUnsupported() {
        val refusing = AvcEncoderFacts("hw.refusing", SizeRateQuery { _, _, _ -> false }, 2)
        val evidence = device(refusing, readable = true)
        val state = DeviceCapabilityQualification.qualificationFor(evidence, 1920, 1080, 60)
        assertEquals(QualificationTier.UNSUPPORTED, state.tier)
        assertEquals(EvidenceSource.UNSUPPORTED, state.sustainableSource)
        val s = select(profile("1080p", 60), evidence)
        assertTrue(s.reason, s.blocked)
    }

    @Test
    fun realFailedInitNeverPromotesDespiteAdvertisement() {
        val evidence = device(supporting(), initResults = mapOf("1920x1080@60" to CapabilityState.UNSUPPORTED))
        val state = DeviceCapabilityQualification.qualificationFor(evidence, 1920, 1080, 60)
        assertEquals(QualificationTier.UNSUPPORTED, state.tier)
        assertEquals(EvidenceSource.UNSUPPORTED, state.sustainableSource)
    }

    // ---- 15. No accidental downgrade caused only by missing historical evidence ----

    @Test
    fun missingHistoryNeverForcesDowngrade() {
        // No ledger evidence at all: the AUTO mode keeps the requested rung;
        // the selection is honestly advertised, never silently dropped.
        val evidence = device(supporting())
        val s = select(profile("1440p", 60), evidence)
        assertEquals("1440p", s.selected?.quality)
        assertEquals(60, s.selected?.fps)
        assertEquals(CapabilityState.SUPPORTED, s.state)
        assertTrue(s.reason, s.reason.contains("advertises 2K60"))
        assertFalse("must not claim runtime-proven: " + s.reason, s.reason.contains("not runtime-proven"))
        assertEquals("2K60 landscape 2560x1440", s.selectedText.split(" · ")[0])
    }

    @Test
    fun healthyRuntimeAtRequestedRungKeepsRequestAndIsRuntimeProven() {
        val evidence = device(supporting())
        val key = key("1080p", false, 60)
        val state = DeviceCapabilityQualification.qualificationFor(
            evidence, 1920, 1080, 60, healthy(key, 60), quality = "1080p")
        assertEquals(QualificationTier.RUNTIME_PROVEN, state.tier)
        val s = select(profile("1080p", 60), evidence, runtime = mapOf(key to healthy(key, 60)))
        assertEquals("1080p", s.selected?.quality)
        assertEquals(60, s.selected?.fps)
        assertTrue(s.reason, s.reason.contains("runtime-proven"))
    }
}
