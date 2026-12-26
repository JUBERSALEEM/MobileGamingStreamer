package com.jubersaleem.mobilegamingstreamer.destinations

/**
 * Per-destination output profile (Part B): the streaming settings a
 * destination owns INDEPENDENTLY of every other destination.
 *
 * Why this exists: before this model the app had one global
 * quality/fps/orientation for the whole session, so "YouTube is 1440p
 * landscape, my RTMP is 1080p portrait" was not expressible. Changing
 * the portrait RTMP settings also changed YouTube's, because they were
 * the same three variables.
 *
 * Everything here is OUTPUT configuration. It is deliberately kept
 * apart from capture configuration: the session still captures one
 * screen, and each destination describes the output it wants.
 *
 * Pure Kotlin with no Android dependencies. No secrets: a profile never
 * carries a stream key, token or URL beyond the endpoint the caller
 * already owns.
 */
data class DestinationProfile(
    /** Orientation of the OUTPUT for this destination. */
    val orientation: OutputOrientation = OutputOrientation.LANDSCAPE,
    /** Resolution rung: 720p / 1080p / 1440p (max 1440p by policy). */
    val quality: String = DestinationProfileRules.DEFAULT_QUALITY,
    /** Frame rate: 30 or 60 (snapped by the shared ladder). */
    val fps: Int = DestinationProfileRules.DEFAULT_FPS,
    /** Video bitrate in kbps; 0 = use the shared policy default. */
    val videoBitrateKbps: Int = 0,
    /** Video codec name; only H.264/AVC is supported by the engine. */
    val videoCodec: String = VideoCodecs.AVC,
    /**
     * Encoder selection; empty = let the engine choose from its compatible set.
     * The independent pipeline can pin a named encoder; the shared RootEncoder
     * route refuses named requests rather than silently substituting another codec.
     */
    val encoderName: String = "",
    /** Audio codec; the engine supports AAC only. */
    val audioCodec: String = AudioCodecs.AAC,
    /** Audio bitrate in kbps. */
    val audioBitrateKbps: Int = DestinationProfileRules.DEFAULT_AUDIO_KBPS,
    /** Audio sample rate in Hz. */
    val audioSampleRate: Int = DestinationProfileRules.DEFAULT_SAMPLE_RATE,
    /** True for stereo, false for mono. */
    val audioStereo: Boolean = true,
    /** How the source frame is mapped onto this destination's canvas. */
    val scaling: ScalingMode = ScalingMode.FIT,
    /** Horizontal pan in percent (-100..100) for CROP/FILL modes. */
    val cropPanPercent: Int = 0,
    /** Vertical pan in percent (-100..100) for CROP/FILL modes. */
    val cropTiltPercent: Int = 0,
    /** Stable reference-library scene id; blank means the selected library scene (legacy). */
    val sceneId: String = ""
) {
    /** Output canvas this profile will really produce (never rotated). */
    fun dimensions(): Pair<Int, Int> =
        DestinationProfileRules.dimensionsOf(quality, orientation == OutputOrientation.PORTRAIT)

    /** Effective bitrate in kbps (explicit value or policy default). */
    fun effectiveVideoBitrateKbps(): Int =
        if (videoBitrateKbps > 0) videoBitrateKbps
        else DestinationProfileRules.defaultVideoKbps(quality, fps)

    /** True when every field is a value this build can actually encode. */
    val valid: Boolean
        get() = DestinationProfileRules.validate(this) == null

    /** Human label ("1080p60 · Portrait"), never carries secrets. */
    fun label(): String = quality + fps + " · " +
        if (orientation == OutputOrientation.PORTRAIT) "Portrait" else "Landscape"
}

/** Output orientation of one destination. */
enum class OutputOrientation { LANDSCAPE, PORTRAIT }

/**
 * How the captured frame maps onto a destination canvas.
 *
 * - [FIT]: whole frame visible, letterboxed (no gameplay lost).
 * - [FILL]: whole canvas covered, edges cropped (no bars).
 * - [CROP]: like FILL but the crop centre is steered by pan/tilt.
 */
enum class ScalingMode { FIT, FILL, CROP }

object VideoCodecs {
    const val AVC = "avc"
}

object AudioCodecs {
    const val AAC = "aac"
}

/**
 * Rules/validation for [DestinationProfile]. Pure, so the GO LIVE gate
 * and the tests share exactly one definition of "valid".
 *
 * Honesty rules encoded here:
 * - Nothing above 1440p is ever accepted, whatever the device claims.
 * - FPS is snapped onto the documented 30/60 ladder, never silently
 *   left as an unsupported number.
 * - An unknown codec is REJECTED rather than quietly replaced, so the
 *   user is told instead of being sent something else.
 */
object DestinationProfileRules {
    const val DEFAULT_QUALITY = "1440p"
    const val DEFAULT_FPS = 30
    const val DEFAULT_AUDIO_KBPS = 128
    const val DEFAULT_SAMPLE_RATE = 48_000

    /** Resolution rungs this app will ever request. */
    val QUALITIES = listOf("720p", "1080p", "1440p")

    /** Next supported lower output rung; never manufacture an unsupported profile. */
    fun nextLowerQuality(quality: String): String? {
        val index = QUALITIES.indexOf(quality)
        return if (index > 0) QUALITIES[index - 1] else null
    }

    /** Bitrate bounds (kbps): below is unwatchable, above is unrealistic. */
    const val MIN_VIDEO_KBPS = 500
    const val MAX_VIDEO_KBPS = 25_000
    val AUDIO_KBPS_RANGE = 64..320
    val SAMPLE_RATES = listOf(44_100, 48_000)

