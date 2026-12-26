package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfileRules
import com.jubersaleem.mobilegamingstreamer.destinations.OutputOrientation

/**
 * Hardware capability detection and streaming-profile selection (Step 2).
 *
 * Pure Kotlin, no Android types. The platform reader is [EncoderEvidenceReader];
 * everything here is unit-tested on the JVM.
 *
 * Evidence is kept in separate layers and never merged silently:
 * - ADVERTISED: the platform codec list says one encoder can take a size and rate.
 * - INIT: an encoder really started at that configuration. No init probe runs in
 *   this build, so the init layer is NOT_TESTED unless a caller supplies a result.
 * - CONCURRENT: several encoders at once. Never SUPPORTED without a runtime test.
 *
 * UNKNOWN is never SUPPORTED. A missing or unreadable answer is UNKNOWN.
 * Nothing is lowered without a visible reason: every step-down is reported as
 * requested versus selected, and CUSTOM values are rejected rather than rewritten.
 */

/** Capability of one configuration. */
enum class CapabilityState { SUPPORTED, UNSUPPORTED, UNKNOWN, NOT_TESTED }

/**
 * Where a sustainable verdict comes from. Preserves the honest distinction the
 * four-layer qualification model exists for: advertised compatibility is NOT the
 * same claim as runtime-proven production. A candidate that is only advertised is
 * eligible for safe first-time startup but is NEVER described as empirically
 * runtime-proven.
 */
enum class EvidenceSource(val label: String) {
    /** A healthy exact-config runtime window from the bounded ledger. */
    RUNTIME_PROVEN("runtime-proven"),
    /** A sustained healthy window from the bounded ledger (not a short burst). */
    SUSTAINED("sustained"),
    /** A real encoder initialized at this exact configuration. */
    INIT_VERIFIED("init-verified"),
    /** Platform advertisement only — not initialized and not runtime-proven. */
    ADVERTISED("advertised"),
    /** Genuine negative evidence (real init failure or complete negative advertisement). */
    UNSUPPORTED("unsupported"),
    /** Evidence unreadable or incomplete; never upgraded. */
    UNKNOWN("unknown"),
    /** Not evaluated for this configuration. */
    NOT_TESTED("not-tested")
}

/**
 * The explicit decision behind one sustainable verdict: the ladder-facing
 * [state] plus [source], which is never conflated. A verdict whose source is
 * RUNTIME_PROVEN/SUSTAINED is empirically proven; INIT_VERIFIED is a real init;
 * ADVERTISED is a platform claim only.
 */
data class SustainableVerdict(
    val state: CapabilityState,
    val source: EvidenceSource
)

/** The four user-facing streaming modes. Each destination keeps its own saved profile. */
enum class StreamingMode(val label: String) {
    AUTO("Smart Auto"),
    HIGH_QUALITY("High Quality"),
    PERFORMANCE("Performance"),
    CUSTOM("Custom")
}

/** Persists the single app-wide mode. Missing or unknown values mean AUTO. */
object StreamingModeCodec {
    const val PREFS_KEY = "streaming_mode_v1"

    fun encode(mode: StreamingMode): String = mode.name

    fun decode(raw: String?): StreamingMode =
        StreamingMode.entries.firstOrNull { it.name == raw } ?: StreamingMode.AUTO
}

/** Asks one encoder whether it accepts a size and rate. null = no answer. */
fun interface SizeRateQuery {
    fun supports(width: Int, height: Int, fps: Int): Boolean?
}

/** One hardware H.264 encoder as the platform advertises it. */
data class AvcEncoderFacts(
    val name: String,
    val sizeRate: SizeRateQuery,
    /** Advertised simultaneous instances, or null when the platform does not say. */
    val maxInstances: Int?,
    /** Optional real-time performance-point coverage (`VideoCapabilities.supportedPerformancePoints`). */
    val performancePoint: SizeRateQuery? = null
)

/** What the device says about its hardware H.264 encoders. Read per process, not a guarantee. */
data class DeviceEncoderEvidence(
    /** False when the platform codec list could not be read at all. */
    val codecListReadable: Boolean,
    val hardwareAvcEncoders: List<AvcEncoderFacts>,
    /** At least one codec could not be classified, so a missing candidate is not a refusal. */
    val unclassifiedCodecs: Boolean = false,
    /** Surface-capable software H.264 encoders advertised by the platform as a fallback tier. */
    val softwareAvcEncoders: List<AvcEncoderFacts> = emptyList(),
    /**
     * Optional real encoder-init verdicts. Legacy pure callers may use
     * "${width}x${height}@${fps}"; production records add the exact codec and
     * MediaFormat context as "${width}x${height}@${fps}|...".
     */
    val initResults: Map<String, CapabilityState> = emptyMap()
) {
    /** Best advertised instance count, or null when a possible encoder is unreadable. */
    fun advertisedInstanceCeiling(): Int? {
        if (unclassifiedCodecs || hardwareAvcEncoders.isEmpty()) return null
        var best = 0
        for (encoder in hardwareAvcEncoders) {
            val count = encoder.maxInstances ?: return null
            if (count > best) best = count
        }
        return best
    }
}

object CapabilityRules {

    /**
     * Advertised capability of one configuration.
     * - Any encoder answering true: SUPPORTED.
     * - No hardware AVC encoder reported at all: UNSUPPORTED.
     * - Codec list unreadable, or only missing answers: UNKNOWN.
     * - Every answer false: UNSUPPORTED.
     */
    fun advertised(evidence: DeviceEncoderEvidence, width: Int, height: Int, fps: Int): CapabilityState {
        if (!evidence.codecListReadable) return CapabilityState.UNKNOWN
        if (evidence.hardwareAvcEncoders.isEmpty())
            return if (evidence.unclassifiedCodecs) CapabilityState.UNKNOWN else CapabilityState.UNSUPPORTED
        var anyMissing = evidence.unclassifiedCodecs
        for (encoder in evidence.hardwareAvcEncoders) {
            val answer = try { encoder.sizeRate.supports(width, height, fps) } catch (_: RuntimeException) { null }
            if (answer == true) return CapabilityState.SUPPORTED
            if (answer == null) anyMissing = true
        }
        return if (anyMissing) CapabilityState.UNKNOWN else CapabilityState.UNSUPPORTED
    }

    /** Surface-capable software AVC fallback capability when hardware encoders decline a configuration. */
    fun softwareFallback(evidence: DeviceEncoderEvidence, width: Int, height: Int, fps: Int): CapabilityState {
        if (!evidence.codecListReadable) return CapabilityState.UNKNOWN
        if (evidence.softwareAvcEncoders.isEmpty())
            return if (evidence.unclassifiedCodecs) CapabilityState.UNKNOWN else CapabilityState.UNSUPPORTED
        var anyMissing = evidence.unclassifiedCodecs
        for (encoder in evidence.softwareAvcEncoders) {
            val answer = try { encoder.sizeRate.supports(width, height, fps) } catch (_: RuntimeException) { null }
            if (answer == true) return CapabilityState.SUPPORTED
            if (answer == null) anyMissing = true
        }
        return if (anyMissing) CapabilityState.UNKNOWN else CapabilityState.UNSUPPORTED
    }

