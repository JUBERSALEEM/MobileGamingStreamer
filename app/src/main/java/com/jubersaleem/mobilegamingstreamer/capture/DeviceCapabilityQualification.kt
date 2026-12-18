package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfileRules
import com.jubersaleem.mobilegamingstreamer.destinations.OutputOrientation

/**
 * Phase 07: device-capability qualification.
 *
 * One exact configuration ("W x H @ fps") is graded against four distinct
 * layers of evidence. They never merge into a single bit:
 *
 * - ADVERTISED: the platform codec list reports a hardware surface-AVC
 *   encoder that accepts this size/rate. Advertisement only, not proof.
 * - INIT_VERIFIED: a real encoder really initialized this exact configuration.
 * - RUNTIME_PROVEN: the encoder really produced frames at this configuration
 *   over a qualifying window. This is the strongest runtime evidence available.
 * - SUSTAINED: a qualifying window was observed without encoder pressure over
 *   [SUSTAINED_WINDOW_MS]. Sustained is still local-evidence only: receiver
 *   playback, long-term thermal and battery sustainability are not certified.
 *
 * UNKNOWN is never SUPPORTED. UNSUPPORTED requires either a real failed init
 * or a complete negative answer from every hardware encoder — never mere
 * silence. No observation is invented: a missing answer stays UNKNOWN.
 *
 * This file is pure Kotlin. It reads no platform state, creates no encoder
 * and performs no probe. The caller supplies every observation, so nothing
 * here can spend an encoder or a frame budget during a live session.
 */
enum class QualificationTier {
    SUSTAINED,
    RUNTIME_PROVEN,
    INIT_VERIFIED,
    ADVERTISED,
    UNSUPPORTED,
    UNKNOWN,
    NOT_TESTED
}

/** Local frame-production evidence for exactly one config key ("WxH@fps"). */
data class RuntimeFrameEvidence(
    val configKey: String,
    val windowMs: Long,
    val framesEncoded: Long,
    val stalls: Int = 0
) {
    fun expectedFrames(fps: Int): Double =
        if (fps <= 0 || windowMs <= 0) 0.0 else fps.toDouble() * windowMs / 1000.0

    /** Frames actually produced over the expected rate; null for a degenerate window. */
    fun ratio(fps: Int): Double? {
        val expected = expectedFrames(fps)
        if (expected <= 0.0) return null
        return framesEncoded / expected
    }
}

/** Qualification of one exact configuration. */
data class QualificationState(
    val quality: String,
    val fps: Int,
    val width: Int,
    val height: Int,
    val tier: QualificationTier,
    val advertised: CapabilityState,
    val init: CapabilityState,
    val sustainable: CapabilityState,
    val reason: String,
    /**
     * The honest source behind the [sustainable] verdict: RUNTIME_PROVEN/SUSTAINED
     * claims real frame-production evidence; INIT_VERIFIED a real init; ADVERTISED a
     * platform claim only; UNSUPPORTED/UNKNOWN genuine negative/incomplete evidence.
     * Never conflated with the tier: the tier describes what was OBSERVED, the source
     * describes what the sustainable verdict rests on.
     */
    val sustainableSource: EvidenceSource = EvidenceSource.NOT_TESTED
) {
    val configKey: String get() = DeviceCapabilityQualification.configKey(width, height, fps)

    /** Human-readable line for review cards. Honest about what was not measured. */
    fun summaryLine() = "$configKey · $tier"

    /** True only when real frame production backs this configuration. */
    val runtimeProven: Boolean
        get() = tier == QualificationTier.RUNTIME_PROVEN || tier == QualificationTier.SUSTAINED
}

object DeviceCapabilityQualification {

    /** A window this short cannot grade frame production; it falls through to weaker layers. */
    const val RUNTIME_MIN_WINDOW_MS = 3_000L

    /** Expected-to-actual encoded frame ratio for runtime proof. 0.70 = 70% of the request. */
    const val RUNTIME_MIN_FRAME_RATIO = 0.70

    /** A single stall inside a runtime window still counts as proven; more than this does not. */
    const val RUNTIME_MAX_STALLS = 1

    /** A sustained window observed without encoder pressure must be at least this long. */
    const val SUSTAINED_WINDOW_MS = 120_000L

    fun configKey(width: Int, height: Int, fps: Int): String = "${width}x${height}@${fps}"

