package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
import com.jubersaleem.mobilegamingstreamer.destinations.OutputOrientation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Step 2 acceptance: capability detection, the four modes, CUSTOM validation,
 * and concurrency. Every expectation is a concrete value from the model.
 */
class StreamingProfileSelectorTest {

    private val px2k = 2560 * 1440
    private val px1080 = 1920 * 1080

    /** An encoder that accepts any size within [maxPixels] at or below [maxFps]. */
    private fun budget(maxPixels: Int, maxFps: Int): (Int, Int, Int) -> Boolean? =
        { w, h, f -> w * h <= maxPixels && f <= maxFps }

    private fun encoder(answer: (Int, Int, Int) -> Boolean?, max: Int? = 2): AvcEncoderFacts =
        AvcEncoderFacts("test.avc.encoder", SizeRateQuery { w, h, f -> answer(w, h, f) }, max)

    private fun device(vararg encoders: AvcEncoderFacts, readable: Boolean = true): DeviceEncoderEvidence =
        DeviceEncoderEvidence(readable, encoders.toList())

    private fun profile(
        quality: String,
        fps: Int,
        portrait: Boolean = false,
        bitrate: Int = 0
    ): DestinationProfile = DestinationProfile(
        orientation = if (portrait) OutputOrientation.PORTRAIT else OutputOrientation.LANDSCAPE,
        quality = quality,
        fps = fps,
        videoBitrateKbps = bitrate
    )

    private fun one(
        requested: DestinationProfile,
        mode: StreamingMode,
        evidence: DeviceEncoderEvidence,
        automaticLimits: AutomaticSelectionLimits? = null
    ): StreamingSelection = StreamingProfileSelector.selectOne("dest", "Dest", requested, mode, evidence,
        automaticLimits = automaticLimits ?: if (mode == StreamingMode.AUTO)
            AutomaticSelectionLimits(maxQuality = requested.quality, maxFps = requested.fps)
        else AutomaticSelectionLimits())

    private fun explicitLimits(requests: List<StreamRequest>): Map<String, AutomaticSelectionLimits> =
        requests.associate { it.destinationId to AutomaticSelectionLimits(it.profile.quality, it.profile.fps) }

    @Test
    fun adaptiveResolutionLadderNeverInventsAnUnsupported480pRung() {
        val rules = com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfileRules
        assertEquals("1080p", rules.nextLowerQuality("1440p"))
        assertEquals("720p", rules.nextLowerQuality("1080p"))
        assertNull(rules.nextLowerQuality("720p"))
        assertNull(rules.nextLowerQuality("480p"))
    }

    // ---- Capability states ------------------------------------------------

    @Test
    fun advertisedIsSupportedWhenAnEncoderAcceptsTheSizeAndRate() {
        val evidence = device(encoder(budget(px2k, 60)))
        assertEquals(CapabilityState.SUPPORTED, CapabilityRules.advertised(evidence, 2560, 1440, 60))
    }

    @Test
    fun advertisedIsUnsupportedWhenEveryEncoderRefuses() {
        val evidence = device(encoder({ _, _, _ -> false }))
        assertEquals(CapabilityState.UNSUPPORTED, CapabilityRules.advertised(evidence, 2560, 1440, 60))
    }

    @Test
    fun unclassifiedCodecIsNotARefusalOrAnInstanceCeiling() {
        val incomplete = DeviceEncoderEvidence(true, listOf(encoder({ _, _, _ -> false }, max = 1)), true)
        assertEquals(CapabilityState.UNKNOWN, CapabilityRules.advertised(incomplete, 1920, 1080, 30))
        assertNull(incomplete.advertisedInstanceCeiling())
        assertEquals(CapabilityState.NOT_TESTED, CapabilityRules.concurrency(incomplete, 2))
        val noneReadable = DeviceEncoderEvidence(true, emptyList(), true)
        assertEquals(CapabilityState.UNKNOWN, CapabilityRules.advertised(noneReadable, 1920, 1080, 30))
        assertEquals(CapabilityState.UNKNOWN, CapabilityRules.concurrency(noneReadable, 2))
    }

    @Test
    fun readablePositiveAdvertisementStillWinsOverUnclassifiedCodecs() {
        val incomplete = DeviceEncoderEvidence(true, listOf(encoder(budget(px2k, 60))), true)
        assertEquals(CapabilityState.SUPPORTED, CapabilityRules.advertised(incomplete, 1920, 1080, 60))
        val selection = one(profile("1080p", 60), StreamingMode.AUTO, incomplete)
        assertEquals(CapabilityState.SUPPORTED, selection.state)
        assertTrue(selection.reason.contains("advertises"))
    }

    @Test
    fun advertisedIsUnsupportedWhenNoHardwareAvcEncoderIsReported() {
        assertEquals(
            CapabilityState.UNSUPPORTED,
            CapabilityRules.advertised(device(), 1920, 1080, 30)
        )
    }

    @Test
    fun advertisedIsUnknownWhenTheCodecListCannotBeRead() {
        val evidence = device(encoder(budget(px2k, 60)), readable = false)
        assertEquals(CapabilityState.UNKNOWN, CapabilityRules.advertised(evidence, 2560, 1440, 60))
    }

    @Test
    fun missingPlatformAnswerIsUnknownNeverSupported() {
        val evidence = device(encoder({ _, _, _ -> null }))
        assertEquals(CapabilityState.UNKNOWN, CapabilityRules.advertised(evidence, 2560, 1440, 60))
    }

    @Test
    fun unknownAndRefusalTogetherStayUnknown() {
        val evidence = device(encoder({ _, _, _ -> null }), encoder({ _, _, _ -> false }))
        assertEquals(CapabilityState.UNKNOWN, CapabilityRules.advertised(evidence, 2560, 1440, 60))
    }

    @Test
    fun throwingCodecQueryIsUnknownAndDoesNotHideAnotherPositive() {
        val broken = encoder({ _, _, _ -> throw IllegalStateException("unreadable") })
        assertEquals(CapabilityState.UNKNOWN, CapabilityRules.advertised(device(broken), 1920, 1080, 30))
        assertEquals(CapabilityState.UNKNOWN, CapabilityRules.advertised(device(broken, encoder({ _, _, _ -> false })), 1920, 1080, 30))
        assertEquals(CapabilityState.SUPPORTED, CapabilityRules.advertised(device(broken, encoder({ _, _, _ -> true })), 1920, 1080, 30))
    }

    @Test
    fun oneYesAnswerOutweighsMissingAnswers() {
        val evidence = device(encoder({ _, _, _ -> null }), encoder(budget(px2k, 60)))
        assertEquals(CapabilityState.SUPPORTED, CapabilityRules.advertised(evidence, 2560, 1440, 60))
    }

    @Test
    fun invalidCodecMetadataIsUnknownNotSupported() {
        // A codec entry whose capability query yields no usable answer.
        val evidence = device(encoder({ _, _, _ -> null }, max = null))
        assertEquals(CapabilityState.UNKNOWN, CapabilityRules.advertised(evidence, 1280, 720, 30))
    }