    /**
     * Real encoder initialization verdict for [width]x[height]@[fps] if tested.
     * When bitrate and I-frame interval are supplied, only an exact MediaFormat
     * context is eligible. A generic profile accepts a positive from any listed
     * hardware encoder, but returns UNSUPPORTED only when every encoder in the
     * readable inventory has a matching negative result.
     */
    fun initState(
        evidence: DeviceEncoderEvidence,
        width: Int,
        height: Int,
        fps: Int,
        encoderName: String? = null,
        bitrateBps: Int? = null,
        iframeSeconds: Int? = null
    ): CapabilityState {
        val baseKey = "${width}x${height}@$fps"
        if (bitrateBps == null || iframeSeconds == null) {
            // A legacy size/rate-only result has no codec identity. Never let it
            // qualify an explicitly named encoder.
            if (!encoderName.isNullOrBlank()) return CapabilityState.NOT_TESTED
            return evidence.initResults[baseKey] ?: CapabilityState.NOT_TESTED
        }
        fun resultFor(name: String): CapabilityState? {
            val key = EncoderInitConfigurationContext.evidenceKey(
                width, height, fps, name, bitrateBps, EncoderConfig.iframeOrDefault(iframeSeconds)
            ) ?: return null
            return evidence.initResults[key]
        }
        if (!encoderName.isNullOrBlank()) {
            return resultFor(encoderName) ?: CapabilityState.NOT_TESTED
        }
        val inventory = evidence.hardwareAvcEncoders
        if (inventory.isEmpty()) return evidence.initResults[baseKey] ?: CapabilityState.NOT_TESTED
        val states = inventory.mapNotNull { encoder -> resultFor(encoder.name) }
        if (states.any { it == CapabilityState.SUPPORTED }) return CapabilityState.SUPPORTED
        if (evidence.codecListReadable && !evidence.unclassifiedCodecs &&
            states.size == inventory.size && states.all { it == CapabilityState.UNSUPPORTED }) {
            return CapabilityState.UNSUPPORTED
        }
        if (states.any { it == CapabilityState.UNKNOWN }) return CapabilityState.UNKNOWN
        // Preserve compatibility for pure selector tests and pre-format callers.
        // The production ledger never emits a broad key for its format-aware rows.
        return evidence.initResults[baseKey] ?: CapabilityState.NOT_TESTED
    }

    /** Effective capability combining advertisement and a recorded init verdict. */
    fun effective(evidence: DeviceEncoderEvidence, width: Int, height: Int, fps: Int): CapabilityState =
        effective(advertised(evidence, width, height, fps), initState(evidence, width, height, fps))

    fun effective(
        evidence: DeviceEncoderEvidence,
        width: Int,
        height: Int,
        fps: Int,
        encoderName: String?,
        bitrateBps: Int,
        iframeSeconds: Int
    ): CapabilityState = effective(advertised(evidence, width, height, fps),
        initState(evidence, width, height, fps, encoderName, bitrateBps, iframeSeconds))

    /**
     * The ladder-facing state of [sustainableVerdict]. Retained for compatibility;
     * the honest distinction lives in the source field of the verdict.
     */
    fun sustainable(
        evidence: DeviceEncoderEvidence,
        width: Int,
        height: Int,
        fps: Int,
        runtime: RuntimeFrameEvidence? = null,
        sustainedMs: Long? = null
    ): CapabilityState = sustainableVerdict(evidence, width, height, fps, runtime, sustainedMs).state

    /**
     * The full sustainable verdict for one exact configuration: the ladder-facing
     * state plus the honest [SustainableVerdict.source] behind it.
     *
     * Decision order, smallest honest claim first:
     * - runtime evidence: a healthy exact-config window (duration >= configured minimum,
     *   frame ratio >= configured minimum, stalls within the configured bound) — required
     *   before any runtime-proven claim.
     * - sustained evidence: a sustained healthy window — requires the configured sustained
     *   duration AND that no contradictory (unhealthy) exact-config runtime window exists.
     * - a real failed init: UNSUPPORTED, never displaced by advertisement.
     * - unreadable/incomplete codec list: UNKNOWN, never promoted.
     * - a real successful init (a stronger claim than advertisement): SUPPORTED,
     *   source = INIT_VERIFIED — never conflated as merely advertised.
     * - advertised/performance-point compatibility: SUPPORTED, but source = ADVERTISED —
     *   never runtime-proven. A contradictory unhealthy runtime window for this exact
     *   configuration is never interpreted as runtime sustainability; the fallback keeps
     *   honest advertisement eligibility (safe first-time startup) only.
     */
    fun sustainableVerdict(
        evidence: DeviceEncoderEvidence,
        width: Int,
        height: Int,
        fps: Int,
        runtime: RuntimeFrameEvidence? = null,
        sustainedMs: Long? = null,
        initResultOverride: CapabilityState? = null
    ): SustainableVerdict {
        // Real frame-production evidence outranks any advertisement. The ledger only
        // returns generation-fresh, exact-config windows; this check refuses anything
        // that does not match the exact configuration or fails to qualify.
        val key = DeviceCapabilityQualification.configKey(width, height, fps)
        val runtimeHealthy = runtime != null && runtime.configKey == key &&
            runtime.windowMs >= DeviceCapabilityQualification.RUNTIME_MIN_WINDOW_MS &&
            (runtime.ratio(fps) ?: 0.0) >= DeviceCapabilityQualification.RUNTIME_MIN_FRAME_RATIO &&
            runtime.stalls <= DeviceCapabilityQualification.RUNTIME_MAX_STALLS
        // A sustained claim is honoured only when no unhealthy exact-key runtime window
        // contradicts it (and no stale/mismatched window is being passed).
        val sustainedHealthy = sustainedMs != null && sustainedMs >= DeviceCapabilityQualification.SUSTAINED_WINDOW_MS &&
            (runtime == null || runtimeHealthy)
        if (sustainedHealthy) return SustainableVerdict(CapabilityState.SUPPORTED, EvidenceSource.SUSTAINED)
        if (runtimeHealthy) return SustainableVerdict(CapabilityState.SUPPORTED, EvidenceSource.RUNTIME_PROVEN)
        val init = initResultOverride ?: initState(evidence, width, height, fps)
        if (init == CapabilityState.UNSUPPORTED) return SustainableVerdict(CapabilityState.UNSUPPORTED, EvidenceSource.UNSUPPORTED)
        // A real successful init is a stronger claim than an advertisement: the
        // verdict must not be conflated as merely advertised.
        if (init == CapabilityState.SUPPORTED) return SustainableVerdict(CapabilityState.SUPPORTED, EvidenceSource.INIT_VERIFIED)
        if (!evidence.codecListReadable) return SustainableVerdict(CapabilityState.UNKNOWN, EvidenceSource.UNKNOWN)
        if (evidence.hardwareAvcEncoders.isEmpty())
            return if (evidence.unclassifiedCodecs)
                SustainableVerdict(CapabilityState.UNKNOWN, EvidenceSource.UNKNOWN)
            else
                SustainableVerdict(CapabilityState.UNSUPPORTED, EvidenceSource.UNSUPPORTED)
        var anySizeSupported = false
        var anyMissing = evidence.unclassifiedCodecs
        for (encoder in evidence.hardwareAvcEncoders) {
            val sizeOk = try { encoder.sizeRate.supports(width, height, fps) } catch (_: RuntimeException) { null }
            if (sizeOk == null) {
                anyMissing = true
                continue
            }
            if (!sizeOk) continue
            anySizeSupported = true
            val perfOk = try { encoder.performancePoint?.supports(width, height, fps) } catch (_: RuntimeException) { null }
            if (perfOk != false) return SustainableVerdict(CapabilityState.SUPPORTED, EvidenceSource.ADVERTISED)
        }
        if (anySizeSupported) return SustainableVerdict(CapabilityState.UNSUPPORTED, EvidenceSource.UNSUPPORTED)
        return if (anyMissing)
            SustainableVerdict(CapabilityState.UNKNOWN, EvidenceSource.UNKNOWN)
        else
            SustainableVerdict(CapabilityState.UNSUPPORTED, EvidenceSource.UNSUPPORTED)
    }

