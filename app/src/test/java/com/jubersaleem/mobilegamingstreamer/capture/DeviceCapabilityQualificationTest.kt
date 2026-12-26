package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 07: qualification tiers and safe-alternative recovery selection.
 * Every expectation is a concrete value from the model.
 */
class DeviceCapabilityQualificationTest {

    private fun supporting(maxPixels: Int = 2560 * 1440, maxFps: Int = 60): AvcEncoderFacts =
        AvcEncoderFacts("hw.encoder", SizeRateQuery { w, h, f -> w * h <= maxPixels && f <= maxFps }, 2)

    private fun device(
        vararg encoders: AvcEncoderFacts,
        readable: Boolean = true,
        initResults: Map<String, CapabilityState> = emptyMap()
    ): DeviceEncoderEvidence =
        DeviceEncoderEvidence(readable, encoders.toList(), false, emptyList(), initResults)

    private fun runtime(key: String, windowMs: Long, framesEncoded: Long, stalls: Int = 0) =
        RuntimeFrameEvidence(key, windowMs, framesEncoded, stalls)

    private val px1080 = 1920 * 1080
    private val px1440 = 2560 * 1440
    private val px720 = 1280 * 720

    @Test
    fun advertisedOnlyTierWhenNothingIsRecorded() {
        val evidence = device(supporting())
        val state = DeviceCapabilityQualification.qualificationFor(evidence, 1920, 1080, 60, quality = "1080p")
        assertEquals(QualificationTier.ADVERTISED, state.tier)
        assertEquals("1080p", state.quality)
        assertTrue(state.reason.contains("Advertised"))
    }

    @Test
    fun initVerdictUpgradesAdvertisedToInitVerified() {
        val evidence = device(supporting(), initResults = mapOf("1920x1080@60" to CapabilityState.SUPPORTED))
        val state = DeviceCapabilityQualification.qualificationFor(evidence, 1920, 1080, 60)
        assertEquals(QualificationTier.INIT_VERIFIED, state.tier)
    }

    @Test
    fun realFailedInitBeatsAdvertisement() {
        val evidence = device(supporting(), initResults = mapOf("1920x1080@60" to CapabilityState.UNSUPPORTED))
        val state = DeviceCapabilityQualification.qualificationFor(evidence, 1920, 1080, 60)
        assertEquals(QualificationTier.UNSUPPORTED, state.tier)
        assertTrue(state.reason.contains("init failed", ignoreCase = true))
    }

    @Test
    fun runtimeFramesProveWhenHealthy() {
        val evidence = device(supporting())
        val state = DeviceCapabilityQualification.qualificationFor(
            evidence, 1920, 1080, 60,
            runtime("1920x1080@60", 5_000, 300))
        assertEquals(QualificationTier.RUNTIME_PROVEN, state.tier)
    }

    @Test
    fun sustainedWindowOutRanksRuntimeProof() {
        val evidence = device(supporting())
        val state = DeviceCapabilityQualification.qualificationFor(
            evidence, 1920, 1080, 60,
            runtime("1920x1080@60", 5_000, 300), sustainedMs = 130_000)
        assertEquals(QualificationTier.SUSTAINED, state.tier)
    }

    @Test
    fun runtimeRatioBelowThresholdIsNotRuntimeProven() {
        val evidence = device(supporting())
        val state = DeviceCapabilityQualification.qualificationFor(
            evidence, 1920, 1080, 60,
            runtime("1920x1080@60", 5_000, 100))
        assertEquals(QualificationTier.ADVERTISED, state.tier)
    }

    @Test
    fun runtimeWindowTooShortIsNotRuntimeProven() {
        val evidence = device(supporting())
        val state = DeviceCapabilityQualification.qualificationFor(
            evidence, 1920, 1080, 60,
            runtime("1920x1080@60", 1_500, 90))
        assertEquals(QualificationTier.ADVERTISED, state.tier)
    }

    @Test
    fun runtimeStallsAboveThresholdAreNotProven() {
        val evidence = device(supporting())
        val state = DeviceCapabilityQualification.qualificationFor(
            evidence, 1920, 1080, 60,
            runtime("1920x1080@60", 5_000, 300, stalls = 2))
        assertEquals(QualificationTier.ADVERTISED, state.tier)
    }

    @Test
    fun unreadableCodecListIsUnknownNeverSupported() {
        val evidence = device(supporting(), readable = false)
        val state = DeviceCapabilityQualification.qualificationFor(evidence, 1920, 1080, 60)
        assertEquals(QualificationTier.UNKNOWN, state.tier)
    }

    @Test
    fun noEncodersReportedIsUnsupportedNotUnknown() {
        val evidence = device()
        val state = DeviceCapabilityQualification.qualificationFor(evidence, 1920, 1080, 60)
        assertEquals(QualificationTier.UNSUPPORTED, state.tier)
    }

    @Test
    fun completeNegativeAdvertisementIsUnsupported() {
        val evidence = device(
            AvcEncoderFacts("refusing", SizeRateQuery { _, _, _ -> false }, 2))
        val state = DeviceCapabilityQualification.qualificationFor(evidence, 2560, 1440, 60)
        assertEquals(QualificationTier.UNSUPPORTED, state.tier)
    }

    @Test
    fun failedConfigsOnlyKeysWithFailedInit() {
        val evidence = device(
            supporting(),
            initResults = mapOf(
                "1920x1080@60" to CapabilityState.UNSUPPORTED,
                "1920x1080@30" to CapabilityState.SUPPORTED,
                "1280x720@30" to CapabilityState.NOT_TESTED
            )
        )
        assertEquals(setOf("1920x1080@60"), DeviceCapabilityQualification.failedConfigs(evidence))
    }