    /** The four layers plus a real init verdict, at one exact configuration. */
    fun qualificationFor(
        evidence: DeviceEncoderEvidence,
        width: Int,
        height: Int,
        fps: Int,
        runtime: RuntimeFrameEvidence? = null,
        sustainedMs: Long? = null,
        quality: String = "unknown",
        initResultOverride: CapabilityState? = null
    ): QualificationState {
        val key = configKey(width, height, fps)
        val advertised = CapabilityRules.advertised(evidence, width, height, fps)
        val init = initResultOverride ?: CapabilityRules.initState(evidence, width, height, fps)
        val verdict = CapabilityRules.sustainableVerdict(evidence, width, height, fps, runtime, sustainedMs, init)
        val sustainable = verdict.state
        val sustainableSource = verdict.source

        if (init == CapabilityState.UNSUPPORTED) {
            return QualificationState(
                quality = quality, fps = fps, width = width, height = height,
                tier = QualificationTier.UNSUPPORTED,
                advertised = advertised,
                init = init,
                sustainable = sustainable,
                sustainableSource = sustainableSource,
                reason = "A real encoder init failed for this configuration; the advertisement did not win."
            )
        }

        val runtimeHealthy = runtime != null && runtime.configKey == key &&
            runtime.windowMs >= RUNTIME_MIN_WINDOW_MS &&
            (runtime.ratio(fps) ?: 0.0) >= RUNTIME_MIN_FRAME_RATIO &&
            runtime.stalls <= RUNTIME_MAX_STALLS

        // A sustained claim is not honoured when an attached runtime observation is bad:
        // contradictory evidence shows through as weaker layers, never as a stronger tier.
        val sustained = sustainedMs != null && sustainedMs >= SUSTAINED_WINDOW_MS &&
            (runtime == null || runtimeHealthy)

        return when {
            sustained && runtimeHealthy -> QualificationState(
                quality = quality, fps = fps, width = width, height = height,
                tier = QualificationTier.SUSTAINED,
                advertised = advertised, init = init, sustainable = sustainable,
                sustainableSource = sustainableSource,
                reason = "Sustained local window (${sustainedMs!! / 1000}s) at this configuration with real encoded output; receiver playback, long-term thermal and battery sustainability are not certified."
            )
            sustained -> QualificationState(
                quality = quality, fps = fps, width = width, height = height,
                tier = QualificationTier.SUSTAINED,
                advertised = advertised, init = init, sustainable = sustainable,
                sustainableSource = sustainableSource,
                reason = "Sustained local window (${sustainedMs!! / 1000}s) at this configuration; the frame-production window is not separately recorded, so sustained is not runtime-proven."
            )
            runtimeHealthy -> QualificationState(
                quality = quality, fps = fps, width = width, height = height,
                tier = QualificationTier.RUNTIME_PROVEN,
                advertised = advertised, init = init, sustainable = sustainable,
                sustainableSource = sustainableSource,
                reason = "Real encoded frames produced over ${runtime!!.windowMs}ms (${runtime.framesEncoded}/${runtime.expectedFrames(fps).toInt()} expected); no sustained window yet."
            )
            init == CapabilityState.SUPPORTED -> QualificationState(
                quality = quality, fps = fps, width = width, height = height,
                tier = QualificationTier.INIT_VERIFIED,
                advertised = advertised, init = init, sustainable = sustainable,
                sustainableSource = sustainableSource,
                reason = "A real encoder initialized at this configuration; no runtime window has been observed yet."
            )
            advertised == CapabilityState.SUPPORTED -> QualificationState(
                quality = quality, fps = fps, width = width, height = height,
                tier = QualificationTier.ADVERTISED,
                advertised = advertised, init = init, sustainable = sustainable,
                sustainableSource = sustainableSource,
                reason = "Advertised by the platform codec list only; not initialized and not runtime-proven."
            )
            advertised == CapabilityState.UNSUPPORTED -> QualificationState(
                quality = quality, fps = fps, width = width, height = height,
                tier = QualificationTier.UNSUPPORTED,
                advertised = advertised, init = init, sustainable = sustainable,
                sustainableSource = sustainableSource,
                reason = "No hardware surface-AVC encoder advertises this configuration."
            )
            else -> QualificationState(
                quality = quality, fps = fps, width = width, height = height,
                tier = QualificationTier.UNKNOWN,
                advertised = advertised, init = init, sustainable = sustainable,
                sustainableSource = sustainableSource,
                reason = "Evidence is incomplete or unreadable; never treat this as support."
            )
        }
    }

    /** Exact config keys the platform reported a real init failure for. */
    fun failedConfigs(evidence: DeviceEncoderEvidence): Set<String> =
        evidence.initResults.filterValues { it == CapabilityState.UNSUPPORTED }.keys

