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

/** The four user-facing streaming modes. Each destination keeps its own saved profile. */
enum class StreamingMode(val label: String) {
    AUTO("Auto (Recommended)"),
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
    val maxInstances: Int?
)

/** What the device says about its hardware H.264 encoders. Read per process, not a guarantee. */
data class DeviceEncoderEvidence(
    /** False when the platform codec list could not be read at all. */
    val codecListReadable: Boolean,
    val hardwareAvcEncoders: List<AvcEncoderFacts>
) {
    /** Best advertised instance count, or null when any encoder does not report one. */
    fun advertisedInstanceCeiling(): Int? {
        if (hardwareAvcEncoders.isEmpty()) return null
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
        if (evidence.hardwareAvcEncoders.isEmpty()) return CapabilityState.UNSUPPORTED
        var anyMissing = false
        for (encoder in evidence.hardwareAvcEncoders) {
            val answer = encoder.sizeRate.supports(width, height, fps)
            if (answer == true) return CapabilityState.SUPPORTED
            if (answer == null) anyMissing = true
        }
        return if (anyMissing) CapabilityState.UNKNOWN else CapabilityState.UNSUPPORTED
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
        if (evidence.hardwareAvcEncoders.isEmpty()) return CapabilityState.UNSUPPORTED
        val ceiling = evidence.advertisedInstanceCeiling()
        if (ceiling != null && pipelines > ceiling) return CapabilityState.UNSUPPORTED
        return CapabilityState.NOT_TESTED
    }
}

/** One destination's requested profile, as the selector sees it. */
data class StreamRequest(
    val destinationId: String,
    val label: String,
    val profile: DestinationProfile
)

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

    /** True when resolution, frame rate or orientation differ from the request. */
    val adjusted: Boolean
        get() {
            val chosen = selected ?: return false
            return chosen.quality != requested.quality ||
                chosen.fps != requested.fps ||
                chosen.orientation != requested.orientation
        }

    /** One line for the UI. Shows requested versus selected only when they differ. */
    fun summaryLine(): String = when {
        selected == null -> "Not startable · $requestedText"
        adjusted -> "Requested $requestedText · Selected $selectedText"
        else -> "Selected $selectedText"
    }
}