    /** Scope a request to its explicitly named hardware encoder. Exact init
     * rows remain available by codec name; legacy size/rate-only init evidence,
     * runtime evidence and software fallback cannot qualify a different codec. */
    fun scopedToEncoder(evidence: DeviceEncoderEvidence, encoderName: String): DeviceEncoderEvidence {
        if (encoderName.isBlank()) return evidence
        val matches = evidence.hardwareAvcEncoders.filter { it.name == encoderName }
        return evidence.copy(
            hardwareAvcEncoders = matches,
            unclassifiedCodecs = if (matches.isNotEmpty()) false else evidence.unclassifiedCodecs,
            softwareAvcEncoders = emptyList()
        )
    }

    /** Nullable routing adapter: false is reserved for complete negative evidence.
     * A positive is an advertisement only, not proof of simultaneous operation. */
    fun advertisedProfileAnswer(
        evidence: DeviceEncoderEvidence,
        profile: DestinationProfile,
        iframeSeconds: Int = EncoderConfig.DEFAULT_IFRAME_SECONDS
    ): Boolean? {
        val (width, height) = profile.dimensions()
        val snappedFps = DestinationProfileRules.snapFps(profile.fps)
        val scoped = scopedToEncoder(evidence, profile.encoderName)
        val hw = effective(scoped, width, height, snappedFps, profile.encoderName,
            profile.effectiveVideoBitrateKbps() * 1_000, EncoderConfig.iframeOrDefault(iframeSeconds))
        val state = if (profile.encoderName.isBlank() && hw == CapabilityState.UNSUPPORTED &&
            evidence.softwareAvcEncoders.isNotEmpty() && snappedFps <= 30 && width * height <= 1280 * 720
        ) {
            softwareFallback(evidence, width, height, snappedFps)
        } else hw
        return when (state) {
            CapabilityState.SUPPORTED -> true
            CapabilityState.UNSUPPORTED -> false
            CapabilityState.UNKNOWN, CapabilityState.NOT_TESTED -> null
        }
    }

    /**
     * Combines advertisement with a real encoder-init result. A failed init is
     * UNSUPPORTED and a passed init is SUPPORTED. Anything else keeps the advertised state.
     */
    fun effective(
        advertised: CapabilityState,
        initResult: CapabilityState = CapabilityState.NOT_TESTED
    ): CapabilityState = when (initResult) {
        CapabilityState.SUPPORTED -> CapabilityState.SUPPORTED
        CapabilityState.UNSUPPORTED -> CapabilityState.UNSUPPORTED
        CapabilityState.UNKNOWN, CapabilityState.NOT_TESTED -> advertised
    }

    /**
     * Concurrent capacity for [pipelines] encoders at once. Null when only one
     * encoder runs. Never SUPPORTED without a runtime test: an advertised
     * instance limit can only refuse, not prove.
     */
    fun concurrency(evidence: DeviceEncoderEvidence, pipelines: Int): CapabilityState? {
        if (pipelines <= 1) return null
        if (!evidence.codecListReadable) return CapabilityState.UNKNOWN
        if (evidence.hardwareAvcEncoders.isEmpty())
            return if (evidence.unclassifiedCodecs) CapabilityState.UNKNOWN else CapabilityState.UNSUPPORTED
        val ceiling = evidence.advertisedInstanceCeiling()
        // The limit is per codec, not a device-wide total. Distinct advertised
        // codecs might each supply an instance (or might alias the same hardware).
        // Only a single listed codec can prove oversubscription at this stage;
        // the production admission search later checks actual compatible groups.
        if (evidence.hardwareAvcEncoders.size == 1 && ceiling != null && pipelines > ceiling)
            return CapabilityState.UNSUPPORTED
        return CapabilityState.NOT_TESTED
    }
}

/** One destination's requested profile, as the selector sees it. */
data class StreamRequest(
    val destinationId: String,
    val label: String,
    val profile: DestinationProfile
)

/** A bounded AUTO-only ceiling derived from an explicit policy decision
 * (for example a proven encoder/group limit or verified local history). Saved
 * resolution/FPS are preferences in AUTO, not implicit ceilings. */
data class AutomaticSelectionLimits(
    val maxQuality: String? = null,
    val maxFps: Int? = null
) {
    init {
        require(maxQuality == null || maxQuality in DestinationProfileRules.QUALITIES)
        require(maxFps == null || maxFps == 30 || maxFps == 60)
    }

    fun permits(quality: String, fps: Int): Boolean =
        (maxQuality == null || DestinationProfileRules.QUALITIES.indexOf(quality) <= DestinationProfileRules.QUALITIES.indexOf(maxQuality)) &&
            (maxFps == null || fps <= maxFps)
}

/**
 * The outcome for one destination.
 *
 * [requested] is the user's saved profile and is never changed here.
 * [selected] is what will run, or null when the destination is blocked.
 */
data class StreamingSelection(
    val destinationId: String,
    val label: String,
    val mode: StreamingMode,
    val requested: DestinationProfile,
    val selected: DestinationProfile?,
    val requestedText: String,
    val selectedText: String,
    val state: CapabilityState,
    val reason: String
) {
    val blocked: Boolean get() = selected == null

    /** True when the selected output differs from the request's effective selector target. */
    val adjusted: Boolean
        get() {
            val chosen = selected ?: return false
            val requestedBitrateKbps = requested.videoBitrateKbps.takeIf { it > 0 }
                ?: BitratePolicy.defaultBitrate(requested.quality, requested.fps) / 1_000
            val selectedBitrateKbps = chosen.videoBitrateKbps.takeIf { it > 0 }
                ?: BitratePolicy.defaultBitrate(chosen.quality, chosen.fps) / 1_000
            return chosen.quality != requested.quality ||
                chosen.fps != requested.fps ||
                chosen.orientation != requested.orientation ||
                selectedBitrateKbps != requestedBitrateKbps
        }

    /** One line for the UI. Shows requested versus selected only when they differ. */
    fun summaryLine(): String = when {
        selected == null -> "Not startable · $requestedText"
        adjusted -> "Requested $requestedText · Selected $selectedText"
        else -> "Selected $selectedText"
    }
}

/** Configuration-derived demand, not a measured upload or device capacity.
 * Each destination has its own socket even when it shares encoded frames. */
data class SessionResourceEstimate(val destinations: Int, val videoEncoderGroups: Int,
    val encoderPixelsPerSecond: Long, val videoTargetKbps: Long, val audioTargetKbps: Long) {
    val totalMediaTargetKbps: Long get() = videoTargetKbps + audioTargetKbps
    fun summary(): String = "$destinations destination(s) · $videoEncoderGroups video encoder group(s) · " +
        "$encoderPixelsPerSecond encoded pixels/s · $totalMediaTargetKbps kbps combined media targets " +
        "($videoTargetKbps video + $audioTargetKbps audio); per-destination fanout, excludes transport overhead. " +
        "This is configured demand; capacity, destination reachability and sustained device performance are not measured. " +
        "A short upload sample is not destination-specific or sustained, and receiver delivery is unverified."
}