    @Test
    fun initResultOutranksAdvertisement() {
        assertEquals(
            CapabilityState.UNSUPPORTED,
            CapabilityRules.effective(CapabilityState.SUPPORTED, CapabilityState.UNSUPPORTED)
        )
        assertEquals(
            CapabilityState.SUPPORTED,
            CapabilityRules.effective(CapabilityState.UNKNOWN, CapabilityState.SUPPORTED)
        )
        assertEquals(
            CapabilityState.UNKNOWN,
            CapabilityRules.effective(CapabilityState.UNKNOWN, CapabilityState.NOT_TESTED)
        )
        assertEquals(CapabilityState.SUPPORTED, CapabilityRules.effective(CapabilityState.SUPPORTED))
    }

    @Test
    fun formatScopedInitEvidenceMatchesOnlyTheCodecBitrateAndKeyframeCadenceTested() {
        val width = 1920
        val height = 1080
        val fps = 30
        val firstCodec = AvcEncoderFacts("codec.one", SizeRateQuery { _, _, _ -> true }, 2)
        val secondCodec = AvcEncoderFacts("codec.two", SizeRateQuery { _, _, _ -> true }, 2)
        fun key(codec: String, bitrate: Int, iframe: Int) = checkNotNull(
            EncoderInitConfigurationContext.evidenceKey(width, height, fps, codec, bitrate, iframe)
        )
        val firstAtSixMbps = key("codec.one", 6_000_000, 2)
        val secondAtSixMbps = key("codec.two", 6_000_000, 2)
        val evidence = DeviceEncoderEvidence(
            codecListReadable = true,
            hardwareAvcEncoders = listOf(firstCodec, secondCodec),
            initResults = mapOf(
                firstAtSixMbps to CapabilityState.UNSUPPORTED,
                secondAtSixMbps to CapabilityState.SUPPORTED
            )
        )

        assertEquals(CapabilityState.UNSUPPORTED, CapabilityRules.initState(
            evidence, width, height, fps, "codec.one", 6_000_000, 2))
        assertEquals(CapabilityState.SUPPORTED, CapabilityRules.initState(
            evidence, width, height, fps, "codec.two", 6_000_000, 2))
        assertEquals(CapabilityState.NOT_TESTED, CapabilityRules.initState(
            evidence, width, height, fps, "codec.one", 8_000_000, 2))
        assertEquals(CapabilityState.NOT_TESTED, CapabilityRules.initState(
            evidence, width, height, fps, "codec.one", 6_000_000, 3))
        assertEquals(CapabilityState.SUPPORTED, CapabilityRules.initState(
            evidence, width, height, fps, null, 6_000_000, 2))
        val onlyOtherCodecPositive = evidence.copy(initResults = mapOf(
            secondAtSixMbps to CapabilityState.SUPPORTED
        ))
        assertEquals(CapabilityState.NOT_TESTED, CapabilityRules.initState(
            onlyOtherCodecPositive, width, height, fps, "codec.one", 6_000_000, 2))
        val legacyNegative = evidence.copy(initResults = mapOf(
            "${width}x${height}@$fps" to CapabilityState.UNSUPPORTED
        ))
        assertEquals(CapabilityState.NOT_TESTED, CapabilityRules.initState(
            legacyNegative, width, height, fps, "codec.one"))

        val onlyOneNegative = evidence.copy(initResults = mapOf(firstAtSixMbps to CapabilityState.UNSUPPORTED))
        assertEquals(CapabilityState.NOT_TESTED, CapabilityRules.initState(
            onlyOneNegative, width, height, fps, null, 6_000_000, 2))
        val allNegative = onlyOneNegative.copy(initResults = mapOf(
            firstAtSixMbps to CapabilityState.UNSUPPORTED,
            secondAtSixMbps to CapabilityState.UNSUPPORTED
        ))
        assertEquals(CapabilityState.UNSUPPORTED, CapabilityRules.initState(
            allNegative, width, height, fps, null, 6_000_000, 2))
    }

    @Test
    fun selectorUsesExactFormatFailureButDoesNotReuseItForChangedBitrateOrIFrameCadence() {
        val requested = profile("1080p", 30, bitrate = 6_000)
        val facts = AvcEncoderFacts("test.avc.encoder", SizeRateQuery { _, _, _ -> true }, 2)
        fun evidence(bitrate: Int, iframe: Int): DeviceEncoderEvidence {
            val key = checkNotNull(EncoderInitConfigurationContext.evidenceKey(
                1920, 1080, 30, facts.name, bitrate, iframe))
            return DeviceEncoderEvidence(true, listOf(facts), initResults = mapOf(
                key to CapabilityState.UNSUPPORTED
            ))
        }
        fun select(ev: DeviceEncoderEvidence, iframe: Int) = StreamingProfileSelector.selectOne(
            "dest", "Dest", requested, StreamingMode.HIGH_QUALITY, ev, iframeSeconds = iframe)

        assertEquals("720p", select(evidence(6_000_000, 2), 2).selected!!.quality)
        assertEquals("1080p", select(evidence(8_000_000, 2), 2).selected!!.quality)
        assertEquals("1080p", select(evidence(6_000_000, 3), 2).selected!!.quality)
        assertEquals("1080p", select(evidence(6_000_000, 2), 3).selected!!.quality)
    }

    @Test
    fun singleOutputHasNoConcurrencyVerdict() {
        assertNull(CapabilityRules.concurrency(device(encoder(budget(px2k, 60))), 1))
    }

    @Test
    fun concurrencyIsNeverSupportedWithoutRuntimeEvidence() {
        val verdict = CapabilityRules.concurrency(device(encoder(budget(px2k, 60), max = 2)), 2)
        assertEquals(CapabilityState.NOT_TESTED, verdict)
    }

    @Test
    fun concurrencyIsUnsupportedWhenTheAdvertisedInstanceLimitIsTooLow() {
        val verdict = CapabilityRules.concurrency(device(encoder(budget(px2k, 60), max = 1)), 2)
        assertEquals(CapabilityState.UNSUPPORTED, verdict)
    }

    @Test
    fun concurrencyIsUnknownWhenTheCodecListCannotBeRead() {
        val verdict = CapabilityRules.concurrency(device(readable = false), 2)
        assertEquals(CapabilityState.UNKNOWN, verdict)
    }

    @Test
    fun aMissingInstanceLimitIsNotARefusal() {
        val verdict = CapabilityRules.concurrency(device(encoder(budget(px2k, 60), max = null)), 2)
        assertEquals(CapabilityState.NOT_TESTED, verdict)
    }

    // ---- AUTO --------------------------------------------------------------

    @Test
    fun autoKeepsSingleStream2K60WhenAdvertised() {
        val s = one(profile("1440p", 60), StreamingMode.AUTO, device(encoder(budget(px2k, 60))))
        assertEquals("1440p", s.selected?.quality)
        assertEquals(60, s.selected?.fps)
        assertEquals(CapabilityState.SUPPORTED, s.state)
        assertFalse(s.adjusted)
        assertTrue(s.reason, s.reason.contains("advertises 2K60"))
    }