/** The whole session: every destination plus the concurrency verdict. */
data class StreamingSelectionReport(
    val selections: List<StreamingSelection>,
    /** Null when a single encoder runs. */
    val concurrency: CapabilityState?,
    val concurrencyReason: String?
) {
    /** True when nothing blocks the start. UNKNOWN selections still start, and are labelled. */
    val startable: Boolean
        get() = selections.isNotEmpty() &&
            selections.none { it.blocked } &&
            concurrency != CapabilityState.UNSUPPORTED

    /** The first reason the session cannot start, as (label, reason). Null when startable. */
    fun refusal(): Pair<String, String>? {
        if (selections.isEmpty()) return "Session" to "Select at least one destination."
        selections.firstOrNull { it.blocked }?.let { return it.label to it.reason }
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
 * Candidates in the order each mode prefers. None is above the saved request.
 * - AUTO keeps the requested frame rate first, then steps resolution down.
 * - HIGH QUALITY keeps resolution first, then steps frame rate down.
 * - PERFORMANCE is 30 fps, up to 1080p, for steady pacing.
 * - CUSTOM is the saved value only. It is never searched.
 */
private fun candidatesFor(mode: StreamingMode, requested: Rung): List<Rung> = when (mode) {
    StreamingMode.AUTO -> ALL_RUNGS
        .filter { atMost(it, requested) }
        .sortedWith(compareByDescending<Rung> { it.fps }.thenByDescending { it.pixels })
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
    if (explicitKbps in minKbps..maxKbps) return explicitKbps
    return if (mode == StreamingMode.HIGH_QUALITY) maxKbps else range.defaultBps / 1000
}

private fun describe(rung: Rung, portrait: Boolean, kbps: Int): String {
    val (w, h) = rung.dimensions(portrait)
    val orientation = if (portrait) "portrait" else "landscape"
    return "${rung.nickname()} $orientation ${w}x$h · $kbps kbps"
}

object StreamingProfileSelector {

    /** Select every destination, then judge the concurrency of the selected set. */
    fun selectAll(
        requests: List<StreamRequest>,
        mode: StreamingMode,
        evidence: DeviceEncoderEvidence,
        lastUplinkKbps: Int = 0
    ): StreamingSelectionReport {
        val selections = requests.map {
            selectOne(it.destinationId, it.label, it.profile, mode, evidence, lastUplinkKbps)
        }
        val chosen = selections.mapNotNull { it.selected }
        // Two destinations that render differently each need their own encoder,
        // using the same rule the router uses.
        val separate = chosen.any { a -> chosen.any { b -> !DualOutputPlan.sameRendering(a, b) } }
        val concurrency = if (separate) CapabilityRules.concurrency(evidence, chosen.size) else null
        val reason = when (concurrency) {
            CapabilityState.UNSUPPORTED ->
                "Two different outputs need ${chosen.size} encoders at the same time, but this device " +
                    "advertises ${evidence.advertisedInstanceCeiling() ?: 0} hardware encoder instance(s). " +
                    "Nothing was lowered. Use one output profile for every selected destination, " +
                    "or stream them in separate sessions."
            CapabilityState.NOT_TESTED ->
                "Two different outputs run on separate encoders. Running them together has not been " +
                    "tested on this device."
            CapabilityState.UNKNOWN ->
                "This device's encoder list could not be read, so running two different outputs " +
                    "together is unverified."
            CapabilityState.SUPPORTED, null -> null
        }
        return StreamingSelectionReport(selections, concurrency, reason)
    }

    /**
     * Select the configuration for one destination in one mode. Never
     * changes [requested]. [lastUplinkKbps] is the network memory from the
     * previous session (0 = unknown): the selection still prefers what the
     * device advertises, but it will not open above what the uplink
     * demonstrably carried last time when a lower advertised rung fits
     * (see [NetworkMemory.capKbps]). CUSTOM ignores it — the user's saved
     * values run exactly as saved, and the runtime governor adapts.
     */
    fun selectOne(
        destinationId: String,
        label: String,
        requested: DestinationProfile,
        mode: StreamingMode,
        evidence: DeviceEncoderEvidence,
        lastUplinkKbps: Int = 0
    ): StreamingSelection {
        val requestedRung = Rung(requested.quality, DestinationProfileRules.snapFps(requested.fps))
        val portrait = requested.orientation == OutputOrientation.PORTRAIT
        val requestedKbps = if (requested.videoBitrateKbps > 0) {
            requested.videoBitrateKbps
        } else {
            BitratePolicy.defaultBitrate(requested.quality, requestedRung.fps) / 1000
        }
        val requestedText = describe(requestedRung, portrait, requestedKbps)

        fun stateOf(rung: Rung): CapabilityState {
            val (w, h) = rung.dimensions(portrait)
            return CapabilityRules.advertised(evidence, w, h, rung.fps)
        }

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

        if (mode == StreamingMode.CUSTOM) {
            return selectCustom(destinationId, label, requested, requestedRung, portrait, requestedText, ::stateOf)
        }

        val ladder = candidatesFor(mode, requestedRung)
        val states = ladder.map { it to stateOf(it) }
        val capKbps = NetworkMemory.capKbps(lastUplinkKbps)
        fun fitsCap(rung: Rung): Boolean =
            BitratePolicy.rangeFor(rung.quality, rung.fps).minBps / 1000 <= capKbps
        // Capability first, then the network memory: the highest advertised
        // rung whose minimum the uplink can carry; a top rung above the cap
        // is only kept when no lower advertised rung fits either — and in
        // that case the cheapest rung runs below its preferred minimum,
        // because a live stream beats a perfect one that never starts.
        val chosen = states.firstOrNull { (rung, state) ->
            state == CapabilityState.SUPPORTED && fitsCap(rung)
        } ?: states.firstOrNull { (rung, state) ->
            state == CapabilityState.UNKNOWN && fitsCap(rung)
        } ?: states.firstOrNull { (rung, state) ->
            state == CapabilityState.SUPPORTED
        } ?: states.firstOrNull { (rung, state) ->
            state == CapabilityState.UNKNOWN
        } ?: return blocked(
            "No hardware encoder setting up to ${requestedRung.nickname()} is advertised on this " +
                "device. Nothing was started or lowered. Choose a lower resolution or frame rate " +
                "for $label."
        )
        val (rung, state) = chosen
        val range = BitratePolicy.rangeFor(rung.quality, rung.fps)
        // The cap lowers the bitrate INSIDE the profile's safe range (the
        // prepare-time clamp stays the authority). When the cap cannot even
        // reach the range minimum, the selection starts at the minimum and
        // the runtime governor — whose floor now reaches the global minimum
        // — descends to what the network actually carries.
        val kbps = bitrateKbps(mode, rung, requested.videoBitrateKbps)
            .coerceAtMost(maxOf(capKbps, range.minBps / 1000))
            .coerceAtLeast(range.minBps / 1000)
        val networkLimited = lastUplinkKbps > 0 &&
            (kbps < range.defaultBps / 1000 || !fitsCap(rung) ||
                states.firstOrNull()?.first?.let { it != rung } == true)
        val networkNote = if (networkLimited) {
            val capped = if (!fitsCap(rung)) {
                " No rung's minimum fits the measured upload, so ${rung.nickname()} starts at its " +
                    "${range.minBps / 1000} kbps minimum and Auto bitrate descends to what the network carries."
            } else ""
            " Last session measured ~$lastUplinkKbps kbps upload, so the start is capped to " +
                "$kbps kbps; Auto bitrate keeps adapting while you stream.$capped"
        } else ""
        val selected = requested.copy(quality = rung.quality, fps = rung.fps, videoBitrateKbps = kbps)
        val topState = states.firstOrNull()?.second ?: CapabilityState.UNKNOWN
        return StreamingSelection(
            destinationId = destinationId,
            label = label,
            mode = mode,
            requested = requested,
            selected = selected,
            requestedText = requestedText,
            selectedText = describe(rung, portrait, kbps),
            state = state,
            reason = reasonFor(mode, requestedRung, rung, state, topState) + networkNote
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

    private fun reasonFor(
        mode: StreamingMode,
        requestedRung: Rung,
        chosen: Rung,
        state: CapabilityState,
        topState: CapabilityState
    ): String {
        val req = requestedRung.nickname()
        val pick = chosen.nickname()
        if (chosen == requestedRung) {
            return if (state == CapabilityState.SUPPORTED) {
                "Your device advertises $pick for one stream. The encoder confirms it when you go live."
            } else {
                "$pick is not verified on this device: nothing reports it either way. " +
                    "It is tested when you go live."
            }
        }
        val why = when {
            mode == StreamingMode.PERFORMANCE -> "Performance mode keeps 30 fps and up to 1080p for steady pacing."
            topState == CapabilityState.UNSUPPORTED -> "$req is not advertised by this device's encoder."
            else -> "$req is not verified on this device."
        }
        val verdict = if (state == CapabilityState.SUPPORTED) {
            "Using $pick, the highest compatible setting."
        } else {
            "Using $pick, which is not verified on this device."
        }
        return "$why $verdict Your saved $req is unchanged."
    }
}