/** The whole session: every destination plus video concurrency and shared-media checks. */
data class StreamingSelectionReport(
    val selections: List<StreamingSelection>,
    /** Null when a single encoder runs. */
    val concurrency: CapabilityState?,
    val concurrencyReason: String?,
    /** A session-wide media constraint such as incompatible shared audio settings. */
    val configurationRefusal: Pair<String, String>? = null,
    /** The reviewed keyframe cadence, used by the same grouping rules as the service. */
    val iframeSeconds: Int = EncoderConfig.DEFAULT_IFRAME_SECONDS
) {
    /** Derived from the actual selected set, so learning/reselection cannot leave
     * a stale resource summary behind. Incomplete selection has no total. */
    val resourceEstimate: SessionResourceEstimate? get() {
        if (selections.isEmpty() || selections.any { it.selected == null } ||
            selections.map { it.destinationId }.distinct().size != selections.size) return null
        val members = selections.map { EncoderGroupPlan.Member(it.destinationId, checkNotNull(it.selected), iframeSeconds) }
        val groups = EncoderGroupPlan.groups(members)
        val pixels = groups.sumOf { group ->
            val profile = group.first().profile
            val (width, height) = profile.dimensions()
            width.toLong() * height * profile.fps
        }
        return SessionResourceEstimate(members.size, groups.size, pixels,
            members.sumOf { it.profile.effectiveVideoBitrateKbps().toLong() },
            members.sumOf { it.profile.audioBitrateKbps.toLong() })
    }

    /** True when nothing blocks the start. UNKNOWN selections still start, and are labelled. */
    val startable: Boolean
        get() = selections.isNotEmpty() &&
            selections.none { it.blocked } &&
            configurationRefusal == null &&
            concurrency != CapabilityState.UNSUPPORTED

    /** The first reason the session cannot start, as (label, reason). Null when startable. */
    fun refusal(): Pair<String, String>? {
        if (selections.isEmpty()) return "Session" to "Select at least one destination."
        selections.firstOrNull { it.blocked }?.let { return it.label to it.reason }
        configurationRefusal?.let { return it }
        if (concurrency == CapabilityState.UNSUPPORTED) {
            return selections.first().label to
                (concurrencyReason ?: "Simultaneous outputs are not supported on this device.")
        }
        return null
    }
}

/** A resolution rung at a frame rate. */
private data class Rung(val quality: String, val fps: Int) {
    val pixels: Int
        get() {
            val (w, h) = DestinationProfileRules.dimensionsOf(quality, false)
            return w * h
        }

    fun dimensions(portrait: Boolean): Pair<Int, Int> = DestinationProfileRules.dimensionsOf(quality, portrait)

    /** Short user label: "2K60" for 1440p, otherwise "1080p60" or "720p30". */
    fun nickname(): String = (if (quality == "1440p") "2K" else quality) + fps
}

private val ALL_RUNGS: List<Rung> = DestinationProfileRules.QUALITIES.flatMap { quality ->
    listOf(30, 60).map { fps -> Rung(quality, fps) }
}

/** True when [rung] is no larger and no faster than [cap]. */
private fun atMost(rung: Rung, cap: Rung): Boolean = rung.pixels <= cap.pixels && rung.fps <= cap.fps

/**
 * Candidates in the order each mode prefers.
 * - AUTO evaluates the full supported ladder; the saved resolution/FPS are not
 *   ceilings. Explicit bitrate ceilings and verified safety limits are applied
 *   separately by [StreamingProfileSelector].
 * - HIGH QUALITY keeps the saved resolution ceiling first, then steps frame rate down.
 * - PERFORMANCE is 30 fps, up to 1080p, for steady pacing.
 * - CUSTOM is the saved value only. It is never searched.
 */
private fun candidatesFor(mode: StreamingMode, requested: Rung): List<Rung> = when (mode) {
    StreamingMode.AUTO -> ALL_RUNGS
        .sortedWith(if (requested.quality == "1440p") {
            // Clarity-first for 2K: if 2K60 is unsupported, keep 2K30 (real
            // 2560x1440 picture) before dropping to an upscaled-looking 1080p60.
            compareByDescending<Rung> { it.pixels }.thenByDescending { it.fps }
        } else {
            compareByDescending<Rung> { it.fps }.thenByDescending { it.pixels }
        })
    StreamingMode.HIGH_QUALITY -> ALL_RUNGS
        .filter { atMost(it, requested) }
        .sortedWith(compareByDescending<Rung> { it.pixels }.thenByDescending { it.fps })
    StreamingMode.PERFORMANCE -> ALL_RUNGS
        .filter { it.fps == 30 && it.quality != "1440p" && atMost(it, requested) }
        .sortedByDescending { it.pixels }
    StreamingMode.CUSTOM -> listOf(requested)
}

/**
 * Bitrate in kbps. An explicit saved value inside the rung's range is kept.
 * Otherwise HIGH QUALITY uses the rung maximum, and the other modes use the rung default.
 */
private fun bitrateKbps(mode: StreamingMode, rung: Rung, explicitKbps: Int): Int {
    val range = BitratePolicy.rangeFor(rung.quality, rung.fps)
    val minKbps = range.minBps / 1000
    val maxKbps = range.maxBps / 1000
    if (explicitKbps > 0) return minOf(explicitKbps, maxKbps).coerceAtLeast(minKbps)
    return if (mode == StreamingMode.HIGH_QUALITY) maxKbps else range.defaultBps / 1000
}

private fun describe(rung: Rung, portrait: Boolean, kbps: Int): String {
    val (w, h) = rung.dimensions(portrait)
    val orientation = if (portrait) "portrait" else "landscape"
    return "${rung.nickname()} $orientation ${w}x$h · $kbps kbps"
}

/** OS-reported constraints, not a measured sustained workload or uplink capacity. */
data class StartupPreflightConditions(
    val lowRamDevice: Boolean? = null,
    val lowMemory: Boolean? = null,
    val thermalStatus: Int? = null,
    val availMemoryBytes: Long? = null,
    val totalMemoryBytes: Long? = null,
    val batteryPercent: Int? = null,
    val batteryTempDeciC: Int? = null,
    val powerSaveMode: Boolean? = null,
    // An estimate or measurement supplied by a trusted caller; null means unknown.
    val estimatedUploadBps: Int? = null,
    // Production may explicitly choose a conservative profile when uplink is unknown.
    val conservativeWhenUploadUnknown: Boolean = false,
    // Derived by selectAll after reserving aggregate per-destination AAC demand.
    val perDestinationVideoBudgetKbps: Int? = null
) {
    fun autoFrameRateLimitReason(): String? = when {
        lowMemory == true -> "Android reports low available memory"
        thermalStatus != null && thermalStatus in 3..6 -> "Android reports severe thermal pressure"
        batteryTempDeciC != null && batteryTempDeciC >= 430 ->
            "Android reports elevated battery temperature (${batteryTempDeciC / 10.0}°C)"
        powerSaveMode == true -> "Android battery saver / power-save mode is active"
        batteryPercent != null && batteryPercent in 1..15 ->
            "Android reports low battery ($batteryPercent%)"
        availMemoryBytes != null && totalMemoryBytes != null && totalMemoryBytes > 0L &&
            availMemoryBytes * 100L / totalMemoryBytes < 12L ->
            "Android reports critically low free RAM (<12%)"
        else -> null
    }

    fun autoResolutionCapQuality(): String? = when {
        thermalStatus != null && thermalStatus in 4..6 -> "720p"
        batteryTempDeciC != null && batteryTempDeciC >= 450 -> "720p"
        lowMemory == true && batteryPercent != null && batteryPercent in 1..10 -> "720p"
        else -> null
    }
}