    @Test
    fun autoStepsDownFrom2K60WithAVisibleReason() {
        val s = one(profile("1440p", 60), StreamingMode.AUTO, device(encoder(budget(px1080, 60))))
        assertEquals("1080p", s.selected?.quality)
        assertEquals(60, s.selected?.fps)
        assertTrue(s.adjusted)
        assertTrue(s.reason, s.reason.contains("2K60 is not advertised"))
        assertEquals(
            "Requested 2K60 landscape 2560x1440 · 22000 kbps · Selected 1080p60 landscape 1920x1080 · 16000 kbps",
            s.summaryLine()
        )
    }

    @Test
    fun autoNeverSilentlyDowngradesWithoutSayingSo() {
        val s = one(profile("1440p", 60), StreamingMode.AUTO, device(encoder(budget(px1080, 60))))
        assertTrue(s.adjusted)
        assertTrue(s.reason, s.reason.contains("Your saved 2K60 is unchanged."))
    }

    @Test
    fun autoKeepsFrameRateBeforeResolution() {
        // 2K30 and 1080p60 are encodable, 2K60 is not; AUTO keeps 60 FPS.
        val evidence = device(encoder({ w, h, f -> (f == 30 && w * h <= px2k) || (f == 60 && w * h <= px1080) }))
        val s = one(profile("1440p", 60), StreamingMode.AUTO, evidence)
        assertEquals("1080p", s.selected?.quality)
        assertEquals(60, s.selected?.fps)
    }

    @Test
    fun highQualityPreservesReal2KClarityWhen2K60IsUnavailable() {
        // HIGH QUALITY is the clarity-first mode: a device that can encode
        // 2560x1440@30 but not @60 must keep real 2K pixels instead of
        // substituting 1080p60 (which looks like 1080p on a 2K display).
        val evidence = device(encoder({ w, h, f -> (f == 30 && w * h <= px2k) || (f == 60 && w * h <= px1080) }))
        val s = one(profile("1440p", 60), StreamingMode.HIGH_QUALITY, evidence)
        assertEquals("1440p", s.selected?.quality)
        assertEquals(30, s.selected?.fps)
        assertTrue(s.adjusted)
        assertTrue(s.reason, s.reason.contains("Your saved 2K60 is unchanged."))
    }

    @Test
    fun autoPrefersVerifiedLowerSettingOverUnverifiedHigherOne() {
        val evidence = device(encoder({ w, h, _ -> if (w * h > px1080) null else true }))
        val s = one(profile("1440p", 60), StreamingMode.AUTO, evidence)
        assertEquals("1080p", s.selected?.quality)
        assertEquals(CapabilityState.SUPPORTED, s.state)
    }

    @Test
    fun autoUnverifiedTopIsLabelledUnknownNotSupported() {
        val s = one(profile("1440p", 60), StreamingMode.AUTO, device(encoder({ _, _, _ -> null })))
        assertEquals("1440p", s.selected?.quality)
        assertEquals(CapabilityState.UNKNOWN, s.state)
        assertTrue(s.reason, s.reason.contains("not verified"))
    }

    @Test
    fun autoBlocksWhenNothingIsAdvertised() {
        val s = one(profile("1440p", 60), StreamingMode.AUTO, device())
        assertTrue(s.blocked)
        assertNull(s.selected)
        assertTrue(s.reason, s.reason.contains("No hardware encoder"))
    }

    @Test
    fun autoPortraitCanvasIsCheckedAsItsOwnSize() {
        val landscapeOnly = device(encoder({ w, h, f -> w >= h && w * h <= px1080 && f <= 60 }))
        assertTrue(one(profile("1080p", 60, portrait = true), StreamingMode.AUTO, landscapeOnly).blocked)
        val landscape = one(profile("1080p", 60), StreamingMode.AUTO, landscapeOnly)
        assertEquals(CapabilityState.SUPPORTED, landscape.state)
    }

    @Test
    fun autoPortraitSelectionKeepsOrientationAndCanvas() {
        val s = one(
            profile("1080p", 60, portrait = true),
            StreamingMode.AUTO,
            device(encoder(budget(px2k, 60)))
        )
        val selected = s.selected
        assertNotNull(selected)
        assertEquals(OutputOrientation.PORTRAIT, selected?.orientation)
        assertEquals(Pair(1080, 1920), selected?.dimensions())
    }

    @Test
    fun autoUsesThePolicyDefaultBitrateForTheSelectedRung() {
        val s = one(profile("1080p", 60), StreamingMode.AUTO, device(encoder(budget(px2k, 60))))
        assertEquals(16_000, s.selected?.videoBitrateKbps)
    }

    @Test
    fun autoUsesTheFullAdvertisedLadderUnlessAnExplicitLimitApplies() {
        val saved = profile("720p", 30)
        val evidence = device(encoder(budget(px2k, 60)))
        val unconstrained = StreamingProfileSelector.selectOne("dest", "Dest", saved, StreamingMode.AUTO,
            evidence, StartupPreflightConditions(estimatedUploadBps = 100_000_000))
        assertEquals("1440p", unconstrained.selected!!.quality)
        assertEquals(60, unconstrained.selected!!.fps)
        assertTrue(unconstrained.reason.contains("preference, not a resolution or frame-rate ceiling"))
        assertEquals(saved, unconstrained.requested)

        val limited = StreamingProfileSelector.selectOne("dest", "Dest", saved, StreamingMode.AUTO,
            evidence, StartupPreflightConditions(estimatedUploadBps = 100_000_000),
            automaticLimits = AutomaticSelectionLimits(maxQuality = "1080p", maxFps = 30))
        assertEquals("1080p", limited.selected!!.quality)
        assertEquals(30, limited.selected!!.fps)
    }

    @Test
    fun autoStillStartsOnlyWhenNothingBlocks() {
        val report = StreamingProfileSelector.selectAll(
            listOf(StreamRequest("yt", "YouTube", profile("1440p", 60))),
            StreamingMode.AUTO,
            device(encoder(budget(px2k, 60)))
        )
        assertTrue(report.startable)
        assertNull(report.refusal())
    }

    // ---- HIGH QUALITY ------------------------------------------------------

    @Test
    fun highQualityUsesTheRungMaximumBitrate() {
        val s = one(profile("1080p", 60), StreamingMode.HIGH_QUALITY, device(encoder(budget(px2k, 60))))
        assertEquals(22_000, s.selected?.videoBitrateKbps)
        val auto = one(profile("1080p", 60), StreamingMode.AUTO, device(encoder(budget(px2k, 60))))
        assertEquals(16_000, auto.selected?.videoBitrateKbps)
    }

    @Test
    fun highQualityDoesNotPromise2K60WithoutEvidence() {
        val s = one(profile("1440p", 60), StreamingMode.HIGH_QUALITY, device(encoder({ _, _, _ -> null })))
        assertEquals(CapabilityState.UNKNOWN, s.state)
        assertFalse(s.state == CapabilityState.SUPPORTED)
    }

