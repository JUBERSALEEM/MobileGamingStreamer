package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
import java.security.MessageDigest

/** Privacy-preserving identity of an exact reviewed workload, not a device benchmark.
 * Neither endpoints nor scene content are stored; the digest is only local. */
internal object AdaptiveWorkloadKey {
    data class Output(val id: String, val profile: DestinationProfile, val scene: String)
    fun create(outputs: List<Output>, settings: StartupSessionSettings, platform: String): String? {
        if (outputs.isEmpty() || outputs.any { it.id.isBlank() || it.scene.isBlank() } ||
            outputs.map { it.id }.distinct().size != outputs.size || platform.isBlank()) return null
        val digest = MessageDigest.getInstance("SHA-256")
        fun add(value: String) {
            val bytes = value.toByteArray(Charsets.UTF_8)
            digest.update(java.nio.ByteBuffer.allocate(4).putInt(bytes.size).array())
            digest.update(bytes)
        }
        // v4 pressure could be recorded after a failed or unverified pacing
        // command. Keep history but never select startup profiles from it.
        add("asi-local-workload-v5-actuator-gated-pressure"); add(platform); add(settings.toString())
        outputs.sortedBy { it.id }.forEach { add(it.id); add(it.profile.toString()); add(it.scene) }
        return digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
    }
}

/** Bounded real-workload experience. Local observations are not a device capacity,
 * uplink, receiver or audio certification. A result can only influence the exact
 * reviewed context and expires. The session collector is owned by ASI's monitor. */