object StreamingProfileSelector {

    /** Select every destination, then judge the concurrency of the selected set. */
    fun selectAll(
        requests: List<StreamRequest>,
        mode: StreamingMode,
        evidence: DeviceEncoderEvidence,
        conditions: StartupPreflightConditions = StartupPreflightConditions(),
        runtime: Map<String, RuntimeFrameEvidence> = emptyMap(),
        sustained: Map<String, Long> = emptyMap(),
        automaticLimits: Map<String, AutomaticSelectionLimits> = emptyMap(),
        iframeSeconds: Int = EncoderConfig.DEFAULT_IFRAME_SECONDS
    ): StreamingSelectionReport {
        val iframeInterval = EncoderConfig.iframeOrDefault(iframeSeconds)
        val perDestConditions = if (mode == StreamingMode.AUTO && requests.isNotEmpty() &&
            conditions.estimatedUploadBps != null && conditions.estimatedUploadBps > 0
        ) {
            val safeKbps = conditions.estimatedUploadBps.toLong() * 3L / 4_000L
            val audioKbps = requests.sumOf { it.profile.audioBitrateKbps.toLong().coerceAtLeast(0L) }
            val videoKbps = ((safeKbps - audioKbps).coerceAtLeast(0L) / requests.size)
                .coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
            conditions.copy(perDestinationVideoBudgetKbps = videoKbps)
        } else conditions
        val individual = requests.map { req -> selectOne(req.destinationId, req.label, req.profile, mode, evidence,
            perDestConditions, runtime, sustained, automaticLimits[req.destinationId] ?: AutomaticSelectionLimits(), iframeInterval) }
        fun groups(rows: List<StreamingSelection>): List<DestinationProfile> = rows.mapNotNull { selection ->
            selection.selected?.let { EncoderGroupPlan.Member(selection.destinationId, it, iframeInterval) }
        }.groupBy(EncoderGroupPlan::key).values.map { group -> group.first().profile }
        val initialGroups = groups(individual)
        // A single advertised codec instance cannot supply several distinct
        // encoder groups. AUTO may instead try one common lower profile, but
        // only when all non-rate fields (including scene, orientation and audio)
        // already match. The same result is used for review and real routing.
        val afterInstanceResolve = if (mode == StreamingMode.AUTO && individual.none { it.blocked } &&
            CapabilityRules.concurrency(evidence, initialGroups.size) == CapabilityState.UNSUPPORTED)
            commonAutomaticProfile(individual, evidence, perDestConditions, runtime, sustained, iframeInterval) ?: individual
        else individual
        val activeGroups = groups(afterInstanceResolve)
        val selections = if (mode == StreamingMode.AUTO && activeGroups.size > 1 && afterInstanceResolve.none { it.blocked } &&
            afterInstanceResolve.any { it.selected?.fps == 60 } &&
            exceedsMultiEncoderSustainableBudget(activeGroups, evidence)
        ) {
            requests.map { req ->
                val orig = afterInstanceResolve.first { it.destinationId == req.destinationId }
                val prior = orig.selected
                if (prior == null || prior.fps != 60) return@map orig
                val stepped = selectOne(req.destinationId, req.label, req.profile, mode, evidence,
                    perDestConditions, runtime, sustained, AutomaticSelectionLimits(
                        maxQuality = prior.quality, maxFps = 30), iframeInterval)
                if (stepped.selected == null) orig
                else orig.copy(
                    selected = stepped.selected,
                    selectedText = stepped.selectedText,
                    state = stepped.state,
                    reason = "Smart Auto capped simultaneous independent encoders to 30 fps (${stepped.selected.quality}30) because an aggregate pixel-rate heuristic exceeds advertised performance points. Concurrent sustained performance is not measured; your saved profile is unchanged."
                )
            }
        } else afterInstanceResolve
        val groupCount = groups(selections).size
        val concurrency = CapabilityRules.concurrency(evidence, groupCount)
        val reason = when (concurrency) {
            CapabilityState.UNSUPPORTED ->
                "The selected output groups need $groupCount encoders at the same time, but this device " +
                    "advertises ${evidence.advertisedInstanceCeiling() ?: 0} hardware encoder instance(s). " +
                    "Nothing was lowered. Use one output profile for every selected destination, " +
                    "or stream them in separate sessions."
            CapabilityState.NOT_TESTED ->
                "Different output groups run on separate encoders. Running them together has not been " +
                    "tested on this device."
            CapabilityState.UNKNOWN ->
                "This device's encoder list could not be read, so running different output groups " +
                    "together is unverified."
            CapabilityState.SUPPORTED, null -> null
        }
        val configurationRefusal = if (selections.isNotEmpty() && selections.none { it.blocked }) {
            MediaExecutionConfig.problem(selections.map {
                MediaExecutionConfig.Output(it.label, checkNotNull(it.selected))
            }, independent = true)?.let { "Output configuration" to it }
        } else null
        return StreamingSelectionReport(selections, concurrency, reason, configurationRefusal, iframeInterval)
    }

    /** Resolve a proven instance-count conflict without changing destination,
     * orientation, scene, audio, framing or any explicit bitrate ceiling.
     * A common configuration is an OS advertisement, never a sustained-load
     * or network-capacity qualification. CUSTOM never enters this path. */
    private fun commonAutomaticProfile(rows: List<StreamingSelection>, evidence: DeviceEncoderEvidence,
        conditions: StartupPreflightConditions, runtime: Map<String, RuntimeFrameEvidence> = emptyMap(),
        sustained: Map<String, Long> = emptyMap(), iframeSeconds: Int): List<StreamingSelection>? {
        if (rows.size < 2) return null
        val profiles = rows.map { it.selected ?: return null }
        // RootEncoder's shared path does not honour a named encoder.
        if (profiles.any { it.encoderName.isNotBlank() }) return null
        fun nonRate(profile: DestinationProfile) = profile.copy(quality = "720p", fps = 30, videoBitrateKbps = 0)
        if (profiles.any { nonRate(it) != nonRate(profiles.first()) }) return null
        val quality = profiles.minByOrNull { DestinationProfileRules.QUALITIES.indexOf(it.quality) }?.quality ?: return null
        val fps = profiles.minOf { it.fps }
        val ceiling = profiles.minOf { it.effectiveVideoBitrateKbps() }
        val commonRequest = profiles.first().copy(quality = quality, fps = fps, videoBitrateKbps = ceiling)
        val candidate = selectOne(rows.first().destinationId, rows.first().label, commonRequest,
            StreamingMode.AUTO, evidence, conditions, runtime, sustained,
            AutomaticSelectionLimits(maxQuality = quality, maxFps = fps), iframeSeconds)
        val selected = candidate.selected ?: return null
        // A common rung must remain within every already-selected profile and
        // each user's explicit ceiling. Refuse rather than invent a legal rate.
        if (profiles.any {
                DestinationProfileRules.QUALITIES.indexOf(selected.quality) > DestinationProfileRules.QUALITIES.indexOf(it.quality) ||
                    selected.fps > it.fps || selected.effectiveVideoBitrateKbps() > it.effectiveVideoBitrateKbps()
            } || rows.any { it.requested.videoBitrateKbps > 0 && selected.effectiveVideoBitrateKbps() > it.requested.videoBitrateKbps }) return null
        return rows.map { row -> row.copy(selected = selected, selectedText = candidate.selectedText, state = candidate.state,
            reason = "Smart Auto selected a shared ${selected.quality}${selected.fps} encoder at " +
                "${selected.effectiveVideoBitrateKbps()} kbps for all selected destinations because the selected groups exceed Android's advertised encoder instance limit. " +
                "Saved profiles, orientation, scenes, audio and destinations are unchanged; sustained performance and network capacity are not measured.") }
    }