    @Test
    fun highQualityKeepsResolutionBeforeFrameRate() {
        val evidence = device(encoder({ w, h, f -> (f == 30 && w * h <= px2k) || (f == 60 && w * h <= px1080) }))
        val s = one(profile("1440p", 60), StreamingMode.HIGH_QUALITY, evidence)
        assertEquals("1440p", s.selected?.quality)
        assertEquals(30, s.selected?.fps)
    }

    // ---- PERFORMANCE -------------------------------------------------------

    @Test
    fun performanceCapsAt1080p30ForSteadyPacing() {
        val s = one(profile("1440p", 60), StreamingMode.PERFORMANCE, device(encoder(budget(px2k, 60))))
        assertEquals("1080p", s.selected?.quality)
        assertEquals(30, s.selected?.fps)
        assertTrue(s.adjusted)
        assertTrue(s.reason, s.reason.contains("Performance mode"))
    }

    @Test
    fun performanceNeverChooses60Fps() {
        val s = one(profile("1080p", 60), StreamingMode.PERFORMANCE, device(encoder(budget(px2k, 60))))
        assertEquals(30, s.selected?.fps)
    }

    @Test
    fun performanceLeavesASmallerRequestAlone() {
        val s = one(profile("720p", 30), StreamingMode.PERFORMANCE, device(encoder(budget(px2k, 60))))
        assertEquals("720p", s.selected?.quality)
        assertFalse(s.adjusted)
    }

    @Test
    fun performanceUsesTheSustainable1080p30Bitrate() {
        val s = one(profile("1440p", 60), StreamingMode.PERFORMANCE, device(encoder(budget(px2k, 60))))
        assertEquals(10_000, s.selected?.videoBitrateKbps)
    }

    // ---- CUSTOM ------------------------------------------------------------

    @Test
    fun customValidValuesRunAsSaved() {
        val s = one(profile("1440p", 60, bitrate = 15_000), StreamingMode.CUSTOM, device(encoder(budget(px2k, 60))))
        assertEquals("1440p", s.selected?.quality)
        assertEquals(60, s.selected?.fps)
        assertEquals(15_000, s.selected?.videoBitrateKbps)
        assertFalse(s.adjusted)
        assertEquals(CapabilityState.SUPPORTED, s.state)
    }

    @Test
    fun customUnsupportedResolutionIsRejectedWithAnAlternative() {
        val saved = profile("1440p", 60)
        val s = one(saved, StreamingMode.CUSTOM, device(encoder(budget(px1080, 60))))
        assertTrue("blocked profile must not produce a selection", s.blocked)
        assertTrue(s.reason, s.reason.contains("2K60 is not advertised"))
        assertTrue(s.reason, s.reason.contains("Closest compatible setting: 1080p60."))
        // The saved profile must be preserved verbatim — the selector must never
        // silently rewrite resolution/fps/orientation/bitrate into the selection.
        assertEquals(saved, s.requested)
        assertEquals(saved.quality, s.requested.quality)
        assertEquals(saved.fps, s.requested.fps)
        assertEquals(saved.orientation, s.requested.orientation)
        assertFalse("a blocked CUSTOM request must not adopt any selection", s.adjusted)
        assertNull("a blocked CUSTOM request must not publish a selection", s.selected)
    }

    @Test
    fun customUnsupportedFrameRateIsRejectedWithAnAlternative() {
        val evidence = device(encoder({ w, h, f -> f <= 30 && w * h <= px2k }))
        val s = one(profile("1440p", 60), StreamingMode.CUSTOM, evidence)
        assertTrue(s.blocked)
        assertTrue(s.reason, s.reason.contains("Closest compatible setting: 2K30."))
    }

    @Test
    fun customBitrateOutsideTheRungIsRejectedWithTheClosestValue() {
        val s = one(profile("720p", 30, bitrate = 20_000), StreamingMode.CUSTOM, device(encoder(budget(px2k, 60))))
        assertTrue(s.blocked)
        assertTrue(s.reason, s.reason.contains("Closest allowed: 10000 kbps"))
    }

    @Test
    fun customInvalidCodecIsRejected() {
        val hevc = profile("1080p", 30).copy(videoCodec = "hevc")
        val s = one(hevc, StreamingMode.CUSTOM, device(encoder(budget(px2k, 60))))
        assertTrue(s.blocked)
        assertTrue(s.reason, s.reason.contains("H.264"))
    }

    @Test
    fun customRejectsAFrameRateOtherThan30Or60() {
        val s = one(profile("1080p", 45), StreamingMode.CUSTOM, device(encoder(budget(px2k, 60))))
        assertTrue(s.blocked)
        assertTrue(s.reason, s.reason.contains("Frame rate must be 30 or 60"))
    }

    @Test
    fun customOrientationIsValidatedOnThePortraitCanvas() {
        val landscapeOnly = device(encoder({ w, h, f -> w >= h && w * h <= px1080 && f <= 60 }))
        val s = one(profile("1080p", 60, portrait = true), StreamingMode.CUSTOM, landscapeOnly)
        assertTrue(s.blocked)
        assertTrue(s.reason, s.reason.contains("is not advertised"))
    }

    @Test
    fun customUnknownIsAllowedButNeverReportedSupported() {
        val s = one(profile("1440p", 60), StreamingMode.CUSTOM, device(encoder({ _, _, _ -> null })))
        assertNotNull(s.selected)
        assertEquals(CapabilityState.UNKNOWN, s.state)
    }

    @Test
    fun customValuesPersistAcrossModeSwitches() {
        val saved = profile("1080p", 60, portrait = true, bitrate = 9_000)
        val evidence = device(encoder(budget(px2k, 60)))
        for (mode in StreamingMode.entries) {
            val s = one(saved, mode, evidence)
            assertEquals("requested must never be rewritten in $mode", saved, s.requested)
        }
    }

    // ---- Cross-mode guarantees --------------------------------------------

    @Test
    fun everySelectedProfileIsAValidProfile() {
        val evidences = listOf(
            device(encoder(budget(px2k, 60))),
            device(encoder(budget(px1080, 60))),
            device(encoder({ _, _, _ -> null }))
        )
        for (mode in StreamingMode.entries) {
            for (evidence in evidences) {
                for (quality in listOf("720p", "1080p", "1440p")) {
                    for (fps in listOf(30, 60)) {
                        val selected = one(profile(quality, fps), mode, evidence).selected ?: continue
                        assertTrue("$mode $quality$fps", selected.valid)
                    }
                }
            }
        }
    }

    @Test
    fun unknownCapabilityIsNeverReportedSupportedInAnyMode() {
        val unknown = device(encoder({ _, _, _ -> null }))
        for (mode in StreamingMode.entries) {
            val s = one(profile("1440p", 60), mode, unknown)
            assertFalse("$mode", s.state == CapabilityState.SUPPORTED)
        }
    }