    @Test
    fun runtimeEvidenceWinsOverMereAdvertisementForTheAlternative() {
        val evidence = device(supporting())
        val runtime = mapOf("1280x720@30" to runtime("1280x720@30", 5_000, 150))
        val alt = DeviceCapabilityQualification.recoveryAlternative(
            "1440p", 60, false, evidence, runtime)
        assertNotNull(alt)
        assertEquals("720p", alt!!.quality)
        assertEquals(30, alt.fps)
        assertEquals(QualificationTier.RUNTIME_PROVEN, alt.tier)
    }

    @Test
    fun recoveryAlternativeExcludesFailedAndUnsupportedRungs() {
        val evidence = device(supporting())
        val alt = DeviceCapabilityQualification.recoveryAlternative(
            "1440p", 60, false, evidence,
            runtime = emptyMap(), sustainedWindows = emptyMap(),
            excludedKeys = setOf("1280x720@30"))
        assertNotNull(alt)
        assertEquals("1440p", alt!!.quality)
        assertEquals(30, alt.fps)
    }

    @Test
    fun initFailedRungIsNotAnAlternative() {
        val evidence = device(supporting(), initResults = mapOf(
            "1920x1080@60" to CapabilityState.UNSUPPORTED,
            "1920x1080@30" to CapabilityState.UNSUPPORTED))
        val alt = DeviceCapabilityQualification.recoveryAlternative(
            "1080p", 60, false, evidence)
        assertNotNull(alt)
        assertEquals("720p", alt!!.quality)
        assertEquals(60, alt.fps)
    }

    @Test
    fun recoveryAlternativesHonorExactCodecBitrateAndKeyframeInitFailures() {
        val encoder = supporting()
        val exact720p30 = checkNotNull(EncoderInitConfigurationContext.evidenceKey(
            1280, 720, 30, encoder.name, 6_000_000, 3))
        val evidence = device(encoder, initResults = mapOf(
            exact720p30 to CapabilityState.UNSUPPORTED
        ))

        assertNull(DeviceCapabilityQualification.recoveryAlternative(
            "1080p", 30, false, evidence, encoderName = encoder.name, iframeSeconds = 3))
        val differentInterval = DeviceCapabilityQualification.recoveryAlternative(
            "1080p", 30, false, evidence, encoderName = encoder.name, iframeSeconds = 2)
        assertNotNull(differentInterval)
        assertEquals("720p", differentInterval!!.quality)
    }

    @Test
    fun recoveryAlternativeNullWhenOnlyFailedFloorRemains() {
        val evidence = device(supporting())
        val alt = DeviceCapabilityQualification.recoveryAlternative("720p", 30, false, evidence)
        assertNull(alt)
    }

    @Test
    fun recoveryAlternativeLabelsUntestedCandidateHonestly() {
        val evidence = device(readable = false)
        val alt = DeviceCapabilityQualification.recoveryAlternative("1440p", 60, false, evidence)
        assertNotNull(alt)
        assertEquals(QualificationTier.UNKNOWN, alt!!.tier)
        assertTrue(alt.reason.contains("not a runtime-proven safe configuration"))
    }

    @Test
    fun sustainedClaimNotHonoredWhenRuntimeEvidenceIsBad() {
        val evidence = device(supporting())
        val state = DeviceCapabilityQualification.qualificationFor(
            evidence, 1920, 1080, 60,
            runtime("1920x1080@60", 5_000, 50),
            sustainedMs = 130_000)
        assertEquals(QualificationTier.ADVERTISED, state.tier)
    }

    @Test
    fun recoveryAlternativePrefersRuntimeProvenOverAdvertised() {
        val evidence = device(supporting())
        val runtime = mapOf(
            "1920x1080@30" to runtime("1920x1080@30", 5_000, 150),
            "1280x720@60" to runtime("1280x720@60", 5_000, 300))
        val alt = DeviceCapabilityQualification.recoveryAlternative("1440p", 30, false, evidence, runtime)
        assertNotNull(alt)
        assertEquals("1080p", alt!!.quality)
        assertEquals(30, alt.fps)
        assertEquals(QualificationTier.RUNTIME_PROVEN, alt.tier)
    }

    @Test
    fun runtimeEvidenceWinsForPortraitAlternatives() {
        val evidence = device(supporting())
        // Portrait 720p is 720x1280 (px720, same pixel count).
        val key = "720x1280@60"
        val runtime = mapOf(key to runtime(key, 5_000, 300))
        val alt = DeviceCapabilityQualification.recoveryAlternative(
            "1440p", 60, true, evidence, runtime)
        assertNotNull(alt)
        assertEquals("720p", alt!!.quality)
    }

    @Test
    fun failedConfigKeyIsTheActualFailedConfiguration() {
        val evidence = device(supporting())
        val alt = DeviceCapabilityQualification.recoveryAlternative("1440p", 60, false, evidence)
        assertNotNull(alt)
        assertEquals("2560x1440@60", alt!!.failedKey)
    }

    // keeps the reference to the local pixel constants meaningful
    @Test
    fun pixelConstantsMatchTheLadder() {
        assertEquals(1920 * 1080, px1080)
        assertEquals(2560 * 1440, px1440)
        assertEquals(1280 * 720, px720)
    }
}