    private fun exceedsMultiEncoderSustainableBudget(
        groups: List<DestinationProfile>,
        evidence: DeviceEncoderEvidence
    ): Boolean {
        if (groups.size <= 1) return false
        if (evidence.hardwareAvcEncoders.isEmpty() || evidence.hardwareAvcEncoders.all { it.performancePoint == null }) {
            return false
        }
        val totalPixelsPerSecond = groups.sumOf { profile ->
            val (w, h) = profile.dimensions()
            w.toLong() * h * DestinationProfileRules.snapFps(profile.fps)
        }
        val maxGroup = groups.maxByOrNull { profile ->
            val (w, h) = profile.dimensions()
            w * h
        } ?: return false
        val (maxW, maxH) = maxGroup.dimensions()
        val area = (maxW.toLong() * maxH).coerceAtLeast(1L)
        val equivalentFps = ((totalPixelsPerSecond + area - 1L) / area).toInt().coerceAtLeast(30)
        val anyCoversAggregate = evidence.hardwareAvcEncoders.any { encoder ->
            val pp = encoder.performancePoint ?: return@any true
            try { pp.supports(maxW, maxH, equivalentFps) != false } catch (_: RuntimeException) { true }
        }
        return !anyCoversAggregate
    }

    /** Select the configuration for one destination in one mode. Never changes [requested]. */
    fun selectOne(
        destinationId: String,
        label: String,
        requested: DestinationProfile,
        mode: StreamingMode,
        evidence: DeviceEncoderEvidence,
        conditions: StartupPreflightConditions = StartupPreflightConditions(),
        runtime: Map<String, RuntimeFrameEvidence> = emptyMap(),
        sustained: Map<String, Long> = emptyMap(),
        automaticLimits: AutomaticSelectionLimits = AutomaticSelectionLimits(),
        iframeSeconds: Int = EncoderConfig.DEFAULT_IFRAME_SECONDS
    ): StreamingSelection {
        // runtime/sustained are session-scoped evidence from the live engine's
        // per-group recovery controllers. The pre-GO LIVE review path passes empty
        // maps honestly (no session exists yet); the harness supplies real ones.
        // Empty maps keep every rung at advertisement/init tier — never fabricated.
        val requestedRung = Rung(requested.quality, DestinationProfileRules.snapFps(requested.fps))
        val portrait = requested.orientation == OutputOrientation.PORTRAIT
        val requestedKbps = if (requested.videoBitrateKbps > 0) {
            requested.videoBitrateKbps
        } else {
            BitratePolicy.defaultBitrate(requested.quality, requestedRung.fps) / 1000
        }
        val requestedText = describe(requestedRung, portrait, requestedKbps)

        val requestEvidence = CapabilityRules.scopedToEncoder(evidence, requested.encoderName)
        val requestRuntime = if (requested.encoderName.isBlank()) runtime else emptyMap()
        val requestSustained = if (requested.encoderName.isBlank()) sustained else emptyMap()

        fun blocked(reason: String): StreamingSelection = StreamingSelection(
            destinationId = destinationId,
            label = label,
            mode = mode,
            requested = requested,
            selected = null,
            requestedText = requestedText,
            selectedText = "not selected",
            state = CapabilityState.UNSUPPORTED,
            reason = reason
        )

        DestinationProfileRules.validate(requested)?.let { return blocked(it) }
        if (requested.fps != 30 && requested.fps != 60) return blocked("Frame rate must be 30 or 60 for $label (saved ${requested.fps}). Your saved value was not changed.")

        if (mode == StreamingMode.CUSTOM) {
            val customInitBitrateBps = requestedKbps * 1_000
            return selectCustom(destinationId, label, requested, requestedRung, portrait, requestedText) { rung ->
                val (w, h) = rung.dimensions(portrait)
                CapabilityRules.effective(
                    CapabilityRules.advertised(requestEvidence, w, h, rung.fps),
                    CapabilityRules.initState(requestEvidence, w, h, rung.fps,
                        requested.encoderName, customInitBitrateBps, EncoderConfig.iframeOrDefault(iframeSeconds))
                )
            }
        }

        val unknownUpload = mode == StreamingMode.AUTO && conditions.conservativeWhenUploadUnknown &&
            (conditions.estimatedUploadBps == null || conditions.estimatedUploadBps <= 0)
        val limitReason = if (mode == StreamingMode.AUTO) conditions.autoFrameRateLimitReason() else null
        val qualityCap = if (mode == StreamingMode.AUTO) conditions.autoResolutionCapQuality() else null
        val uploadSafeKbps = if (mode == StreamingMode.AUTO) {
            conditions.perDestinationVideoBudgetKbps ?: conditions.estimatedUploadBps?.takeIf { it > 0 }?.let {
                (it.toLong() * 3L / 4_000L - requested.audioBitrateKbps.coerceAtLeast(0)).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
            } ?: if (unknownUpload) 2_000 else null
        } else null
        if (uploadSafeKbps != null && uploadSafeKbps <= 0) {
            return blocked("The estimated upload safety budget cannot cover all audio and a positive video allocation. No destination was started; increase capacity or adjust the session.")
        }
        val effectiveCeilingKbps = when {
            requested.videoBitrateKbps > 0 && uploadSafeKbps != null -> minOf(requested.videoBitrateKbps, uploadSafeKbps)
            requested.videoBitrateKbps > 0 -> requested.videoBitrateKbps
            uploadSafeKbps != null -> uploadSafeKbps
            else -> 0
        }
        val iframeInterval = EncoderConfig.iframeOrDefault(iframeSeconds)
        fun exactInitStateFor(rung: Rung): CapabilityState {
            val (w, h) = rung.dimensions(portrait)
            val targetBitrateBps = bitrateKbps(mode, rung, effectiveCeilingKbps) * 1_000
            return CapabilityRules.initState(requestEvidence, w, h, rung.fps,
                requested.encoderName, targetBitrateBps, iframeInterval)
        }
        fun sustainableVerdictOf(rung: Rung): SustainableVerdict {
            val (w, h) = rung.dimensions(portrait)
            val key = DeviceCapabilityQualification.configKey(w, h, rung.fps)
            val verdict = CapabilityRules.sustainableVerdict(
                requestEvidence, w, h, rung.fps, requestRuntime[key], requestSustained[key],
                initResultOverride = exactInitStateFor(rung))
            // Software AVC fallback stays honest: an advertised hardware refusal is
            // never silently upgraded to runtime-proven. A named codec is exact and
            // may not silently fall back to a different software encoder.
            if (verdict.state == CapabilityState.UNSUPPORTED && mode == StreamingMode.AUTO &&
                requested.encoderName.isBlank() && evidence.softwareAvcEncoders.isNotEmpty()) {
                val fallback = CapabilityRules.softwareFallback(evidence, w, h, rung.fps)
                if (fallback == CapabilityState.SUPPORTED) return SustainableVerdict(CapabilityState.SUPPORTED, EvidenceSource.ADVERTISED)
                if (fallback == CapabilityState.UNKNOWN) return SustainableVerdict(CapabilityState.UNKNOWN, EvidenceSource.UNKNOWN)
            }
            return verdict
        }
        fun stateOf(rung: Rung): CapabilityState {
            if (mode == StreamingMode.AUTO) return sustainableVerdictOf(rung).state
            val (w, h) = rung.dimensions(portrait)
            return CapabilityRules.effective(CapabilityRules.advertised(requestEvidence, w, h, rung.fps),
                exactInitStateFor(rung))
        }
        fun sustainableStateOf(rung: Rung): CapabilityState = sustainableVerdictOf(rung).state

        val ladder = candidatesFor(mode, requestedRung).filter {
            (mode != StreamingMode.AUTO || automaticLimits.permits(it.quality, it.fps)) &&
                (limitReason == null || it.fps <= 30) &&
                (!unknownUpload || (it.fps <= 30 && it.quality == "720p")) &&
                (qualityCap == null || DestinationProfileRules.QUALITIES.indexOf(it.quality) <= DestinationProfileRules.QUALITIES.indexOf(qualityCap)) &&
                (effectiveCeilingKbps <= 0 || BitratePolicy.rangeFor(it.quality, it.fps).minBps / 1000 <= effectiveCeilingKbps)
        }
        if (ladder.isEmpty()) return blocked("The saved bitrate ceiling is below the minimum for every available output profile. Increase the ceiling or choose Custom settings.")
        val states = ladder.map { it to stateOf(it) }
        // Smart Auto must never promote a rung merely because the ladder's first
        // advertised candidate exists: empirically runtime-proven or sustained-evidence
        // rungs are preferred first, then init-verified, and only then advertised-only
        // candidates (safe first-time startup). A contradictory unhealthy runtime
        // window for the requested rung never wins as "sustainable".
        val sustainableChosen = if (mode == StreamingMode.AUTO) {
            val verdicts = ladder.map { it to sustainableVerdictOf(it) }
            val empirical = verdicts.firstOrNull {
                it.second.source == EvidenceSource.RUNTIME_PROVEN || it.second.source == EvidenceSource.SUSTAINED
            }
            if (empirical != null) empirical.first to CapabilityState.SUPPORTED
            else {
                val initVerified = verdicts.firstOrNull { it.second.source == EvidenceSource.INIT_VERIFIED }
                if (initVerified != null) initVerified.first to CapabilityState.SUPPORTED
                else {
                    val advertised = verdicts.firstOrNull {
                        it.second.source == EvidenceSource.ADVERTISED && it.second.state == CapabilityState.SUPPORTED
                    }
                    advertised?.first?.let { it to CapabilityState.SUPPORTED }
                }
            }
        } else null
        val chosen = sustainableChosen
            ?: states.firstOrNull { it.second == CapabilityState.SUPPORTED }
            ?: states.firstOrNull { it.second == CapabilityState.UNKNOWN }
            ?: return blocked(
                "No hardware encoder setting up to ${requestedRung.nickname()} is advertised on this " +
                    "device. Nothing was started or lowered. Choose a lower resolution or frame rate " +
                    "for $label."
            )
        val (rung, state) = chosen
        val chosenSource = if (mode == StreamingMode.AUTO) sustainableVerdictOf(rung).source else null
        val chosenKey = DeviceCapabilityQualification.configKey(rung.dimensions(portrait).first, rung.dimensions(portrait).second, rung.fps)
        val chosenRuntime = requestRuntime[chosenKey]
        val kbps = bitrateKbps(mode, rung, effectiveCeilingKbps)
        val selected = requested.copy(quality = rung.quality, fps = rung.fps, videoBitrateKbps = kbps)
        val requestedState = stateOf(requestedRung)
        val (requestedWidth, requestedHeight) = requestedRung.dimensions(portrait)
        val requestedAdvertised = CapabilityRules.advertised(
            requestEvidence, requestedWidth, requestedHeight, requestedRung.fps)
        val requestedInitFailed = exactInitStateFor(requestedRung) == CapabilityState.UNSUPPORTED
        val requestedPerformancePointDenied = !requestedInitFailed && requestEvidence.hardwareAvcEncoders.any { encoder ->
            val sizeSupported = try {
                encoder.sizeRate.supports(requestedWidth, requestedHeight, requestedRung.fps)
            } catch (_: RuntimeException) {
                null
            }
            val performancePoint = try {
                encoder.performancePoint?.supports(requestedWidth, requestedHeight, requestedRung.fps)
            } catch (_: RuntimeException) {
                null
            }
            sizeSupported == true && performancePoint == false
        }
        val perfPointSteppedDown = mode == StreamingMode.AUTO && rung != requestedRung &&
            requestedAdvertised == CapabilityState.SUPPORTED && requestedPerformancePointDenied &&
            sustainableStateOf(requestedRung) == CapabilityState.UNSUPPORTED
        val usesMoreThanPreference = rung.pixels > requestedRung.pixels || rung.fps > requestedRung.fps
        return StreamingSelection(
            destinationId = destinationId,
            label = label,
            mode = mode,
            requested = requested,
            selected = selected,
            requestedText = requestedText,
            selectedText = describe(rung, portrait, kbps),
            state = state,
            reason = if (unknownUpload) {
                "Upload capacity is unknown; Smart Auto selected a conservative ${rung.nickname()} at $kbps kbps video per destination. " +
                    "This is a policy target, not a measured capacity or a guarantee of delivery; saved profiles and destinations are unchanged."
            } else if (limitReason != null && (requestedRung.fps > 30 || (qualityCap != null && rung.quality != requestedRung.quality))) {
                "$limitReason; Auto starts at no more than 30 fps. " +
                    "Selected ${rung.nickname()} (${evidenceLabel(chosenSource)}); " +
                    "your saved ${requestedRung.nickname()} is unchanged. Sustainable performance and network capacity are not yet measured."
            } else if (mode == StreamingMode.AUTO && usesMoreThanPreference) {
                val uploadNote = uploadSafeKbps?.let {
                    " A separate $it kbps per-destination video safety budget applies; it is an estimate or policy target, not a delivery guarantee."
                }.orEmpty()
                "Smart Auto selected ${rung.nickname()} from the full profile ladder; saved ${requestedRung.nickname()} is a preference, not a resolution or frame-rate ceiling. " +
                    "This choice is ${evidenceLabel(chosenSource)}; sustained device performance and destination-specific upload capacity are not yet measured at start.$uploadNote Your saved profile is unchanged."
            } else if (uploadSafeKbps != null && (rung != requestedRung || kbps < requestedKbps)) {
                "Smart Auto used 75% of the short upload sample as an aggregate session budget, reserved AAC for every selected output, then selected ${rung.nickname()} at $kbps kbps video per destination (ceiling $uploadSafeKbps kbps). " +
                    "The lower of two samples is not destination-specific or sustained, and is not a guarantee of delivery. Your saved ${requestedRung.nickname()} is unchanged."
            } else if (mode == StreamingMode.AUTO && rung != requestedRung && requestedInitFailed) {
                "A recorded encoder initialization failed for the exact requested ${requestedRung.nickname()} configuration. " +
                    "Smart Auto is using ${rung.nickname()} (${evidenceLabel(chosenSource)}); the saved profile is unchanged. " +
                    "Sustained device performance and destination-specific upload capacity are not measured at startup."
            } else if (perfPointSteppedDown) {
                "${requestedRung.nickname()} exceeds this encoder's advertised real-time performance points. " +
                    "Using ${rung.nickname()}, ${evidenceLabel(chosenSource)}; sustained performance is not yet measured. Your saved ${requestedRung.nickname()} is unchanged."
            } else reasonFor(mode, requestedRung, rung, state, requestedState, chosenSource, chosenRuntime)
        )
    }