    // ---- Multi-output ------------------------------------------------------

    @Test
    fun autoCanResolveOneEncoderOversubscriptionBySharingACompatibleLowerProfile() {
        val high = profile("1080p", 30)
        val lower = profile("720p", 30)
        val requests = listOf(StreamRequest("a", "A", high), StreamRequest("b", "B", lower))
        val report = StreamingProfileSelector.selectAll(requests, StreamingMode.AUTO,
            device(encoder(budget(px2k, 60), max = 1)), automaticLimits = explicitLimits(requests))
        assertTrue(report.startable)
        assertNull(report.concurrency)
        assertEquals(listOf("a", "b"), report.selections.map { it.destinationId })
        assertEquals(listOf(high, lower), report.selections.map { it.requested })
        assertEquals("720p", report.selections[0].selected!!.quality)
        assertTrue(DualOutputPlan.sameRendering(report.selections[0].selected!!, report.selections[1].selected!!))
        assertTrue(report.selections.all { it.reason.contains("shared") && it.reason.contains("not measured") })
        val route = DestinationRouting.route(report.selections.map {
            DestinationRouting.Requested(it.destinationId, it.label, it.selected!!, true)
        }, capabilityProbe = { true })
        assertTrue(route.isStartable)
        assertEquals(2, route.bound.size)
        assertTrue(route.bound.all { it.route == DestinationRouting.Route.SHARED_ENCODER })
    }

    @Test
    fun threeGroupsCanExceedATwoInstanceAdvertisementWithoutMisreportingOne() {
        val requests = listOf(StreamRequest("a", "A", profile("1440p", 30)),
            StreamRequest("b", "B", profile("1080p", 30)), StreamRequest("c", "C", profile("720p", 30)))
        val report = StreamingProfileSelector.selectAll(requests, StreamingMode.AUTO,
            device(encoder(budget(px2k, 60), max = 2)), automaticLimits = explicitLimits(requests))
        assertTrue(report.startable)
        assertEquals(1, report.resourceEstimate!!.videoEncoderGroups)
        assertTrue(report.selections.all { it.reason.contains("exceed") && !it.reason.contains("only one") })
    }

    @Test
    fun sharedAutoFallbackHonorsAllBitrateCeilingsAndDoesNotDropDestinations() {
        val requests = listOf(StreamRequest("a", "A", profile("1080p", 30, bitrate = 5000)),
            StreamRequest("b", "B", profile("720p", 30, bitrate = 2500)),
            StreamRequest("c", "C", profile("1080p", 30, bitrate = 6000)))
        val report = StreamingProfileSelector.selectAll(requests, StreamingMode.AUTO,
            device(encoder(budget(px2k, 60), max = 1)), automaticLimits = explicitLimits(requests))
        assertTrue(report.startable)
        assertEquals(requests.map { it.destinationId }, report.selections.map { it.destinationId })
        assertTrue(report.selections.all { it.selected!!.quality == "720p" && it.selected!!.videoBitrateKbps == 2500 })
        assertTrue(report.selections.all { it.selected!!.videoBitrateKbps <= it.requested.videoBitrateKbps })
        assertTrue(report.selections.all { it.selected!!.orientation == it.requested.orientation })
    }

    @Test
    fun resourceEstimateCountsEncoderWorkOnceAndMediaOnEveryDestination() {
        val shared = profile("720p", 30, bitrate = 3000)
        val separate = profile("1080p", 30, portrait = true, bitrate = 5000)
        val requests = listOf(StreamRequest("a", "A", shared), StreamRequest("b", "B", shared),
            StreamRequest("c", "C", separate))
        val report = StreamingProfileSelector.selectAll(requests, StreamingMode.AUTO,
            device(encoder(budget(px2k, 60), max = 2)), automaticLimits = explicitLimits(requests))
        val demand = report.resourceEstimate!!
        assertEquals(3, demand.destinations)
        assertEquals(2, demand.videoEncoderGroups)
        assertEquals((1280L * 720 + 1920L * 1080) * 30, demand.encoderPixelsPerSecond)
        assertEquals(11_000L, demand.videoTargetKbps)
        assertEquals(384L, demand.audioTargetKbps)
        assertEquals(11_384L, demand.totalMediaTargetKbps)
        assertTrue(demand.summary().contains("not measured"))
        assertTrue(demand.summary().contains("excludes transport overhead"))
        assertNull(report.copy(selections = report.selections.take(2) + report.selections[2].copy(selected = null)).resourceEstimate)
        val replaced = report.copy(selections = report.selections.take(2))
        assertEquals(1, replaced.resourceEstimate!!.videoEncoderGroups)
        assertEquals(6_000L, replaced.resourceEstimate!!.videoTargetKbps)
    }

    @Test
    fun sharedAutoFallbackCannotChangeOrientationScenesAudioOrCustomProfiles() {
        val dev = device(encoder(budget(px2k, 60), max = 1))
        val a = profile("1080p", 30)
        val b = profile("720p", 30)
        for (different in listOf(b.copy(orientation = OutputOrientation.PORTRAIT), b.copy(sceneId = "other"))) {
            val report = StreamingProfileSelector.selectAll(listOf(StreamRequest("a", "A", a), StreamRequest("b", "B", different)), StreamingMode.AUTO, dev)
            assertFalse(report.startable)
            assertEquals(CapabilityState.UNSUPPORTED, report.concurrency)
            assertEquals(different, report.selections[1].requested)
        }
        val audioMismatch = b.copy(audioBitrateKbps = a.audioBitrateKbps + 32)
        val audioReport = StreamingProfileSelector.selectAll(
            listOf(StreamRequest("a", "A", a), StreamRequest("b", "B", audioMismatch)),
            StreamingMode.AUTO,
            dev
        )
        assertFalse(audioReport.startable)
        assertNull(audioReport.concurrency)
        assertEquals("Output configuration", audioReport.refusal()?.first)
        assertEquals("Output configuration", audioReport.configurationRefusal?.first)
        assertTrue(audioReport.configurationRefusal?.second?.contains("audio settings differ") == true)
        assertEquals(audioMismatch, audioReport.selections[1].requested)
        val custom = StreamingProfileSelector.selectAll(listOf(StreamRequest("a", "A", a), StreamRequest("b", "B", b)), StreamingMode.CUSTOM, dev)
        assertFalse(custom.startable)
        assertEquals(a, custom.selections[0].requested)
        assertEquals(b, custom.selections[1].requested)
        assertEquals(a.quality, custom.selections[0].selected!!.quality)
        assertEquals(b.quality, custom.selections[1].selected!!.quality)
    }

    @Test
    fun twoDifferentOutputsAreNotTestedNotSupportedTogether() {
        val requests = listOf(
            StreamRequest("yt", "YouTube", profile("1440p", 60)),
            StreamRequest("rtmp", "Custom RTMP", profile("1080p", 60, portrait = true))
        )
        val report = StreamingProfileSelector.selectAll(requests, StreamingMode.AUTO, device(encoder(budget(px2k, 60), max = 2)))
        assertEquals(CapabilityState.NOT_TESTED, report.concurrency)
        assertTrue(report.concurrencyReason.orEmpty(), report.concurrencyReason.orEmpty().contains("not been tested"))
        assertTrue(report.startable)
    }

