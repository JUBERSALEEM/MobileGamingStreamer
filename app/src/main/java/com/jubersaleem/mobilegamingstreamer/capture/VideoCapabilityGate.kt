package com.jubersaleem.mobilegamingstreamer.capture

/**
 * M2 pre-flight encoder capability gating (pure decision layer).
 *
 * The Android [EncoderCapabilityProbe] answers one question per
 * resolution/FPS combo — "does a hardware surface-input AVC encoder
 * report [android.media.MediaCodecInfo.VideoCapabilities.areSizeAndRateSupported]
 * for these dimensions?" — and this object turns those answers into
 * UI gating. The gate is advisory only: a combo that passes here can
 * still fail at prepare time (thermal state, concurrent codecs,
 * driver quirks), so [VideoProfileSelector]'s prepare-and-fallback
 * probing stays the mandatory backstop, and the UI says so.
 *
 * Maximum advertised resolution is 1440p: the probe never offers
 * anything above it, whatever the codec claims.
 *
 * Pure Kotlin with no Android dependencies.
 */
internal fun profileDimensions(quality: String, portrait: Boolean): Pair<Int, Int> {
    val longEdge = when (quality) {
        "720p" -> 1280
        "1440p" -> 2560
        else -> 1920
    }
    val shortEdge = ((longEdge * 9f / 16f).toInt() / 2) * 2
    return if (portrait) shortEdge to longEdge else longEdge to shortEdge
}

object VideoCapabilityGate {
    val QUALITIES = listOf("720p", "1080p", "1440p")
    val FPS_MODES = listOf(30, 60)

    /** Stable combo key for UI state, prefs, and tests. */
    fun key(quality: String, fps: Int): String = "$quality@$fps"

    /**
     * Probe every (quality, fps) combo through [supported]. The
     * predicate receives landscape/portrait dimensions per [portrait].
     */
    fun probeAll(
        portrait: Boolean,
        supported: (width: Int, height: Int, fps: Int) -> Boolean
    ): Map<String, Boolean> {
        return buildMap {
            for (quality in QUALITIES) {
                val (width, height) = profileDimensions(quality, portrait)
                for (fps in FPS_MODES) {
                    val ok = try {
                        supported(width, height, fps)
                    } catch (_: Exception) {
                        false
                    }
                    put(key(quality, fps), ok)
                }
            }
        }
    }

    /** Fail-open lookup: an unknown combo reads as supported (never falsely disable). */
    fun isSupported(support: Map<String, Boolean>, quality: String, fps: Int): Boolean {
        return support[key(quality, fps)] ?: true
    }

    /**
     * Resolutions to enable at the selected FPS: a resolution stays
     * enabled when its combo with this FPS passed the probe.
     */
    fun enabledResolutions(fps: Int, support: Map<String, Boolean>): Set<String> {
        return QUALITIES.filterTo(mutableSetOf()) { isSupported(support, it, fps) }
    }

    /**
     * Frame rates to enable at the selected resolution (as the UI's
     * "30"/"60" option strings).
     */
    fun enabledFps(quality: String, support: Map<String, Boolean>): Set<String> {
        return FPS_MODES.filterTo(mutableSetOf()) { isSupported(support, quality, it) }
            .mapTo(mutableSetOf()) { it.toString() }
    }

    /**
     * Honest per-combo states from one tri-state answer per combo: true is
     * SUPPORTED, false is UNSUPPORTED, null (unreadable) or a throw is UNKNOWN.
     */
    fun probeStates(
        portrait: Boolean,
        answer: (width: Int, height: Int, fps: Int) -> Boolean?
    ): Map<String, CapabilityState> {
        return buildMap {
            for (quality in QUALITIES) {
                val (width, height) = profileDimensions(quality, portrait)
                for (fps in FPS_MODES) {
                    val state = try {
                        when (answer(width, height, fps)) {
                            true -> CapabilityState.SUPPORTED
                            false -> CapabilityState.UNSUPPORTED
                            null -> CapabilityState.UNKNOWN
                        }
                    } catch (_: Exception) {
                        CapabilityState.UNKNOWN
                    }
                    put(key(quality, fps), state)
                }
            }
        }
    }

    /** Every combo UNKNOWN: the probe could not read any capability. */
    fun unknownStates(): Map<String, CapabilityState> {
        return buildMap {
            for (quality in QUALITIES) {
                for (fps in FPS_MODES) {
                    put(key(quality, fps), CapabilityState.UNKNOWN)
                }
            }
        }
    }

    /** A missing combo reads as UNKNOWN, never SUPPORTED. */
    fun stateOf(states: Map<String, CapabilityState>, quality: String, fps: Int): CapabilityState =
        states[key(quality, fps)] ?: CapabilityState.UNKNOWN

    /**
     * Selectable unless the probe showed UNSUPPORTED. UNKNOWN stays selectable
     * so a failed probe never blocks a start, and the UI labels it as unverified.
     */
    fun isSelectable(states: Map<String, CapabilityState>, quality: String, fps: Int): Boolean =
        stateOf(states, quality, fps) != CapabilityState.UNSUPPORTED

    /** Pre-probe default: everything enabled until the probe reports. */
    fun allSupported(): Map<String, Boolean> {
        return buildMap {
            for (quality in QUALITIES) {
                for (fps in FPS_MODES) {
                    put(key(quality, fps), true)
                }
            }
        }
    }
}