    /**
     * The known-safe alternative for a FAILED configuration.
     *
     * Candidate rungs are only the 720p/1080p/1440p × 30/60 ladder. A candidate
     * is eligible only when it is STRICTLY CHEAPER than the failed rung
     * (pixels x fps), at-or-below the failed rung, and not itself known-failed:
     * an advertised refusal or a real init failure is never selected. UNKNOWN
     * and NOT_TESTED candidates remain available only as a last resort and are
     * labeled honestly in the returned reason.
     *
     * Ranking: strongest evidence tier, then larger resolution, then higher fps
     * — the Smart Auto philosophy: drop FPS before resolution, keeping the
     * least pixels and a cheaper workload. A same-resolution/lower-fps rung
     * (e.g. 1440p30 after a 1440p60 failure) is a valid, honest alternative.
     *
     * Returns null when no candidate remains: the caller must refuse rather
     * than invent a fit.
     */
    fun recoveryAlternative(
        failedQuality: String,
        failedFps: Int,
        portrait: Boolean,
        evidence: DeviceEncoderEvidence,
        runtime: Map<String, RuntimeFrameEvidence> = emptyMap(),
        sustainedWindows: Map<String, Long> = emptyMap(),
        excludedKeys: Set<String> = emptySet(),
        encoderName: String? = null,
        iframeSeconds: Int = EncoderConfig.DEFAULT_IFRAME_SECONDS
    ): RecoveryAlternative? {
        val (failedW, failedH) = DestinationProfileRules.dimensionsOf(failedQuality, portrait)
        val failedPx = failedW * failedH
        val failedFpsSnap = DestinationProfileRules.snapFps(failedFps)
        val failedKey = configKey(failedW, failedH, failedFpsSnap)

        data class Candidate(val quality: String, val fps: Int, val state: QualificationState)

        val candidates = mutableListOf<Candidate>()
        // Strictly cheaper than the failed rung means at-or-below the failed
        // pixels, at-or-below the failed fps, and not the same work.
        val failedWork = failedPx * failedFpsSnap
        for (quality in DestinationProfileRules.QUALITIES) {
            for (fps in listOf(30, 60)) {
                val (w, h) = DestinationProfileRules.dimensionsOf(quality, portrait)
                if (w * h > failedPx || fps > failedFpsSnap) continue
                if (w * h * fps >= failedWork) continue
                val key = configKey(w, h, fps)
                if (key in excludedKeys) continue
                val candidateProfile = DestinationProfile(
                    orientation = if (portrait) OutputOrientation.PORTRAIT else OutputOrientation.LANDSCAPE,
                    quality = quality,
                    fps = fps,
                    encoderName = encoderName.orEmpty()
                )
                val scopedEvidence = CapabilityRules.scopedToEncoder(evidence, encoderName.orEmpty())
                val exactInit = CapabilityRules.initState(
                    scopedEvidence, w, h, fps, encoderName,
                    candidateProfile.effectiveVideoBitrateKbps() * 1_000,
                    EncoderConfig.iframeOrDefault(iframeSeconds)
                )
                if (exactInit == CapabilityState.UNSUPPORTED) continue
                val runtimeEvidence = runtime[key]
                val state = qualificationFor(scopedEvidence, w, h, fps, runtimeEvidence,
                    sustainedWindows[key], quality, initResultOverride = exactInit)
                if (state.tier == QualificationTier.UNSUPPORTED) continue
                candidates += Candidate(quality, fps, state)
            }
        }
        if (candidates.isEmpty()) return null
        val ranked = candidates.sortedWith(
            compareByDescending<Candidate> { rank(it.state.tier) }
                .thenByDescending { it.state.width * it.state.height }
                .thenByDescending { it.state.fps }
        )
        val best = ranked.first()
        val (bw, bh) = DestinationProfileRules.dimensionsOf(best.quality, portrait)
        val reason = buildString {
            append("Alternative for failed $failedKey: ${best.quality}${best.fps} ")
            append("(${bw}x${bh}) is ${best.state.tier}. ")
            append(best.state.reason)
            if (best.state.tier == QualificationTier.UNKNOWN || best.state.tier == QualificationTier.NOT_TESTED) {
                append(" No verified alternative exists on this evidence; this is not a runtime-proven safe configuration.")
            }
        }
        return RecoveryAlternative(
            quality = best.quality,
            fps = best.fps,
            width = bw,
            height = bh,
            tier = best.state.tier,
            configKey = best.state.configKey,
            reason = reason,
            failedKey = failedKey
        )
    }

    private fun rank(tier: QualificationTier): Int = when (tier) {
        QualificationTier.SUSTAINED -> 7
        QualificationTier.RUNTIME_PROVEN -> 6
        QualificationTier.INIT_VERIFIED -> 5
        QualificationTier.ADVERTISED -> 4
        QualificationTier.UNKNOWN -> 3
        QualificationTier.NOT_TESTED -> 2
        QualificationTier.UNSUPPORTED -> 0
    }
}

/** The known-safe alternative for a failed configuration. */
data class RecoveryAlternative(
    val quality: String,
    val fps: Int,
    val width: Int,
    val height: Int,
    val tier: QualificationTier,
    val configKey: String,
    val reason: String,
    val failedKey: String
) {
    /** True when the alternative was not independently observed; the engine must verify it before committing. */
    val requiresVerification: Boolean
        get() = tier != QualificationTier.SUSTAINED && tier != QualificationTier.RUNTIME_PROVEN
}