    @Test
    fun twoDifferentOutputsRefusedWhenOnlyOneEncoderInstanceIsAdvertised() {
        val requests = listOf(
            StreamRequest("yt", "YouTube", profile("1440p", 60)),
            StreamRequest("rtmp", "Custom RTMP", profile("1080p", 60, portrait = true))
        )
        val report = StreamingProfileSelector.selectAll(requests, StreamingMode.CUSTOM, device(encoder(budget(px2k, 60), max = 1)))
        assertEquals(CapabilityState.UNSUPPORTED, report.concurrency)
        assertFalse(report.startable)
        val refusal = report.refusal()
        assertNotNull(refusal)
        assertTrue(refusal?.second.orEmpty(), refusal?.second.orEmpty().contains("encoder"))
    }

    @Test
    fun selectionAndRoutingPreserveUnknownAndRejectOnlyUnsupportedEvidence() {
        val requests = listOf(StreamRequest("a", "A", profile("1080p", 60)),
            StreamRequest("b", "B", profile("1080p", 60, portrait = true)))
        val unknown = device(readable = false)
        val report = StreamingProfileSelector.selectAll(requests, StreamingMode.AUTO, unknown)
        assertTrue(report.selections.all { it.state == CapabilityState.UNKNOWN })
        val routed = DestinationRouting.route(report.selections.map {
            DestinationRouting.Requested(it.destinationId, it.label, it.selected!!, true)
        }, capabilityProbe = { CapabilityRules.advertisedProfileAnswer(unknown, it) })
        assertTrue(routed.refusal is DestinationRouting.Refusal.UnverifiedOutput)
        val declined = device(encoder({ _, _, _ -> false }))
        assertEquals(false, CapabilityRules.advertisedProfileAnswer(declined, requests.first().profile))
        val confirmed = device(encoder({ _, _, _ -> true }))
        assertEquals(true, CapabilityRules.advertisedProfileAnswer(confirmed, requests.first().profile))
    }

    @Test
    fun identicalOutputsNeedNoSecondEncoder() {
        val requests = listOf(
            StreamRequest("a", "A", profile("1080p", 30)),
            StreamRequest("b", "B", profile("1080p", 30))
        )
        val report = StreamingProfileSelector.selectAll(requests, StreamingMode.AUTO, device(encoder(budget(px2k, 60), max = 1)))
        assertNull(report.concurrency)
        assertTrue(report.startable)
    }

    @Test
    fun unreadableCodecListKeepsConcurrencyUnknown() {
        val requests = listOf(
            StreamRequest("yt", "YouTube", profile("1440p", 60)),
            StreamRequest("rtmp", "Custom RTMP", profile("1080p", 60, portrait = true))
        )
        val report = StreamingProfileSelector.selectAll(requests, StreamingMode.AUTO, device(readable = false))
        assertEquals(CapabilityState.UNKNOWN, report.concurrency)
        assertTrue(report.selections.all { it.state == CapabilityState.UNKNOWN })
    }

    @Test
    fun threeDestinationsWithTwoCompatibleGroupsNeedOnlyTwoEncoders() {
        val requests = listOf(
            StreamRequest("a", "A", profile("1080p", 30)),
            StreamRequest("b", "B", profile("1080p", 30)),
            StreamRequest("c", "C", profile("720p", 30, portrait = true)))
        val report = StreamingProfileSelector.selectAll(requests, StreamingMode.AUTO, device(encoder(budget(px2k, 60), max = 2)))
        assertEquals(CapabilityState.NOT_TESTED, report.concurrency)
        assertTrue(report.startable)
    }

    @Test
    fun perCodecInstanceLimitIsNotADeviceWideLimit() {
        val requests = listOf(StreamRequest("a", "A", profile("1080p", 30)),
            StreamRequest("b", "B", profile("720p", 30, portrait = true)))
        val evidence = DeviceEncoderEvidence(true, listOf(
            AvcEncoderFacts("one", SizeRateQuery { _, _, _ -> true }, 1),
            AvcEncoderFacts("two", SizeRateQuery { _, _, _ -> true }, 1)))
        val report = StreamingProfileSelector.selectAll(requests, StreamingMode.AUTO, evidence)
        assertEquals(CapabilityState.NOT_TESTED, report.concurrency)
        assertTrue(report.startable)
    }

    @Test
    fun lowRamClassificationAloneDoesNotDisqualifyAdvertisedSixtyFps() {
        val original = profile("1080p", 60)
        val evidence = device(encoder(budget(px2k, 60)))
        val selection = StreamingProfileSelector.selectAll(listOf(StreamRequest("a", "A", original)),
            StreamingMode.AUTO, evidence, StartupPreflightConditions(lowRamDevice = true)).selections.single()
        assertEquals(60, selection.selected!!.fps)
        assertEquals("1440p", selection.selected!!.quality)
        assertEquals(60, selection.requested.fps)
        assertTrue(selection.reason.contains("not yet measured"))
        // Actual low-memory pressure remains a separate safety signal.
        val pressured = StreamingProfileSelector.selectAll(listOf(StreamRequest("a", "A", original)),
            StreamingMode.AUTO, evidence, StartupPreflightConditions(lowRamDevice = true, lowMemory = true))
        assertEquals(30, pressured.selections.single().selected!!.fps)
    }

    @Test
    fun customIsNotSilentlyChangedAndMissingEvidenceIsNotPressure() {
        val original = profile("1080p", 60)
        val evidence = device(encoder(budget(px2k, 60)))
        val custom = StreamingProfileSelector.selectOne("a", "A", original, StreamingMode.CUSTOM,
            evidence, StartupPreflightConditions(lowMemory = true))
        assertEquals(60, custom.selected!!.fps)
        val unknown = StreamingProfileSelector.selectOne("a", "A", original, StreamingMode.AUTO,
            evidence, StartupPreflightConditions())
        assertEquals(60, unknown.selected!!.fps)
    }

    @Test
    fun noDestinationsIsNotStartable() {
        val report = StreamingProfileSelector.selectAll(emptyList(), StreamingMode.AUTO, device(encoder(budget(px2k, 60))))
        assertFalse(report.startable)
        assertEquals("Session", report.refusal()?.first)
    }

    // ---- Persistence codec -------------------------------------------------

    @Test
    fun missingOrUnknownModeFallsBackToAuto() {
        assertEquals(StreamingMode.AUTO, StreamingModeCodec.decode(null))
        assertEquals(StreamingMode.AUTO, StreamingModeCodec.decode("bogus"))
    }

    @Test
    fun everyModeRoundTripsThroughThePreferenceCodec() {
        for (mode in StreamingMode.entries) {
            assertEquals(mode, StreamingModeCodec.decode(StreamingModeCodec.encode(mode)))
        }
    }