internal object AdaptiveWorkloadLearning {
    enum class Observation { PRESSURE, LOCAL_WINDOW, VERIFIED_RELIEF }
    data class Record(val key: String, val observation: Observation, val wallMs: Long,
        /** Hashed encoder-group identifiers, present on pressure and verified-relief records. */
        val pressuredGroups: Set<String> = emptySet())
    fun groupDigest(id: String): String = MessageDigest.getInstance("SHA-256")
        .digest(id.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it.toInt() and 255) }
    const val MAX_AGE_MS = 6 * 60 * 60 * 1000L
    // This longer correlated local window is not a certification of device
    // capacity, receiver playback or long-term thermal/battery sustainability.
    const val MIN_STARTUP_WINDOW_MS = 10 * 60_000L
    const val MIN_RELIEF_WINDOW_MS = 30_000L
    private const val MAX_RECORDS = 32

    fun valid(records: List<Record>, nowWallMs: Long): List<Record> = records.filter {
        it.key.matches(Regex("[0-9a-f]{64}")) && it.wallMs > 0 && nowWallMs >= it.wallMs &&
            nowWallMs - it.wallMs <= MAX_AGE_MS && it.pressuredGroups.size <= 3 &&
            it.pressuredGroups.all { group -> group.matches(Regex("[0-9a-f]{64}")) }
    }.sortedByDescending { it.wallMs }.distinctBy { it.key to it.observation }.take(MAX_RECORDS)

    fun encode(records: List<Record>, nowWallMs: Long): String =
        (listOf("v1") + valid(records, nowWallMs).map { "${it.key}|${it.observation.name}|${it.wallMs}|${it.pressuredGroups.sorted().joinToString(",")}" }).joinToString("\n")

    fun decode(raw: String?, nowWallMs: Long): List<Record> {
        if (raw == null || raw.length > 8192) return emptyList()
        val lines = raw.lines()
        if (lines.firstOrNull() != "v1") return emptyList()
        return valid(lines.drop(1).mapNotNull { line ->
            val fields = line.split('|')
            if (fields.size != 4) return@mapNotNull null
            val kind = Observation.entries.firstOrNull { it.name == fields[1] } ?: return@mapNotNull null
            Record(fields[0], kind, fields[2].toLongOrNull() ?: return@mapNotNull null,
                if (fields[3].isEmpty()) emptySet() else fields[3].split(',').toSet())
        }, nowWallMs)
    }

    data class Group(val id: String, val requestedFps: Int, val appliedFps: Int,
        val sceneRevision: Long, val evidence: RuntimeWorkloadEvidence.State?,
        val captureWidth: Int = 0, val captureHeight: Int = 0,
        val requestedPixelsPerSecond: Long = 0L, val appliedPixelsPerSecond: Long = 0L)
    data class Sample(val atMs: Long, val groups: List<Group>, val capture: Boolean?,
        val memoryClear: Boolean, val thermal: AsiCoordinator.Risk, val network: AsiCoordinator.Risk,
        val unchangedBitrates: Boolean, val audio: AudioEncodedProgress.State = AudioEncodedProgress.State.UNKNOWN)

    /** A scene edit, bitrate command, capture interruption or context change
     * retires the collector; old samples can never be attributed to a new setup. */
    class Collector(private val expectedGroups: Set<String>, private val expectedCapture: Pair<Int, Int>? = null) {
        init { require(expectedGroups.isNotEmpty() && expectedGroups.none { it.isBlank() }) }
        private var identity: List<Triple<String, Int, Long>>? = null
        private var last: Long? = null
        private var goodSince: Long? = null
        private var reliefSince: Long? = null
        var pressuredGroups: Set<String> = emptySet(); private set
        private var retired = false
        val active: Boolean get() = !retired
        /** Elapsed continuous qualifying local evidence, not a capacity score. */
        val progressMs: Long get() {
            val start = goodSince ?: return 0
            val end = last ?: return 0
            return if (retired || end < start) 0 else (end - start).coerceAtMost(MIN_STARTUP_WINDOW_MS)
        }
        private var lastEmission: Observation? = null
        private var lastEmissionAt = 0L
        private fun emit(kind: Observation, now: Long): Observation? {
            if (lastEmission == kind && now - lastEmissionAt < 30 * 60_000L) return null
            lastEmission = kind; lastEmissionAt = now
            return kind
        }
        fun retire() { retired = true }
        fun observe(sample: Sample): Observation? {
            if (retired || sample.atMs < 0) return null
            val groups = sample.groups.sortedBy { it.id }
            val context = groups.map { Triple(it.id, it.requestedFps, it.sceneRevision) }
            if (!sample.unchangedBitrates) { retire(); return null }
            if (groups.map { it.id }.toSet() != expectedGroups || groups.map { it.id }.distinct().size != groups.size) {
                goodSince = null; reliefSince = null; last = null; return null
            }
            if (groups.any { it.requestedFps <= 0 || it.appliedFps <= 0 ||
                    expectedCapture != null && (it.captureWidth != expectedCapture.first || it.captureHeight != expectedCapture.second) }) {
                retire(); return null
            }
            if (identity == null) identity = context else if (identity != context) { retire(); return null }
            val old = last
            if (old != null && sample.atMs <= old) { retire(); return null }
            if (old != null && sample.atMs - old > 5_000) { goodSince = null; reliefSince = null }
            last = sample.atMs
            // A pressure record can later lower startup FPS. Unknown or
            // stalled audio is contradictory workload evidence, not a clean
            // observation attributable to this video-only intervention.
            val baseSafe = sample.capture == true && sample.memoryClear && sample.thermal == AsiCoordinator.Risk.CLEAR &&
                sample.network == AsiCoordinator.Risk.CLEAR && sample.audio == AudioEncodedProgress.State.LOCAL_PROGRESS
            if (!baseSafe) { goodSince = null; reliefSince = null; return null }
            val atRequestedFps = groups.all {
                it.appliedFps == it.requestedFps &&
                    (it.requestedPixelsPerSecond <= 0L || it.appliedPixelsPerSecond <= 0L || it.appliedPixelsPerSecond == it.requestedPixelsPerSecond)
            }
            val atReliefFps = pressuredGroups.isNotEmpty() && groups.all { group ->
                val digest = groupDigest(group.id)
                val fpsSteppedDown = group.requestedFps == 60 && group.appliedFps == 30
                val resSteppedDown = group.requestedPixelsPerSecond > 0L &&
                    group.appliedPixelsPerSecond > 0L &&
                    group.appliedPixelsPerSecond < group.requestedPixelsPerSecond &&
                    group.appliedFps <= 30
                if (digest in pressuredGroups) (fpsSteppedDown || resSteppedDown)
                else (group.appliedFps == group.requestedFps &&
                    (group.requestedPixelsPerSecond <= 0L || group.appliedPixelsPerSecond <= 0L || group.appliedPixelsPerSecond == group.requestedPixelsPerSecond))
            }
            val pressure = groups.any { it.evidence == RuntimeWorkloadEvidence.State.PRESSURED } &&
                groups.all { it.evidence == RuntimeWorkloadEvidence.State.PRESSURED ||
                    it.evidence == RuntimeWorkloadEvidence.State.OBSERVED_SUSTAINED || it.evidence == RuntimeWorkloadEvidence.State.LOCAL_PROGRESS }
            val clear = groups.all { it.evidence == RuntimeWorkloadEvidence.State.OBSERVED_SUSTAINED ||
                it.evidence == RuntimeWorkloadEvidence.State.LOCAL_PROGRESS }
            if (atReliefFps) {
                goodSince = null
                if (clear && sample.audio == AudioEncodedProgress.State.LOCAL_PROGRESS) {
                    if (reliefSince == null) reliefSince = sample.atMs
                    if (sample.atMs - checkNotNull(reliefSince) >= MIN_RELIEF_WINDOW_MS)
                        emit(Observation.VERIFIED_RELIEF, sample.atMs)?.let { return it }
                } else reliefSince = null
                return null
            }
            if (!atRequestedFps) { goodSince = null; reliefSince = null; return null }
            reliefSince = null
            if (pressure) {
                goodSince = null
                pressuredGroups = groups.filter { it.evidence == RuntimeWorkloadEvidence.State.PRESSURED }
                    .map { groupDigest(it.id) }.toSet()
                // PRESSURED already represents six continuous seconds of measured
                // local handoff/output failure in RuntimeWorkloadEvidence.
                emit(Observation.PRESSURE, sample.atMs)?.let { return it }
            }
            // Audio codec progress is necessary but cannot certify capture legs,
            // sync, audibility or receiver output. Missing audio restarts the window.
            if (clear && sample.audio == AudioEncodedProgress.State.LOCAL_PROGRESS) {
                if (goodSince == null) goodSince = sample.atMs
                if (sample.atMs - checkNotNull(goodSince) >= MIN_STARTUP_WINDOW_MS)
                    emit(Observation.LOCAL_WINDOW, sample.atMs)?.let { return it }
            } else goodSince = null
            return null
        }
    }
}

