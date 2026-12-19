package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
import com.jubersaleem.mobilegamingstreamer.destinations.OutputOrientation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveWorkloadLearningTest {
    private val device = DeviceEncoderEvidence(true, listOf(AvcEncoderFacts("hardware", SizeRateQuery { _, _, _ -> true }, 4)))
    private val settings = StartupSessionSettings("BOTH", 2, "STANDARD", "0,0,0")
    private val request = StreamRequest("a", "First", DestinationProfile(quality = "1080p", fps = 60))
    private fun key(rows: List<StreamingSelection>, scene: String = "stable scene", setting: StartupSessionSettings = settings): String? =
        AdaptiveWorkloadKey.create(rows.map { AdaptiveWorkloadKey.Output(it.destinationId, it.selected!!, scene) }, setting, "build-1")
    private fun sample(now: Long, state: RuntimeWorkloadEvidence.State, fps: Int = 60,
        ids: List<String> = listOf("shared"), scene: Long = 7) = AdaptiveWorkloadLearning.Sample(now,
        ids.map { AdaptiveWorkloadLearning.Group(it, fps, fps, scene, state) }, true, true,
        AsiCoordinator.Risk.CLEAR, AsiCoordinator.Risk.CLEAR, true, AudioEncodedProgress.State.LOCAL_PROGRESS)
    private fun collect(state: RuntimeWorkloadEvidence.State, duration: Long, ids: List<String>): AdaptiveWorkloadLearning.Observation? {
        val collector = AdaptiveWorkloadLearning.Collector(ids.toSet())
        var result: AdaptiveWorkloadLearning.Observation? = null
        for (now in 0L..duration step 2_000) result = collector.observe(sample(now, state, ids = ids)) ?: result
        return result
    }

    private fun autoAt(
        requests: List<StreamRequest>,
        baseline: StreamingSelectionReport,
        fpsLimits: Map<String, Int> = emptyMap(),
        qualityLimits: Map<String, String> = emptyMap(),
        conditions: StartupPreflightConditions = StartupPreflightConditions()
    ): StreamingSelectionReport {
        val limits = baseline.selections.associate { row ->
            val selected = checkNotNull(row.selected)
            row.destinationId to AutomaticSelectionLimits(
                maxQuality = qualityLimits[row.destinationId] ?: selected.quality,
                maxFps = fpsLimits[row.destinationId] ?: selected.fps
            )
        }
        return StreamingProfileSelector.selectAll(requests, StreamingMode.AUTO, device, conditions,
            automaticLimits = limits)
    }

    @Test fun realWindowsInfluenceTheRealWholeSessionStartupSelection() {
        assertEquals(AdaptiveWorkloadLearning.Observation.PRESSURE, collect(RuntimeWorkloadEvidence.State.PRESSURED, 6_000, listOf("shared")))
        assertEquals(AdaptiveWorkloadLearning.Observation.LOCAL_WINDOW, collect(RuntimeWorkloadEvidence.State.LOCAL_PROGRESS, AdaptiveWorkloadLearning.MIN_STARTUP_WINDOW_MS, listOf("shared")))
        val base = StreamingProfileSelector.selectAll(listOf(request), StreamingMode.AUTO, device)
        val lower = autoAt(listOf(request), base, fpsLimits = mapOf("a" to 30))
        val now = 9_000_000L
        val records = listOf(AdaptiveWorkloadLearning.Record(key(base.selections)!!, AdaptiveWorkloadLearning.Observation.PRESSURE, now - 1_000, setOf(AdaptiveWorkloadLearning.groupDigest("shared"))),
            AdaptiveWorkloadLearning.Record(key(lower.selections)!!, AdaptiveWorkloadLearning.Observation.LOCAL_WINDOW, now - 2_000))
        val roundtrip = AdaptiveWorkloadLearning.decode(AdaptiveWorkloadLearning.encode(records, now), now)
        val selected = ExperienceDrivenStartup.select(listOf(request), StreamingMode.AUTO, device, StartupPreflightConditions(), roundtrip, now, ::keyDefault)
        assertEquals(30, selected.selections.single().selected!!.fps)
        assertEquals(request.profile, selected.selections.single().requested)
        assertTrue(selected.selections.single().reason.contains("not certified"))
        assertEquals(60, ExperienceDrivenStartup.select(listOf(request), StreamingMode.CUSTOM, device,
            StartupPreflightConditions(), roundtrip, now, ::keyDefault).selections.single().selected!!.fps)
        assertEquals(60, ExperienceDrivenStartup.select(listOf(request), StreamingMode.AUTO, device,
            StartupPreflightConditions(), roundtrip, now + AdaptiveWorkloadLearning.MAX_AGE_MS + 1, ::keyDefault).selections.single().selected!!.fps)
    }
    private fun keyDefault(rows: List<StreamingSelection>) = key(rows)

    @Test fun legacyTwoMinuteCandidateCannotAuthorizeTheNewLongWindowStartup() {
        val base = StreamingProfileSelector.selectAll(listOf(request), StreamingMode.AUTO, device)
        val high = base.selections
        val low = autoAt(listOf(request), base, fpsLimits = mapOf("a" to 30)).selections
        fun legacy(rows: List<StreamingSelection>): String {
            val digest = java.security.MessageDigest.getInstance("SHA-256")
            fun add(value: String) {
                val bytes = value.toByteArray(Charsets.UTF_8)
                digest.update(java.nio.ByteBuffer.allocate(4).putInt(bytes.size).array())
                digest.update(bytes)
            }
            add("asi-local-workload-v2-aac"); add("build-1"); add(settings.toString())
            rows.sortedBy { it.destinationId }.forEach { add(it.destinationId); add(it.selected!!.toString()); add("stable scene") }
            return digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
        }
        assertTrue(legacy(low) != key(low))
        val now = 10_000L
        val records = listOf(
            AdaptiveWorkloadLearning.Record(key(high)!!, AdaptiveWorkloadLearning.Observation.PRESSURE, now - 1,
                setOf(AdaptiveWorkloadLearning.groupDigest("shared"))),
            AdaptiveWorkloadLearning.Record(legacy(low), AdaptiveWorkloadLearning.Observation.LOCAL_WINDOW, now - 2))
        val decision = ExperienceDrivenStartup.select(listOf(request), StreamingMode.AUTO, device,
            StartupPreflightConditions(), records, now, ::keyDefault)
        assertEquals(60, decision.selections.single().selected!!.fps)
    }

    @Test fun oldPressureWithoutAudioGateCannotInfluenceStartup() {
        val base = StreamingProfileSelector.selectAll(listOf(request), StreamingMode.AUTO, device)
        val high = base.selections
        val low = autoAt(listOf(request), base, fpsLimits = mapOf("a" to 30)).selections
        fun oldKey(rows: List<StreamingSelection>): String {
            val digest = java.security.MessageDigest.getInstance("SHA-256")
            fun add(value: String) {
                val bytes = value.toByteArray(Charsets.UTF_8)
                digest.update(java.nio.ByteBuffer.allocate(4).putInt(bytes.size).array())
                digest.update(bytes)
            }
            add("asi-local-workload-v3-extended-av"); add("build-1"); add(settings.toString())
            rows.sortedBy { it.destinationId }.forEach { add(it.destinationId); add(it.selected!!.toString()); add("stable scene") }
            return digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
        }
        val now = 10_000L
        val records = listOf(AdaptiveWorkloadLearning.Record(oldKey(high), AdaptiveWorkloadLearning.Observation.PRESSURE,
                now - 1, setOf(AdaptiveWorkloadLearning.groupDigest("shared"))),
            AdaptiveWorkloadLearning.Record(oldKey(low), AdaptiveWorkloadLearning.Observation.LOCAL_WINDOW, now - 2))
        val result = ExperienceDrivenStartup.select(listOf(request), StreamingMode.AUTO, device,
            StartupPreflightConditions(), records, now, ::keyDefault)
        assertEquals(60, result.selections.single().selected!!.fps)
        assertEquals(request.profile, result.selections.single().requested)
    }

    @Test fun twoMinutesOfProgressCannotQualifyForFutureStartup() {
        val collector = AdaptiveWorkloadLearning.Collector(setOf("shared"))
        for (t in 0L until AdaptiveWorkloadLearning.MIN_STARTUP_WINDOW_MS step 2_000)
            assertNull(collector.observe(sample(t, RuntimeWorkloadEvidence.State.LOCAL_PROGRESS)))
        assertEquals(AdaptiveWorkloadLearning.Observation.LOCAL_WINDOW,
            collector.observe(sample(AdaptiveWorkloadLearning.MIN_STARTUP_WINDOW_MS, RuntimeWorkloadEvidence.State.LOCAL_PROGRESS)))
    }

    @Test fun unknownOrStalledAudioCannotTeachAStartupPressureReduction() {
        val collector = AdaptiveWorkloadLearning.Collector(setOf("shared"))
        for (t in 0L..12_000L step 2_000) {
            val audio = if (t < 6_000) AudioEncodedProgress.State.UNKNOWN else AudioEncodedProgress.State.STALLED
            assertNull(collector.observe(sample(t, RuntimeWorkloadEvidence.State.PRESSURED).copy(audio = audio)))
        }
        assertEquals(AdaptiveWorkloadLearning.Observation.PRESSURE,
            collector.observe(sample(14_000, RuntimeWorkloadEvidence.State.PRESSURED)))
    }

    @Test fun localWindowRequiresContinuouslyAdvancingAudioCodecOutput() {
        val collector = AdaptiveWorkloadLearning.Collector(setOf("shared"))
        for (t in 0L..140_000 step 2_000)
            assertNull(collector.observe(sample(t, RuntimeWorkloadEvidence.State.LOCAL_PROGRESS)
                .copy(audio = AudioEncodedProgress.State.UNKNOWN)))
        for (t in 142_000L..200_000 step 2_000)
            assertNull(collector.observe(sample(t, RuntimeWorkloadEvidence.State.LOCAL_PROGRESS)))
        assertNull(collector.observe(sample(202_000, RuntimeWorkloadEvidence.State.LOCAL_PROGRESS)
            .copy(audio = AudioEncodedProgress.State.STALLED)))
        for (t in 204_000L..802_000 step 2_000)
            assertNull(collector.observe(sample(t, RuntimeWorkloadEvidence.State.LOCAL_PROGRESS)))
        assertEquals(AdaptiveWorkloadLearning.Observation.LOCAL_WINDOW,
            collector.observe(sample(804_000, RuntimeWorkloadEvidence.State.LOCAL_PROGRESS)))
    }

    @Test fun actualCoordinatorCannotTeachSuccessWithoutAudioProgress() {
        val collector = AdaptiveWorkloadLearning.Collector(setOf("a"))
        var window = false
        val asi = AsiCoordinator().nextSession(workloadObserver = { value ->
            if (collector.observe(value) == AdaptiveWorkloadLearning.Observation.LOCAL_WINDOW) window = true
        })
        for (t in 0L..730_000L step 2_000) {
            asi.observeMemory(t, false)
            asi.evaluateThermal(t, 0, t, .2f, t)
            asi.observeIndependentTransport("a", t, true, false, true)
            val audio = if (t < 130_000) AudioEncodedProgress.State.UNKNOWN else AudioEncodedProgress.State.LOCAL_PROGRESS
            val evaluation = asi.evaluateWorkload(t, listOf(AsiCoordinator.WorkloadSample("a", 60, 1920L * 1080 * 60,
                false, localEvidence = RuntimeWorkloadEvidence.State.OBSERVED_SUSTAINED)), true, audio)
            asi.executeWorkload(evaluation, { t }) { }
            if (t < 730_000) assertFalse(window)
        }
        assertTrue(window)
    }

    @Test fun failedPacingApplicationCannotTeachStartupPressure() {
        val collector = AdaptiveWorkloadLearning.Collector(setOf("a"))
        val learned = mutableListOf<AdaptiveWorkloadLearning.Observation>()
        val asi = AsiCoordinator().nextSession(workloadObserver = { collector.observe(it)?.let(learned::add) })
        fun evaluate(t: Long, state: RuntimeWorkloadEvidence.State, cadence: EncoderCadenceTracker.Observation? = null): AsiCoordinator.WorkloadEvaluation {
            asi.observeMemory(t, false); asi.evaluateThermal(t, 0, t, .2f, t)
            asi.observeIndependentTransport("a", t, true, false, true)
            return asi.evaluateWorkload(t, listOf(AsiCoordinator.WorkloadSample("a", 60, 1920L * 1080 * 60,
                false, localEvidence = state, encodedCadence = cadence)), true, AudioEncodedProgress.State.LOCAL_PROGRESS)
        }
        val first = evaluate(0, RuntimeWorkloadEvidence.State.OBSERVING)
        try {
            asi.executeWorkload(first, { 0 }) { throw IllegalStateException("partial owner failure") }
            throw AssertionError("owner failure must propagate")
        } catch (_: IllegalStateException) { }
        assertEquals(FpsOutputEffect.State.APPLICATION_FAILED, asi.snapshot().fpsOutputEffects.getValue("a").state)
        val pressured = evaluate(2_000, RuntimeWorkloadEvidence.State.PRESSURED)
        // Runtime protection still sees pressure; it must not become startup learning
        // when the applied pacing is unknown after a partial owner failure.
        assertEquals(WorkloadAssessment.State.PRESSURED, pressured.plan.workloadAssessment.state)
        assertTrue(learned.isEmpty())
        assertTrue(asi.executeWorkload(pressured, { 2_000 }) {})
        assertEquals(FpsOutputEffect.State.AWAITING_OUTPUT, asi.snapshot().fpsOutputEffects.getValue("a").state)
        for (t in listOf(5_000L, 7_000L, 9_000L)) {
            val cadence = EncoderCadenceTracker.Observation(t, 2_000, 120, 60.0)
            evaluate(t, RuntimeWorkloadEvidence.State.PRESSURED, cadence)
            if (t < 9_000) assertTrue(learned.isEmpty())
        }
        assertEquals(FpsOutputEffect.State.OUTPUT_WITHIN_BAND, asi.snapshot().fpsOutputEffects.getValue("a").state)
        assertEquals(listOf(AdaptiveWorkloadLearning.Observation.PRESSURE), learned)
    }

    @Test fun legacyPressureWithUncertainPacingCannotInfluenceStartup() {
        val base = StreamingProfileSelector.selectAll(listOf(request), StreamingMode.AUTO, device)
        val high = base.selections
        val low = autoAt(listOf(request), base, fpsLimits = mapOf("a" to 30)).selections
        fun oldKey(rows: List<StreamingSelection>): String {
            val digest = java.security.MessageDigest.getInstance("SHA-256")
            fun add(value: String) {
                val bytes = value.toByteArray(Charsets.UTF_8)
                digest.update(java.nio.ByteBuffer.allocate(4).putInt(bytes.size).array()); digest.update(bytes)
            }
            add("asi-local-workload-v4-audio-gated-pressure"); add("build-1"); add(settings.toString())
            rows.sortedBy { it.destinationId }.forEach { add(it.destinationId); add(it.selected!!.toString()); add("stable scene") }
            return digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
        }
        val now = 10_000L
        val records = listOf(AdaptiveWorkloadLearning.Record(oldKey(high), AdaptiveWorkloadLearning.Observation.PRESSURE,
                now - 1, setOf(AdaptiveWorkloadLearning.groupDigest("shared"))),
            AdaptiveWorkloadLearning.Record(oldKey(low), AdaptiveWorkloadLearning.Observation.LOCAL_WINDOW, now - 2))
        val result = ExperienceDrivenStartup.select(listOf(request), StreamingMode.AUTO, device,
            StartupPreflightConditions(), records, now, ::keyDefault)
        assertEquals(60, result.selections.single().selected!!.fps)
    }

    @Test fun independentGroupsRequireTheWholeTopologyAndRealDemand() {
        val c = AdaptiveWorkloadLearning.Collector(setOf("a", "b"))
        for (t in 0L..140_000 step 2_000) assertNull(c.observe(sample(t, RuntimeWorkloadEvidence.State.OBSERVED_SUSTAINED, ids = listOf("a"))))
        for (t in 142_000L..740_000 step 2_000) assertNull(c.observe(sample(t, RuntimeWorkloadEvidence.State.OBSERVED_SUSTAINED, ids = listOf("a", "b"))))
        assertEquals(AdaptiveWorkloadLearning.Observation.LOCAL_WINDOW,
            c.observe(sample(742_000, RuntimeWorkloadEvidence.State.OBSERVED_SUSTAINED, ids = listOf("a", "b"))))
        val sparse = AdaptiveWorkloadLearning.Collector(setOf("shared"))
        for (t in 0L..200_000 step 2_000) assertNull(sparse.observe(sample(t, RuntimeWorkloadEvidence.State.UNKNOWN)))
    }

    @Test fun oneSharedEncoderAdaptsAllOfItsDestinationsTogether() {
        val second = StreamRequest("b", "Second", request.profile)
        val requests = listOf(request, second)
        val high = StreamingProfileSelector.selectAll(requests, StreamingMode.AUTO, device)
        val low = autoAt(requests, high, fpsLimits = requests.associate { it.destinationId to 30 })
        val now = 10_000L
        val records = listOf(AdaptiveWorkloadLearning.Record(key(high.selections)!!,
            AdaptiveWorkloadLearning.Observation.PRESSURE, now - 1, setOf(AdaptiveWorkloadLearning.groupDigest("shared"))),
            AdaptiveWorkloadLearning.Record(key(low.selections)!!, AdaptiveWorkloadLearning.Observation.LOCAL_WINDOW, now - 2))
        val decision = ExperienceDrivenStartup.select(requests, StreamingMode.AUTO, device,
            StartupPreflightConditions(), records, now, ::keyDefault)
        assertEquals(listOf(30, 30), decision.selections.map { it.selected!!.fps })
        assertEquals(listOf(60, 60), decision.selections.map { it.requested.fps })
    }

    @Test fun sustainedRequalificationSupersedesOldPressureAndCanObservePressureAgain() {
        val c = AdaptiveWorkloadLearning.Collector(setOf("shared"))
        assertEquals(AdaptiveWorkloadLearning.Observation.PRESSURE,
            c.observe(sample(0, RuntimeWorkloadEvidence.State.PRESSURED)))
        for (t in 2_000L..600_000L step 2_000) assertNull(c.observe(sample(t, RuntimeWorkloadEvidence.State.LOCAL_PROGRESS)))
        assertEquals(AdaptiveWorkloadLearning.Observation.LOCAL_WINDOW,
            c.observe(sample(602_000, RuntimeWorkloadEvidence.State.LOCAL_PROGRESS)))
        assertEquals(AdaptiveWorkloadLearning.Observation.PRESSURE,
            c.observe(sample(604_000, RuntimeWorkloadEvidence.State.PRESSURED)))
        assertNull(c.observe(sample(606_000, RuntimeWorkloadEvidence.State.PRESSURED)))
    }

    @Test fun resizedCaptureCannotBeAttributedToTheOriginalContext() {
        val c = AdaptiveWorkloadLearning.Collector(setOf("shared"), 1920 to 1080)
        val before = sample(0, RuntimeWorkloadEvidence.State.LOCAL_PROGRESS).let {
            it.copy(groups = it.groups.map { group -> group.copy(captureWidth = 1920, captureHeight = 1080) })
        }
        assertNull(c.observe(before))
        val resized = before.copy(atMs = 2_000, groups = before.groups.map { it.copy(captureWidth = 1280, captureHeight = 720) })
        assertNull(c.observe(resized))
        assertFalse(c.active)
        for (t in 4_000L..140_000 step 2_000) assertNull(c.observe(before.copy(atMs = t)))
    }

    @Test fun independentPressureDoesNotLowerAHealthySibling() {
        val second = StreamRequest("b", "Second", request.profile.copy(orientation = OutputOrientation.PORTRAIT))
        val requests = listOf(request, second)
        val high = StreamingProfileSelector.selectAll(requests, StreamingMode.AUTO, device)
        val low = autoAt(requests, high, fpsLimits = mapOf("a" to 30))
        val now = 10_000L
        val records = listOf(AdaptiveWorkloadLearning.Record(key(high.selections)!!,
            AdaptiveWorkloadLearning.Observation.PRESSURE, now - 1,
            setOf(AdaptiveWorkloadLearning.groupDigest("a"))),
            AdaptiveWorkloadLearning.Record(key(low.selections)!!, AdaptiveWorkloadLearning.Observation.LOCAL_WINDOW, now - 2))
        val decision = ExperienceDrivenStartup.select(requests, StreamingMode.AUTO, device,
            StartupPreflightConditions(), records, now, ::keyDefault)
        assertEquals(30, decision.selections[0].selected!!.fps)
        assertEquals(60, decision.selections[1].selected!!.fps)
        assertEquals(second.profile, decision.selections[1].requested)
    }

    @Test fun automaticSelectionIgnoresSavedRateCeilingsButHonorsExplicitLimits() {
        val advertised = DeviceEncoderEvidence(true, listOf(
            AvcEncoderFacts("full-ladder", SizeRateQuery { _, _, _ -> true }, 4)
        ))
        val saved = StreamRequest("one", "One", request.profile.copy(quality = "720p", fps = 30))
        val unconstrained = StreamingProfileSelector.selectAll(listOf(saved), StreamingMode.AUTO,
            advertised, StartupPreflightConditions(estimatedUploadBps = 100_000_000))
        assertEquals("1440p", unconstrained.selections.single().selected!!.quality)
        assertEquals(60, unconstrained.selections.single().selected!!.fps)

        val uploadLimited = StreamingProfileSelector.selectAll(listOf(saved), StreamingMode.AUTO,
            advertised, StartupPreflightConditions(estimatedUploadBps = 4_000_000))
        assertEquals("720p", uploadLimited.selections.single().selected!!.quality)
        assertEquals(30, uploadLimited.selections.single().selected!!.fps)

        val constrained = StreamingProfileSelector.selectAll(listOf(saved), StreamingMode.AUTO,
            advertised, StartupPreflightConditions(estimatedUploadBps = 100_000_000),
            automaticLimits = mapOf("one" to AutomaticSelectionLimits(maxQuality = "1080p", maxFps = 30)))
        assertEquals("1080p", constrained.selections.single().selected!!.quality)
        assertEquals(30, constrained.selections.single().selected!!.fps)
    }

    @Test fun namedEncoderEvidenceCannotBorrowAnotherCodecOrUnclassifiedInitResult() {
        val selected = "codec.selected"
        val other = "codec.other"
        val evidence = DeviceEncoderEvidence(true, listOf(
            AvcEncoderFacts(other, SizeRateQuery { _, _, _ -> true }, 4)
        ), unclassifiedCodecs = false, initResults = mapOf(
            "1920x1080@60" to CapabilityState.UNSUPPORTED,
            "1920x1080@30" to CapabilityState.SUPPORTED
        ))
        val named = request.profile.copy(encoderName = selected, quality = "1080p", fps = 60)
        val answer = StreamingProfileSelector.selectAll(listOf(request.copy(profile = named)),
            StreamingMode.AUTO, evidence, StartupPreflightConditions(estimatedUploadBps = 100_000_000))
        assertNull(answer.selections.single().selected)
        assertNotEquals(CapabilityState.SUPPORTED, answer.selections.single().state)
        assertEquals(false, CapabilityRules.advertisedProfileAnswer(evidence, named))
    }

    @Test fun namedEncoderDoesNotReuseIdentitylessRuntimeEvidenceFromAnotherCodec() {
        val named = "codec.named"
        val evidence = DeviceEncoderEvidence(true, listOf(
            AvcEncoderFacts(named, SizeRateQuery { _, _, _ -> true }, 4)
        ))
        val saved = DestinationProfile(quality = "1440p", fps = 60, encoderName = named)
        val key = "2560x1440@60"
        val selection = StreamingProfileSelector.selectOne(
            "named", "Named", saved, StreamingMode.AUTO, evidence,
            runtime = mapOf(key to RuntimeFrameEvidence(key, windowMs = 6_000L, framesEncoded = 0L))
        )
        assertEquals(named, selection.selected!!.encoderName)
        assertFalse(selection.reason.contains("unhealthy runtime window"))
        assertTrue(selection.reason.contains("sustained device performance and destination-specific upload capacity are not measured"))
    }

    @Test fun interruptedOrChangedContextsNeverTeachAStaleProfile() {
        val c = AdaptiveWorkloadLearning.Collector(setOf("shared"))
        c.observe(sample(0, RuntimeWorkloadEvidence.State.PRESSURED))
        assertNull(c.observe(sample(2_000, RuntimeWorkloadEvidence.State.PRESSURED).copy(network = AsiCoordinator.Risk.UNKNOWN)))
        assertNull(c.observe(sample(4_000, RuntimeWorkloadEvidence.State.PRESSURED, scene = 8)))
        for (t in 6_000L..20_000 step 2_000) assertNull(c.observe(sample(t, RuntimeWorkloadEvidence.State.PRESSURED, scene = 8)))
        val changed = AdaptiveWorkloadLearning.Collector(setOf("shared"))
        changed.observe(sample(0, RuntimeWorkloadEvidence.State.LOCAL_PROGRESS))
        changed.observe(sample(2_000, RuntimeWorkloadEvidence.State.LOCAL_PROGRESS).copy(unchangedBitrates = false))
        for (t in 4_000L..140_000 step 2_000) assertNull(changed.observe(sample(t, RuntimeWorkloadEvidence.State.LOCAL_PROGRESS)))
    }

    @Test fun coordinatorFeedsTheSamePressureToLearningAndExecutesRuntimeReduction() {
        val collector = AdaptiveWorkloadLearning.Collector(setOf("a"))
        val seen = mutableListOf<AdaptiveWorkloadLearning.Observation>()
        val asi = AsiCoordinator().nextSession(workloadObserver = { sample ->
            collector.observe(sample)?.let { seen.add(it) }
        })
        var appliedFps = 60
        for (t in 0L..14_000 step 2_000) {
            asi.observeMemory(t, false)
            asi.evaluateThermal(t, 0, t, .2f, t)
            asi.observeIndependentTransport("a", t, true, false, true)
            val evaluation = asi.evaluateWorkload(t, listOf(AsiCoordinator.WorkloadSample(
                "a", 60, 1920L * 1080 * 60, true,
                localEvidence = RuntimeWorkloadEvidence.State.PRESSURED,
                appliedFps = appliedFps, sceneRevision = 7)), true, AudioEncodedProgress.State.LOCAL_PROGRESS)
            asi.executeWorkload(evaluation, { t }) { appliedFps = it.plan.groups.getValue("a").commandedFps }
        }
        assertTrue(seen.contains(AdaptiveWorkloadLearning.Observation.PRESSURE))
        assertEquals(30, appliedFps)
        val count = seen.size
        asi.retire()
        asi.evaluateWorkload(16_000, listOf(AsiCoordinator.WorkloadSample("a", 60, 100, true,
            localEvidence = RuntimeWorkloadEvidence.State.PRESSURED)), true, AudioEncodedProgress.State.LOCAL_PROGRESS)
        assertEquals(count, seen.size)
    }

    @Test fun twoObservedSessionsDriveAReviewedStartupWithoutOverridingManualMode() {
        val second = StreamRequest("b", "Second", request.profile.copy(orientation = OutputOrientation.PORTRAIT))
        val requests = listOf(request, second)
        val high = StreamingProfileSelector.selectAll(requests, StreamingMode.AUTO, device)
        val low = autoAt(requests, high, fpsLimits = mapOf("a" to 30))
        val now = 1_000_000L
        val records = mutableListOf<AdaptiveWorkloadLearning.Record>()
        fun session(fps: Int, pressured: Boolean, duration: Long, context: String) {
            val collector = AdaptiveWorkloadLearning.Collector(setOf("a", "b"))
            val asi = AsiCoordinator().nextSession(workloadObserver = { sample ->
                collector.observe(sample)?.let { result -> records += AdaptiveWorkloadLearning.Record(
                    context, result, now + sample.atMs, collector.pressuredGroups) }
            })
            var applied = fps
            val audioInput = AudioCaptureProgress(true)
            val audioCodec = AudioEncodedProgress()
            audioCodec.record(80, 0)
            var audioFrames = 1L
            for (t in 0L..duration step 2_000) {
                if (t > 0) {
                    audioInput.microphone(384000); audioInput.game(384000)
                    val target = t * 48000 / 1024000
                    while (audioFrames < target) {
                        audioCodec.record(80, audioFrames * 1024000000L / 48000)
                        audioFrames++
                    }
                }
                val audio = combinedLocalAudio(audioInput.sample(t, 48000, 2, true), audioCodec.sample(t, 48000).state)
                asi.observeMemory(t, false)
                asi.evaluateThermal(t, 0, t, .2f, t)
                asi.observeIndependentTransport("a", t, true, false, true)
                asi.observeIndependentTransport("b", t, true, false, true)
                val output = asi.evaluateWorkload(t, listOf(
                    AsiCoordinator.WorkloadSample("a", fps, 1920L * 1080 * fps, pressured,
                        localEvidence = if (pressured) RuntimeWorkloadEvidence.State.PRESSURED else RuntimeWorkloadEvidence.State.OBSERVED_SUSTAINED,
                        appliedFps = applied, sceneRevision = 7),
                    AsiCoordinator.WorkloadSample("b", 60, 1920L * 1080 * 60, false,
                        localEvidence = RuntimeWorkloadEvidence.State.OBSERVED_SUSTAINED,
                        appliedFps = 60, sceneRevision = 7)), true, audio)
                asi.executeWorkload(output, { t }) { applied = it.plan.groups.getValue("a").commandedFps }
            }
            asi.retire()
        }
        session(60, true, 14_000, key(high.selections)!!)
        session(30, false, 640_000, key(low.selections)!!)
        val wall = now + 641_000
        assertEquals(setOf(AdaptiveWorkloadLearning.Observation.PRESSURE, AdaptiveWorkloadLearning.Observation.LOCAL_WINDOW), records.map { it.observation }.toSet())
        val stored = AdaptiveWorkloadLearning.decode(AdaptiveWorkloadLearning.encode(records, wall), wall)
        val auto = ExperienceDrivenStartup.select(requests, StreamingMode.AUTO, device,
            StartupPreflightConditions(), stored, wall, ::keyDefault)
        assertEquals(30, auto.selections[0].selected!!.fps)
        assertEquals(60, auto.selections[1].selected!!.fps)
        val manual = ExperienceDrivenStartup.select(requests, StreamingMode.CUSTOM, device,
            StartupPreflightConditions(), stored, wall, ::keyDefault)
        assertEquals(60, manual.selections[0].selected!!.fps)
    }

    @Test fun newerSuccessSupersedesPressureAndCandidateMustAlsoBeFresh() {
        val high = StreamingProfileSelector.selectAll(listOf(request), StreamingMode.AUTO, device)
        val low = autoAt(listOf(request), high, fpsLimits = mapOf("a" to 30))
        val now = 10_000L
        val highKey = key(high.selections)!!
        val lowKey = key(low.selections)!!
        val records = listOf(AdaptiveWorkloadLearning.Record(highKey, AdaptiveWorkloadLearning.Observation.PRESSURE, now - 5, setOf(AdaptiveWorkloadLearning.groupDigest("shared"))),
            AdaptiveWorkloadLearning.Record(highKey, AdaptiveWorkloadLearning.Observation.LOCAL_WINDOW, now - 2),
            AdaptiveWorkloadLearning.Record(lowKey, AdaptiveWorkloadLearning.Observation.LOCAL_WINDOW, now - 4))
        val selected = ExperienceDrivenStartup.select(listOf(request), StreamingMode.AUTO, device,
            StartupPreflightConditions(), records, now, ::keyDefault)
        assertEquals(60, selected.selections.single().selected!!.fps)
        val changedScene = ExperienceDrivenStartup.select(listOf(request), StreamingMode.AUTO, device,
            StartupPreflightConditions(), records, now) { key(it, scene = "new programme") }
        assertEquals(60, changedScene.selections.single().selected!!.fps)
    }

    @Test fun contextAndSafetyEvidenceMustMatchExactly() {
        val base = StreamingProfileSelector.selectAll(listOf(request), StreamingMode.AUTO, device).selections
        assertTrue(key(base) != key(base, scene = "different scene"))
        assertTrue(key(base) != key(base, setting = settings.copy(audioMode = "MIC")))
        assertTrue(key(base) != key(base, setting = settings.copy(streamingMode = "CUSTOM")))
        assertTrue(key(base) != key(base.map { it.copy(selected = it.selected!!.copy(orientation = OutputOrientation.PORTRAIT)) }))
        val c = AdaptiveWorkloadLearning.Collector(setOf("shared"))
        for (t in 0L..140_000 step 2_000) assertNull(c.observe(sample(t, RuntimeWorkloadEvidence.State.LOCAL_PROGRESS).copy(capture = null)))
        assertTrue(AdaptiveWorkloadLearning.decode("v1\ninvalid|LOCAL_WINDOW|1", 2).isEmpty())
        assertFalse(AdaptiveWorkloadLearning.decode("v1\n" + "a".repeat(64) + "|LOCAL_WINDOW|20", 10).isNotEmpty())
    }

    @Test fun verifiedInSessionInterventionReliefQualifiesFutureAutoStartupWithoutChangingManualOrUnpressuredSiblings() {
        val second = StreamRequest("b", "Second", request.profile.copy(orientation = OutputOrientation.PORTRAIT))
        val requests = listOf(request, second)
        val high = StreamingProfileSelector.selectAll(requests, StreamingMode.AUTO, device)
        val highKey = key(high.selections)!!
        val collector = AdaptiveWorkloadLearning.Collector(setOf("a", "b"))
        val records = mutableListOf<AdaptiveWorkloadLearning.Record>()
        val nowWall = 2_000_000L

        // At t=0, group "a" is PRESSURED at 60fps while group "b" is OBSERVED_SUSTAINED at 60fps
        val pressureObs = collector.observe(
            AdaptiveWorkloadLearning.Sample(
                0L,
                listOf(
                    AdaptiveWorkloadLearning.Group("a", 60, 60, 7L, RuntimeWorkloadEvidence.State.PRESSURED),
                    AdaptiveWorkloadLearning.Group("b", 60, 60, 7L, RuntimeWorkloadEvidence.State.OBSERVED_SUSTAINED)
                ),
                true, true, AsiCoordinator.Risk.CLEAR, AsiCoordinator.Risk.CLEAR, true,
                AudioEncodedProgress.State.LOCAL_PROGRESS
            )
        )
        assertEquals(AdaptiveWorkloadLearning.Observation.PRESSURE, pressureObs)
        records += AdaptiveWorkloadLearning.Record(highKey, pressureObs!!, nowWall, collector.pressuredGroups)

        // ASI steps group "a" appliedFps down to 30 while group "b" stays at 60.
        // Sustain clear evidence for MIN_RELIEF_WINDOW_MS (30s).
        for (t in 2_000L..30_000L step 2_000L) {
            assertNull(
                collector.observe(
                    AdaptiveWorkloadLearning.Sample(
                        t,
                        listOf(
                            AdaptiveWorkloadLearning.Group("a", 60, 30, 7L, RuntimeWorkloadEvidence.State.OBSERVED_SUSTAINED),
                            AdaptiveWorkloadLearning.Group("b", 60, 60, 7L, RuntimeWorkloadEvidence.State.OBSERVED_SUSTAINED)
                        ),
                        true, true, AsiCoordinator.Risk.CLEAR, AsiCoordinator.Risk.CLEAR, true,
                        AudioEncodedProgress.State.LOCAL_PROGRESS
                    )
                )
            )
        }
        val reliefObs = collector.observe(
            AdaptiveWorkloadLearning.Sample(
                32_000L,
                listOf(
                    AdaptiveWorkloadLearning.Group("a", 60, 30, 7L, RuntimeWorkloadEvidence.State.OBSERVED_SUSTAINED),
                    AdaptiveWorkloadLearning.Group("b", 60, 60, 7L, RuntimeWorkloadEvidence.State.OBSERVED_SUSTAINED)
                ),
                true, true, AsiCoordinator.Risk.CLEAR, AsiCoordinator.Risk.CLEAR, true,
                AudioEncodedProgress.State.LOCAL_PROGRESS
            )
        )
        assertEquals(AdaptiveWorkloadLearning.Observation.VERIFIED_RELIEF, reliefObs)
        records += AdaptiveWorkloadLearning.Record(highKey, reliefObs!!, nowWall + 32_000L, collector.pressuredGroups)

        val decoded = AdaptiveWorkloadLearning.decode(AdaptiveWorkloadLearning.encode(records, nowWall + 33_000L), nowWall + 33_000L)
        val autoSelected = ExperienceDrivenStartup.select(
            requests, StreamingMode.AUTO, device, StartupPreflightConditions(), decoded, nowWall + 33_000L, ::keyDefault
        )
        assertEquals(30, autoSelected.selections[0].selected!!.fps)
        assertEquals(60, autoSelected.selections[1].selected!!.fps)
        assertEquals(60, autoSelected.selections[0].requested.fps)

        val customSelected = ExperienceDrivenStartup.select(
            requests, StreamingMode.CUSTOM, device, StartupPreflightConditions(), decoded, nowWall + 33_000L, ::keyDefault
        )
        assertEquals(60, customSelected.selections[0].selected!!.fps)
        assertEquals(60, customSelected.selections[1].selected!!.fps)
    }

    @Test fun experienceDrivenStartupStepsDownResolutionAt30FpsWhen30FpsHasPressureAndLowerQualityHasLocalWindow() {
        val req30 = StreamRequest("a", "First", DestinationProfile(quality = "1080p", fps = 30))
        val conditions = StartupPreflightConditions(lowMemory = true)
        val base = StreamingProfileSelector.selectAll(listOf(req30), StreamingMode.AUTO, device, conditions)
        val lower = autoAt(listOf(req30), base, qualityLimits = mapOf("a" to "1080p"), conditions = conditions)
        assertEquals("1440p", base.selections.single().selected!!.quality)
        val nowWall = 3_000_000L
        val records = listOf(
            AdaptiveWorkloadLearning.Record(
                key(base.selections)!!,
                AdaptiveWorkloadLearning.Observation.PRESSURE,
                nowWall - 1_000L,
                setOf(AdaptiveWorkloadLearning.groupDigest("shared"))
            ),
            AdaptiveWorkloadLearning.Record(
                key(lower.selections)!!,
                AdaptiveWorkloadLearning.Observation.LOCAL_WINDOW,
                nowWall - 2_000L
            )
        )
        val autoSelected = ExperienceDrivenStartup.select(
            listOf(req30),
            StreamingMode.AUTO,
            device,
            conditions,
            records,
            nowWall,
            ::keyDefault
        )
        assertEquals("1080p", autoSelected.selections.single().selected!!.quality)
        assertEquals(30, autoSelected.selections.single().selected!!.fps)
        assertEquals("1080p", autoSelected.selections.single().requested.quality)
    }

    @Test fun live30FpsResolutionStepDownEmitsVerifiedReliefAndDrivesNextStartupWithoutFalseLocalWindow() {
        val req30 = StreamRequest("a", "First", DestinationProfile(quality = "1080p", fps = 30))
        val conditions = StartupPreflightConditions(lowMemory = true)
        val baseline = StreamingProfileSelector.selectAll(listOf(req30), StreamingMode.AUTO, device, conditions)
        val highKey = key(baseline.selections)!!
        val collector = AdaptiveWorkloadLearning.Collector(setOf("a"))
        val records = mutableListOf<AdaptiveWorkloadLearning.Record>()
        val nowWall = 4_000_000L
        val px1440p30 = 2560L * 1440 * 30
        val px1080p30 = 1920L * 1080 * 30

        // 1. Pressure observed at the policy-capped 1440p30 starting profile.
        val pressureObs = collector.observe(
            AdaptiveWorkloadLearning.Sample(
                1_000L,
                listOf(
                    AdaptiveWorkloadLearning.Group(
                        id = "a",
                        requestedFps = 30,
                        appliedFps = 30,
                        sceneRevision = 1L,
                        evidence = RuntimeWorkloadEvidence.State.PRESSURED,
                        requestedPixelsPerSecond = px1440p30,
                        appliedPixelsPerSecond = px1440p30
                    )
                ),
                true, true, AsiCoordinator.Risk.CLEAR, AsiCoordinator.Risk.CLEAR, true,
                AudioEncodedProgress.State.LOCAL_PROGRESS
            )
        )
        assertEquals(AdaptiveWorkloadLearning.Observation.PRESSURE, pressureObs)
        records += AdaptiveWorkloadLearning.Record(highKey, pressureObs!!, nowWall + 1_000L, collector.pressuredGroups)

        // 2. Live transactional step-down to 1080p30 runs healthy for 30s -> emits VERIFIED_RELIEF, never LOCAL_WINDOW
        var reliefObs: AdaptiveWorkloadLearning.Observation? = null
        for (t in 2_000L..34_000L step 2_000L) {
            val obs = collector.observe(
                AdaptiveWorkloadLearning.Sample(
                    t,
                    listOf(
                        AdaptiveWorkloadLearning.Group(
                            id = "a",
                            requestedFps = 30,
                            appliedFps = 30,
                            sceneRevision = 1L,
                            evidence = RuntimeWorkloadEvidence.State.OBSERVED_SUSTAINED,
                            requestedPixelsPerSecond = px1440p30,
                            appliedPixelsPerSecond = px1080p30
                        )
                    ),
                    true, true, AsiCoordinator.Risk.CLEAR, AsiCoordinator.Risk.CLEAR, true,
                    AudioEncodedProgress.State.LOCAL_PROGRESS
                )
            )
            if (obs != null) reliefObs = obs
        }
        assertEquals(AdaptiveWorkloadLearning.Observation.VERIFIED_RELIEF, reliefObs)
        records += AdaptiveWorkloadLearning.Record(highKey, reliefObs!!, nowWall + 34_000L, collector.pressuredGroups)

        // 3. Next Smart Auto startup selects 1080p30 based on PRESSURE + VERIFIED_RELIEF
        val decoded = AdaptiveWorkloadLearning.decode(AdaptiveWorkloadLearning.encode(records, nowWall + 35_000L), nowWall + 35_000L)
        val autoSelected = ExperienceDrivenStartup.select(
            listOf(req30),
            StreamingMode.AUTO,
            device,
            conditions,
            decoded,
            nowWall + 35_000L,
            ::keyDefault
        )
        assertEquals("1080p", autoSelected.selections.single().selected!!.quality)
        assertEquals(30, autoSelected.selections.single().selected!!.fps)
        assertEquals("1080p", autoSelected.selections.single().requested.quality)
    }
}