    @Test
    fun autoApplies75PercentUploadSafetyMarginAndPowerSaveOrBatteryTempConstraints() {
        val original = profile("1080p", 60)
        val evidence = device(encoder(budget(px2k, 60)))

        // 4 Mbps -> 3 Mbps safe total, less 128 kbps audio: 2872 kbps video.
        val uploadLimited = StreamingProfileSelector.selectAll(
            listOf(StreamRequest("a", "A", original)),
            StreamingMode.AUTO,
            evidence,
            StartupPreflightConditions(estimatedUploadBps = 4_000_000)
        ).selections.single()
        assertEquals("720p", uploadLimited.selected!!.quality)
        assertEquals(30, uploadLimited.selected.fps)
        assertEquals(2_872, uploadLimited.selected.videoBitrateKbps)
        assertTrue(uploadLimited.reason.contains("75% of the short upload sample"))
        assertTrue(uploadLimited.reason.contains("aggregate session budget"))

        // Critical battery temp >= 45.0°C (455 deci-C) caps AUTO at 720p30
        val hotBattery = StreamingProfileSelector.selectAll(
            listOf(StreamRequest("a", "A", original)),
            StreamingMode.AUTO,
            evidence,
            StartupPreflightConditions(batteryTempDeciC = 455)
        ).selections.single()
        assertEquals("720p", hotBattery.selected!!.quality)
        assertEquals(30, hotBattery.selected!!.fps)

        // Real encoder init failure overrides optimistic advertisement, and software fallback rescues AUTO
        val withFailedInitAndSoftwareFallback = DeviceEncoderEvidence(
            codecListReadable = true,
            hardwareAvcEncoders = listOf(encoder(budget(px1080, 60))),
            softwareAvcEncoders = listOf(AvcEncoderFacts("c2.android.avc.encoder", budget(1280 * 720, 30), 2)),
            initResults = mapOf(
                "1920x1080@60" to CapabilityState.UNSUPPORTED,
                "1920x1080@30" to CapabilityState.UNSUPPORTED,
                "1280x720@60" to CapabilityState.UNSUPPORTED,
                "1280x720@30" to CapabilityState.UNSUPPORTED
            )
        )
        val softwareRescued = StreamingProfileSelector.selectOne(
            "a", "A", original, StreamingMode.AUTO, withFailedInitAndSoftwareFallback
        )
        assertEquals("720p", softwareRescued.selected!!.quality)
        assertEquals(30, softwareRescued.selected!!.fps)
    }

    @Test
    fun unknownUploadUsesConservativePolicyWithoutClaimingMeasurementOrDroppingOutputs() {
        val requests = listOf(StreamRequest("a", "A", profile("1440p", 60)),
            StreamRequest("b", "B", profile("1080p", 60)))
        val evidence = device(encoder(budget(px2k, 60)))
        val conditions = StartupPreflightConditions(conservativeWhenUploadUnknown = true)
        val report = StreamingProfileSelector.selectAll(requests, StreamingMode.AUTO, evidence, conditions)
        assertTrue(report.startable)
        assertEquals(setOf("a", "b"), report.selections.map { it.destinationId }.toSet())
        for (row in report.selections) {
            assertEquals("720p", row.selected!!.quality)
            assertEquals(30, row.selected.fps)
            assertEquals(2_000, row.selected.videoBitrateKbps)
            assertTrue(row.reason.contains("unknown"))
            assertTrue(row.reason.contains("not a measured capacity"))
        }
        val custom = StreamingProfileSelector.selectAll(listOf(requests.first()), StreamingMode.CUSTOM, evidence, conditions)
        assertEquals("1440p", custom.selections.single().selected!!.quality)
    }

    @Test
    fun uploadBudgetReservesEveryDestinationsAudioAndDoesNotOvercommit() {
        val req = listOf(StreamRequest("a", "A", profile("1080p", 60)),
            StreamRequest("b", "B", profile("1080p", 60)))
        val report = StreamingProfileSelector.selectAll(req, StreamingMode.AUTO,
            device(encoder(budget(px2k, 60))), StartupPreflightConditions(estimatedUploadBps = 8_000_000))
        assertTrue(report.startable)
        val totalKbps = report.selections.sumOf { it.selected!!.effectiveVideoBitrateKbps() + it.selected.audioBitrateKbps }
        assertTrue(totalKbps <= 6_000)
        assertEquals(2_872, report.selections.first().selected!!.videoBitrateKbps)
        assertTrue(report.selections.all { it.reason.contains("not a guarantee") })
    }

    @Test
    fun insufficientEstimatedCapacityBlocksRatherThanRemovingADestination() {
        val req = listOf(StreamRequest("a", "A", profile("720p", 30)),
            StreamRequest("b", "B", profile("720p", 30)))
        val report = StreamingProfileSelector.selectAll(req, StreamingMode.AUTO,
            device(encoder(budget(px2k, 60))), StartupPreflightConditions(estimatedUploadBps = 1_000_000))
        assertFalse(report.startable)
        assertEquals(setOf("a", "b"), report.selections.map { it.destinationId }.toSet())
        assertTrue(report.selections.all { it.selected == null })
    }

    @Test
    fun audioExhaustingEstimatedBudgetBlocksEveryDestination() {
        val req = listOf(StreamRequest("a", "A", profile("720p", 30)),
            StreamRequest("b", "B", profile("720p", 30)))
        for (bps in listOf(1, 341_333, 341_334)) {
            val report = StreamingProfileSelector.selectAll(req, StreamingMode.AUTO,
                device(encoder(budget(px2k, 60))), StartupPreflightConditions(estimatedUploadBps = bps))
            assertFalse(report.startable)
            assertEquals(setOf("a", "b"), report.selections.map { it.destinationId }.toSet())
            assertTrue(report.selections.all { it.blocked })
        }
    }

    @Test
    fun smartAutoSelectsPerformancePointCoveredRungOverTheoreticalSizeRateOnly() {
        val original = DestinationProfile(quality = "1080p", fps = 60, orientation = OutputOrientation.LANDSCAPE)
        val theoretical60Sustainable30 = DeviceEncoderEvidence(
            codecListReadable = true,
            hardwareAvcEncoders = listOf(
                AvcEncoderFacts(
                    name = "c2.qti.avc.encoder",
                    sizeRate = budget(px1080, 60),
                    maxInstances = 4,
                    performancePoint = budget(px1080, 30)
                )
            )
        )
        val autoSel = StreamingProfileSelector.selectOne("a", "A", original, StreamingMode.AUTO, theoretical60Sustainable30)
        assertEquals("1080p", autoSel.selected!!.quality)
        assertEquals(30, autoSel.selected.fps)
        assertTrue(autoSel.reason.contains("performance points"))

        val customSel = StreamingProfileSelector.selectOne("a", "A", original, StreamingMode.CUSTOM, theoretical60Sustainable30)
        assertEquals("1080p", customSel.selected!!.quality)
        assertEquals(60, customSel.selected.fps)
    }