/** Whole-session selection: never infer a different scene, topology or bitrate from
 * a previously observed one. The normal advertised-capability checks still run. */
internal object ExperienceDrivenStartup {
    private fun lowerQuality(quality: String): String? =
        com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfileRules.nextLowerQuality(quality)

    fun select(requests: List<StreamRequest>, mode: StreamingMode, evidence: DeviceEncoderEvidence,
        conditions: StartupPreflightConditions, records: List<AdaptiveWorkloadLearning.Record>, nowWallMs: Long,
        keyFor: (List<StreamingSelection>) -> String?): StreamingSelectionReport =
        select(requests, mode, evidence, conditions, records, nowWallMs, EncoderConfig.DEFAULT_IFRAME_SECONDS, keyFor)

    fun select(requests: List<StreamRequest>, mode: StreamingMode, evidence: DeviceEncoderEvidence,
        conditions: StartupPreflightConditions, records: List<AdaptiveWorkloadLearning.Record>, nowWallMs: Long,
        iframeSeconds: Int, keyFor: (List<StreamingSelection>) -> String?): StreamingSelectionReport {
        val iframeInterval = EncoderConfig.iframeOrDefault(iframeSeconds)
        val initial = StreamingProfileSelector.selectAll(requests, mode, evidence, conditions,
            iframeSeconds = iframeInterval)
        if (mode != StreamingMode.AUTO || !initial.startable) return initial
        val fresh = AdaptiveWorkloadLearning.valid(records, nowWallMs)
        val afterFpsStep = tryStepDownFps(requests, initial, mode, evidence, conditions, fresh, keyFor, iframeInterval)
        return tryStepDownResolutionAt30Fps(requests, initial, afterFpsStep, mode, evidence, conditions, fresh, keyFor, iframeInterval)
    }