    /** CUSTOM validates the saved values exactly. Nothing is rewritten. */
    private fun selectCustom(
        destinationId: String,
        label: String,
        requested: DestinationProfile,
        rung: Rung,
        portrait: Boolean,
        requestedText: String,
        stateOf: (Rung) -> CapabilityState
    ): StreamingSelection {
        fun blocked(reason: String): StreamingSelection = StreamingSelection(
            destinationId = destinationId,
            label = label,
            mode = StreamingMode.CUSTOM,
            requested = requested,
            selected = null,
            requestedText = requestedText,
            selectedText = "not selected",
            state = CapabilityState.UNSUPPORTED,
            reason = reason
        )

        if (requested.fps != 30 && requested.fps != 60) {
            return blocked("Frame rate must be 30 or 60 for $label (saved ${requested.fps}). Your saved value was not changed.")
        }
        val range = BitratePolicy.rangeFor(rung.quality, rung.fps)
        val minKbps = range.minBps / 1000
        val maxKbps = range.maxBps / 1000
        val explicit = requested.videoBitrateKbps
        if (explicit > 0 && explicit !in minKbps..maxKbps) {
            return blocked(
                "Video bitrate $explicit kbps is outside $minKbps–$maxKbps kbps for ${rung.nickname()}. " +
                    "Closest allowed: ${explicit.coerceIn(minKbps, maxKbps)} kbps. " +
                    "Your saved value was not changed."
            )
        }
        val state = stateOf(rung)
        if (state == CapabilityState.UNSUPPORTED) {
            val alternative = candidatesFor(StreamingMode.AUTO, rung)
                .firstOrNull { stateOf(it) == CapabilityState.SUPPORTED }
            val tail = if (alternative != null) {
                "Closest compatible setting: ${alternative.nickname()}."
            } else {
                "No compatible setting was found."
            }
            return blocked(
                "${rung.nickname()} is not advertised by this device's encoder for $label. " +
                    "$tail Your saved values were not changed."
            )
        }
        val kbps = if (explicit > 0) explicit else range.defaultBps / 1000
        val reason = if (state == CapabilityState.SUPPORTED) {
            "Custom: your values run as saved. The device advertises ${rung.nickname()} for one stream; " +
                "the encoder confirms it when you go live."
        } else {
            "Custom: ${rung.nickname()} is not verified on this device. It is tested when you go live."
        }
        return StreamingSelection(
            destinationId = destinationId,
            label = label,
            mode = StreamingMode.CUSTOM,
            requested = requested,
            selected = requested.copy(videoBitrateKbps = kbps),
            requestedText = requestedText,
            selectedText = describe(rung, portrait, kbps),
            state = state,
            reason = reason
        )
    }