    @Test
    fun smartAutoDoesNotMislabelSizeRateRejectionAsPerformancePointLimit() {
        val original = DestinationProfile(quality = "1440p", fps = 60)
        val sizeRateLimited = DeviceEncoderEvidence(
            codecListReadable = true,
            hardwareAvcEncoders = listOf(
                AvcEncoderFacts(
                    name = "c2.qti.avc.encoder",
                    sizeRate = budget(px1080, 30),
                    maxInstances = 4,
                    performancePoint = budget(px1080, 30)
                )
            )
        )

        val selected = StreamingProfileSelector.selectOne(
            "a", "A", original, StreamingMode.AUTO, sizeRateLimited)

        assertEquals("1080p", selected.selected?.quality)
        assertEquals(30, selected.selected?.fps)
        assertTrue(selected.reason.contains("2K60 is not advertised"))
        assertFalse(selected.reason.contains("performance points"))
    }

    @Test
    fun smartAutoDoesNotMislabelFailedInitializationAsPerformancePointLimit() {
        val original = DestinationProfile(quality = "1080p", fps = 60)
        val failedInit = DeviceEncoderEvidence(
            codecListReadable = true,
            hardwareAvcEncoders = listOf(
                AvcEncoderFacts(
                    name = "c2.qti.avc.encoder",
                    sizeRate = budget(px1080, 60),
                    maxInstances = 4,
                    performancePoint = budget(px1080, 30)
                )
            ),
            initResults = mapOf("1920x1080@60" to CapabilityState.UNSUPPORTED)
        )

        val selected = StreamingProfileSelector.selectOne(
            "a", "A", original, StreamingMode.AUTO, failedInit)

        assertEquals("1080p", selected.selected?.quality)
        assertEquals(30, selected.selected?.fps)
        assertTrue(selected.reason.contains("initialization failed"))
        assertFalse(selected.reason.contains("performance points"))
    }

    @Test
    fun smartAutoCapsConcurrentIndependentEncodersWhenAggregateExceedsSustainableBudget() {
        val single1080p60PerfPoint = DeviceEncoderEvidence(
            codecListReadable = true,
            hardwareAvcEncoders = listOf(
                AvcEncoderFacts(
                    name = "c2.qti.avc.encoder",
                    sizeRate = budget(px1080, 60),
                    maxInstances = 4,
                    performancePoint = SizeRateQuery { w, h, f -> w * h <= px1080 && f <= 60 }
                )
            )
        )
        val requests = listOf(
            StreamRequest("a", "Landscape", DestinationProfile(quality = "1080p", fps = 60, orientation = OutputOrientation.LANDSCAPE)),
            StreamRequest("b", "Portrait", DestinationProfile(quality = "1080p", fps = 60, orientation = OutputOrientation.PORTRAIT))
        )
        val report = StreamingProfileSelector.selectAll(requests, StreamingMode.AUTO, single1080p60PerfPoint)
        assertTrue(report.startable)
        assertEquals(30, report.selections[0].selected!!.fps)
        assertEquals(30, report.selections[1].selected!!.fps)
        assertTrue(report.selections[0].reason.contains("aggregate pixel-rate heuristic"))
    }

    @Test
    fun smartAutoCarriesRuntimeAndSustainedEvidenceIntoTheMultiEncoderThirtyFpsReselect() {
        val evidence = DeviceEncoderEvidence(
            codecListReadable = true,
            hardwareAvcEncoders = listOf(
                AvcEncoderFacts(
                    name = "c2.qti.avc.encoder",
                    sizeRate = budget(px1080, 60),
                    maxInstances = 4,
                    performancePoint = SizeRateQuery { w, h, f -> w * h <= px1080 && f <= 60 }
                )
            )
        )
        val runtime = mapOf(
            "1920x1080@60" to RuntimeFrameEvidence("1920x1080@60", 5_000L, 300L),
            "1080x1920@60" to RuntimeFrameEvidence("1080x1920@60", 5_000L, 300L)
        )
        val sustained = mapOf(
            "1280x720@30" to DeviceCapabilityQualification.SUSTAINED_WINDOW_MS,
            "720x1280@30" to DeviceCapabilityQualification.SUSTAINED_WINDOW_MS
        )
        val requests = listOf(
            StreamRequest("a", "Landscape", DestinationProfile(quality = "1080p", fps = 60)),
            StreamRequest("b", "Portrait", DestinationProfile(
                quality = "1080p", fps = 60, orientation = OutputOrientation.PORTRAIT))
        )

        val report = StreamingProfileSelector.selectAll(
            requests, StreamingMode.AUTO, evidence, runtime = runtime, sustained = sustained
        )

        assertTrue(report.startable)
        assertEquals(listOf("720p" to 30, "720p" to 30), report.selections.map {
            it.selected!!.quality to it.selected.fps
        })
        assertTrue(report.selections.all { it.reason.contains("aggregate pixel-rate heuristic") })
    }

    @Test
    fun moderateThermalOrBatterySignalAloneDoesNotCapMultipleSupportedGroups() {
        val profiles = listOf(
            StreamRequest("a", "Landscape", profile("1080p", 60)),
            StreamRequest("b", "Portrait", profile("1080p", 60, portrait = true)))
        val evidence = device(encoder(budget(px2k, 60)))
        for (conditions in listOf(StartupPreflightConditions(thermalStatus = 2),
            StartupPreflightConditions(batteryTempDeciC = 410))) {
            val report = StreamingProfileSelector.selectAll(profiles, StreamingMode.AUTO, evidence, conditions)
            assertTrue(report.startable)
            assertTrue(report.selections.all { it.selected!!.fps == 60 })
            assertEquals(setOf("a", "b"), report.selections.map { it.destinationId }.toSet())
        }
        val severe = StreamingProfileSelector.selectAll(profiles, StreamingMode.AUTO, evidence,
            StartupPreflightConditions(thermalStatus = 3))
        assertTrue(severe.selections.all { it.selected!!.fps == 30 })
    }

    @Test
    fun advertisedProfileAnswerRespectsRecordedInitFailureAndSoftwareFallback() {
        val profile1080p60 = DestinationProfile(quality = "1080p", fps = 60, orientation = OutputOrientation.LANDSCAPE)
        val profile720p30 = DestinationProfile(quality = "720p", fps = 30, orientation = OutputOrientation.LANDSCAPE)
        val evidence = DeviceEncoderEvidence(
            codecListReadable = true,
            hardwareAvcEncoders = listOf(encoder(budget(px1080, 60))),
            softwareAvcEncoders = listOf(AvcEncoderFacts("c2.android.avc.encoder", budget(1280 * 720, 30), 2)),
            initResults = mapOf(
                "1920x1080@60" to CapabilityState.UNSUPPORTED,
                "1280x720@30" to CapabilityState.UNSUPPORTED
            )
        )
        assertEquals(false, CapabilityRules.advertisedProfileAnswer(evidence, profile1080p60))
        assertEquals(true, CapabilityRules.advertisedProfileAnswer(evidence, profile720p30))
    }
}