    private fun tryStepDownFps(
        requests: List<StreamRequest>,
        initial: StreamingSelectionReport,
        mode: StreamingMode,
        evidence: DeviceEncoderEvidence,
        conditions: StartupPreflightConditions,
        fresh: List<AdaptiveWorkloadLearning.Record>,
        keyFor: (List<StreamingSelection>) -> String?,
        iframeSeconds: Int
    ): StreamingSelectionReport {
        if (initial.selections.none { it.selected?.fps == 60 }) return initial
        val currentKey = keyFor(initial.selections) ?: return initial
        val pressure = fresh.firstOrNull { it.key == currentKey && it.observation != AdaptiveWorkloadLearning.Observation.VERIFIED_RELIEF }
        if (pressure?.observation != AdaptiveWorkloadLearning.Observation.PRESSURE || pressure.pressuredGroups.isEmpty()) return initial
        val groups = EncoderGroupPlan.groups(initial.selections.map { selection ->
            EncoderGroupPlan.Member(selection.destinationId, checkNotNull(selection.selected), iframeSeconds)
        })
        val affected = groups.filter { group ->
            val leaderDigest = AdaptiveWorkloadLearning.groupDigest(group.first().id)
            val sharedDigest = AdaptiveWorkloadLearning.groupDigest("shared")
            if (groups.size == 1) (sharedDigest in pressure.pressuredGroups || leaderDigest in pressure.pressuredGroups)
            else leaderDigest in pressure.pressuredGroups
        }.flatMap { group -> group.map { it.id } }.toSet()
        if (affected.isEmpty()) return initial
        val limits = initial.selections.associate { selection ->
            val current = checkNotNull(selection.selected)
            selection.destinationId to AutomaticSelectionLimits(
                maxQuality = current.quality,
                maxFps = if (selection.destinationId in affected && current.fps == 60) 30 else current.fps
            )
        }
        val reduced = StreamingProfileSelector.selectAll(requests, mode, evidence, conditions,
            automaticLimits = limits, iframeSeconds = iframeSeconds)
        if (!reduced.startable || reduced.selections.size != initial.selections.size) return initial
        // Never change resolution or any non-rate selection in this FPS learning step.
        if (initial.selections.zip(reduced.selections).any { (a, b) ->
            val x = a.selected ?: return@any true
            val y = b.selected ?: return@any true
            x.quality != y.quality || x.copy(fps = y.fps, videoBitrateKbps = y.videoBitrateKbps) != y
        }) return initial
        val candidateKey = keyFor(reduced.selections) ?: return initial
        val hasCandidateWindow = fresh.firstOrNull { it.key == candidateKey }?.observation == AdaptiveWorkloadLearning.Observation.LOCAL_WINDOW
        val hasVerifiedRelief = fresh.any {
            it.key == currentKey &&
                it.observation == AdaptiveWorkloadLearning.Observation.VERIFIED_RELIEF &&
                it.wallMs >= pressure.wallMs &&
                it.pressuredGroups == pressure.pressuredGroups
        }
        if (!hasCandidateWindow && !hasVerifiedRelief) return initial
        val revised = initial.selections.zip(reduced.selections).map { (original, candidate) ->
            if (original.selected == candidate.selected) original else original.copy(
                selected = candidate.selected, selectedText = candidate.selectedText, state = candidate.state,
                reason = "Recent local workload pressure at the original setting and a 10-minute local progress window at this setting influenced Smart Auto. " +
                    "Your saved profile is unchanged; current workload, audio, network capacity and receiver playback are not certified.")
        }
        return reduced.copy(selections = revised)
    }