    /** Aspect-preserving dimensions; portrait is a genuine transpose. */
    fun dimensionsOf(quality: String, portrait: Boolean): Pair<Int, Int> {
        val longEdge = when (quality) {
            "720p" -> 1280
            "1440p" -> 2560
            else -> 1920
        }
        val shortEdge = ((longEdge * 9f / 16f).toInt() / 2) * 2
        return if (portrait) shortEdge to longEdge else longEdge to shortEdge
    }

    /** Snap an arbitrary rate onto the 30/60 ladder. */
    fun snapFps(fps: Int): Int = if (fps >= 60) 60 else 30

    /** Bitrate the shared policy considers sensible for a rung. */
    /** Kept identical to BitratePolicy.defaultBitrate(kbps) so a destination
     * profile without an explicit bitrate never starts lower than the classic
     * selector's table (the previous 1440p30 value was 12 Mbps vs 14 Mbps). */
    fun defaultVideoKbps(quality: String, fps: Int): Int = when (quality) {
        "1440p" -> if (snapFps(fps) == 60) 22_000 else 18_000
        "1080p" -> if (snapFps(fps) == 60) 14_000 else 8_000
        // 720p stays at its original 3.5/5.25 Mbps: recovery and admission
        // evidence is keyed to those exact codec-init bitrates.
        else -> if (snapFps(fps) == 60) 5_250 else 3_500
    }

    /**
     * Validation message for an unusable profile, or null when valid.
     *
     * The message is user-facing and names the offending FIELD, because
     * "invalid settings" without the field is unactionable.
     */
    fun validate(profile: DestinationProfile): String? {
        if (profile.quality !in QUALITIES) {
            return "Unsupported resolution \"${profile.quality}\". Choose 720p, 1080p or 1440p."
        }
        if (profile.fps <= 0) {
            return "Frame rate must be 30 or 60."
        }
        if (profile.videoCodec != VideoCodecs.AVC) {
            return "Only H.264 video is supported (requested \"${profile.videoCodec}\")."
        }
        if (profile.audioCodec != AudioCodecs.AAC) {
            return "Only AAC audio is supported (requested \"${profile.audioCodec}\")."
        }
        if (profile.videoBitrateKbps != 0 &&
            profile.videoBitrateKbps !in MIN_VIDEO_KBPS..MAX_VIDEO_KBPS
        ) {
            return "Video bitrate must be between $MIN_VIDEO_KBPS and " +
                "$MAX_VIDEO_KBPS kbps (requested ${profile.videoBitrateKbps})."
        }
        if (profile.audioBitrateKbps !in AUDIO_KBPS_RANGE) {
            return "Audio bitrate must be between ${AUDIO_KBPS_RANGE.first} and " +
                "${AUDIO_KBPS_RANGE.last} kbps (requested ${profile.audioBitrateKbps})."
        }
        if (profile.audioSampleRate !in SAMPLE_RATES) {
            return "Audio sample rate must be 44100 or 48000 Hz " +
                "(requested ${profile.audioSampleRate})."
        }
        if (profile.cropPanPercent !in -100..100 || profile.cropTiltPercent !in -100..100) {
            return "Crop position must be between -100 and 100 percent."
        }
        return null
    }

    /** True when the two profiles would produce the same encoded output. */
    fun sameOutput(a: DestinationProfile, b: DestinationProfile): Boolean =
        a.sceneId == b.sceneId &&
            a.orientation == b.orientation &&
            a.quality == b.quality &&
            snapFps(a.fps) == snapFps(b.fps) &&
            a.effectiveVideoBitrateKbps() == b.effectiveVideoBitrateKbps() &&
            a.videoCodec == b.videoCodec &&
            a.audioCodec == b.audioCodec &&
            a.audioBitrateKbps == b.audioBitrateKbps &&
            a.audioSampleRate == b.audioSampleRate &&
            a.audioStereo == b.audioStereo

    /**
     * Human description of the FIRST meaningful difference, for the
     * multi-destination compatibility message. Null when outputs match.
     */
    fun describeDifference(a: DestinationProfile, b: DestinationProfile): String? {
        if (a.sceneId != b.sceneId) return "scene composition"
        if (a.orientation != b.orientation) {
            return "orientation (${a.orientation} vs ${b.orientation})"
        }
        if (a.quality != b.quality) return "resolution (${a.quality} vs ${b.quality})"
        if (snapFps(a.fps) != snapFps(b.fps)) return "frame rate (${a.fps} vs ${b.fps} fps)"
        if (a.effectiveVideoBitrateKbps() != b.effectiveVideoBitrateKbps()) {
            return "video bitrate (${a.effectiveVideoBitrateKbps()} vs " +
                "${b.effectiveVideoBitrateKbps()} kbps)"
        }
        if (a.audioBitrateKbps != b.audioBitrateKbps) {
            return "audio bitrate (${a.audioBitrateKbps} vs ${b.audioBitrateKbps} kbps)"
        }
        if (a.audioSampleRate != b.audioSampleRate) {
            return "audio sample rate (${a.audioSampleRate} vs ${b.audioSampleRate} Hz)"
        }
        if (a.audioStereo != b.audioStereo) {
            return "audio channels (" + (if (a.audioStereo) "stereo" else "mono") +
                " vs " + (if (b.audioStereo) "stereo" else "mono") + ")"
        }
        if (a.videoCodec != b.videoCodec) {
            return "video codec (${a.videoCodec} vs ${b.videoCodec})"
        }
        if (a.audioCodec != b.audioCodec) {
            return "audio codec (${a.audioCodec} vs ${b.audioCodec})"
        }
        return null
    }
}