    /** Honest one-word label for the source behind a verdict. Never hides that an
     * advertised rung is not runtime-proven. */
    private fun evidenceLabel(source: EvidenceSource?): String = when (source) {
        EvidenceSource.RUNTIME_PROVEN -> "runtime-proven"
        EvidenceSource.SUSTAINED -> "sustained-local"
        EvidenceSource.INIT_VERIFIED -> "init-verified"
        EvidenceSource.ADVERTISED -> "advertised, not runtime-proven"
        else -> "unverified"
    }

    private fun reasonFor(
        mode: StreamingMode,
        requestedRung: Rung,
        chosen: Rung,
        state: CapabilityState,
        requestedState: CapabilityState,
        source: EvidenceSource? = null,
        chosenRuntime: RuntimeFrameEvidence? = null
    ): String {
        val req = requestedRung.nickname()
        val pick = chosen.nickname()
        if (chosen == requestedRung) {
            return if (state == CapabilityState.SUPPORTED) {
                // Contradictory exact-config evidence is named explicitly: advertised
                // eligibility is never described as runtime-proven.
                if (source == EvidenceSource.ADVERTISED && chosenRuntime != null) {
                    "Your device advertises $pick for one stream, but an unhealthy runtime window at this exact configuration was observed — this is not runtime-proven. " +
                        "Encoder initialization is checked when you go live; sustained device performance and destination-specific upload capacity are not measured at startup."
                } else when (source) {
                    EvidenceSource.RUNTIME_PROVEN ->
                        "$pick is runtime-proven on this device: real encoded frames produced over the observed window. Encoder initialization and sustained device performance are still checked when you go live."
                    EvidenceSource.SUSTAINED ->
                        "$pick has sustained local runtime evidence on this device — real encoded output held over the observed sustained window. Current sustained device performance, destination-specific upload capacity and receiver delivery are not measured."
                    EvidenceSource.INIT_VERIFIED ->
                        "$pick is init-verified on this device: a real encoder initialized it. No runtime window has been observed yet; sustained performance is not yet measured."
                    else ->
                        "Your device advertises $pick for one stream. Encoder initialization is checked when you go live; sustained device performance and destination-specific upload capacity are not measured at startup."
                }
            } else {
                "$pick is not verified on this device: nothing reports it either way. " +
                    "It is tested when you go live."
            }
        }
        val usesMoreThanPreference = chosen.pixels > requestedRung.pixels || chosen.fps > requestedRung.fps
        if (mode == StreamingMode.AUTO && usesMoreThanPreference) {
            val evidenceText = if (state == CapabilityState.SUPPORTED) evidenceLabel(source)
                else "unverified"
            return "Smart Auto selected $pick from the full profile ladder; saved $req is a preference, not a resolution or frame-rate ceiling. " +
                "This choice is $evidenceText; sustained device performance and destination-specific upload capacity are not measured at start. Your saved profile is unchanged."
        }
        val why = when {
            mode == StreamingMode.PERFORMANCE -> "Performance mode keeps 30 fps and up to 1080p for steady pacing."
            requestedState == CapabilityState.UNSUPPORTED -> "$req is not advertised by this device's selected encoder."
            requestedState == CapabilityState.UNKNOWN || requestedState == CapabilityState.NOT_TESTED -> "$req is not verified on this device."
            mode == StreamingMode.AUTO && source == EvidenceSource.RUNTIME_PROVEN -> "Recent local output evidence favors $pick over the saved $req; it is not a capacity guarantee."
            mode == StreamingMode.AUTO && source == EvidenceSource.SUSTAINED -> "A prior sustained local window favors $pick over the saved $req; current conditions can differ."
            mode == StreamingMode.AUTO && requestedState == CapabilityState.SUPPORTED -> "A verified profile limit constrained the Smart Auto search from $req."
            else -> "$req was not selected by this mode's profile policy."
        }
        val verdict = if (state == CapabilityState.SUPPORTED) {
            "Using $pick, the best eligible ${evidenceLabel(source)} setting."
        } else {
            "Using $pick, which is not verified on this device."
        }
        return "$why $verdict Your saved $req is unchanged."
    }
}