    private fun tryStepDownResolutionAt30Fps(
        requests: List<StreamRequest>,
        initial: StreamingSelectionReport,
        base: StreamingSelectionReport,
        mode: StreamingMode,
        evidence: DeviceEncoderEvidence,
        conditions: StartupPreflightConditions,
        fresh: List<AdaptiveWorkloadLearning.Record>,
        keyFor: (List<StreamingSelection>) -> String?,
        iframeSeconds: Int
    ): StreamingSelectionReport {
        if (base.selections.none { it.selected?.fps == 30 && lowerQuality(it.selected.quality) != null }) return base
        val currentKey = keyFor(base.selections) ?: return base
        val pressure = fresh.firstOrNull { it.key == currentKey && it.observation != AdaptiveWorkloadLearning.Observation.VERIFIED_RELIEF }
        if (pressure?.observation != AdaptiveWorkloadLearning.Observation.PRESSURE || pressure.pressuredGroups.isEmpty()) return base
        val groups = EncoderGroupPlan.groups(base.selections.map { selection ->
            EncoderGroupPlan.Member(selection.destinationId, checkNotNull(selection.selected), iframeSeconds)
        })
        val affected = groups.filter { group ->
            val leaderDigest = AdaptiveWorkloadLearning.groupDigest(group.first().id)
            val sharedDigest = AdaptiveWorkloadLearning.groupDigest("shared")
            if (groups.size == 1) (sharedDigest in pressure.pressuredGroups || leaderDigest in pressure.pressuredGroups)
            else leaderDigest in pressure.pressuredGroups
        }.flatMap { group -> group.map { it.id } }.toSet()
        if (affected.isEmpty()) return base
        val limits = base.selections.associate { selection ->
            val current = checkNotNull(selection.selected)
            val nextQuality = if (selection.destinationId in affected && current.fps == 30)
                lowerQuality(current.quality) else null
            selection.destinationId to AutomaticSelectionLimits(
                maxQuality = nextQuality ?: current.quality,
                maxFps = current.fps
            )
        }
        val reduced = StreamingProfileSelector.selectAll(requests, mode, evidence, conditions,
            automaticLimits = limits, iframeSeconds = iframeSeconds)
        if (!reduced.startable || reduced.selections.size != base.selections.size) return base
        // Preserve orientation, audio, scene, and explicit non-resolution/rate settings.
        if (base.selections.zip(reduced.selections).any { (a, b) ->
            val x = a.selected ?: return@any true
            val y = b.selected ?: return@any true
            x.copy(quality = y.quality, fps = y.fps, videoBitrateKbps = y.videoBitrateKbps) != y
        }) return base
        val candidateKey = keyFor(reduced.selections) ?: return base
        val hasCandidateWindow = fresh.firstOrNull { it.key == candidateKey }?.observation == AdaptiveWorkloadLearning.Observation.LOCAL_WINDOW
        val hasVerifiedRelief = fresh.any {
            it.key == currentKey &&
                it.observation == AdaptiveWorkloadLearning.Observation.VERIFIED_RELIEF &&
                it.wallMs >= pressure.wallMs &&
                it.pressuredGroups == pressure.pressuredGroups
        }
        if (!hasCandidateWindow && !hasVerifiedRelief) return base
        val revised = initial.selections.zip(reduced.selections).map { (original, candidate) ->
            if (original.selected == candidate.selected) original else original.copy(
                selected = candidate.selected, selectedText = candidate.selectedText, state = candidate.state,
                reason = "Recent local workload pressure at the original setting and a 10-minute local progress window at this setting influenced Smart Auto. " +
                    "Your saved profile is unchanged; current workload, audio, network capacity and receiver playback are not certified.")
        }
        return reduced.copy(selections = revised)
    }
}
