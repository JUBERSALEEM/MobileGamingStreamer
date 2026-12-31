package com.jubersaleem.mobilegamingstreamer.capture

/**
 * Enhanced SDR visual-quality model (Phase M, visual track). Pure
 * Kotlin with no Android dependencies.
 *
 * Modes:
 * - STANDARD: no extra color grade; only the compositor's single-pass
 *   [PixelClarity] kernel for crisp output pixels.
 * - ENHANCED: one GPU grade pass with fixed, conservative defaults.
 * - CUSTOM: the same single pass with user-adjustable parameters.
 *
 * Every mode maps to at most ONE filter in the RootEncoder chain,
 * so enhancement can never apply twice. Units are shader units:
 * 0/1-neutral documented per field; [VisualQualityPolicy.clamp]
 * keeps every value inside its safe range.
 */
enum class VisualQualityMode {
    STANDARD,
    ENHANCED,
    CUSTOM
}

/**
 * Grade parameters. Neutral (no visible change) is brightness 0,
 * contrast 1, saturation 1, vibrance 0, gamma 1, sharpness 0.
 */
data class VisualQualitySettings(
    /** Additive lift (-0.15..0.15). Positive lifts shadows. */
    val brightness: Float = 0f,
    /** Pivot-0.5 gain (0.80..1.30). 1 is neutral. */
    val contrast: Float = 1f,
    /** Luma-mix saturation (0.00..1.80). 1 is neutral, 0 is grey. */
    val saturation: Float = 1f,
    /** Extra saturation for dull pixels only (0.00..1.00). */
    val vibrance: Float = 0f,
    /** Per-channel power (0.80..1.25). <1 brightens midtones. */
    val gamma: Float = 1f,
    /** Luminance micro-sharpness amount (0.00..1.00). */
    val sharpness: Float = 0f
)

object VisualQualityPolicy {
    const val PREFS_NAME = "mgs_preferences"
    const val KEY_MODE = "visual_quality_mode"
    const val KEY_CUSTOM = "visual_quality_custom"

    const val BRIGHTNESS_MIN = -0.15f
    const val BRIGHTNESS_MAX = 0.15f
    const val CONTRAST_MIN = 0.80f
    const val CONTRAST_MAX = 1.30f
    const val SATURATION_MIN = 0f
    const val SATURATION_MAX = 1.80f
    const val VIBRANCE_MIN = 0f
    const val VIBRANCE_MAX = 1f
    const val GAMMA_MIN = 0.80f
    const val GAMMA_MAX = 1.25f
    const val SHARPNESS_MIN = 0f
    const val SHARPNESS_MAX = 1f

    /** Fixed Enhanced defaults: visible but conservative. */
    val ENHANCED = VisualQualitySettings(
        brightness = 0.02f,
        contrast = 1.10f,
        saturation = 1.10f,
        vibrance = 0.28f,
        gamma = 1f,
        sharpness = 0.35f
    )

    /** Custom starts neutral (matches Standard until touched). */
    val CUSTOM_DEFAULT = VisualQualitySettings()

    /** Clamp every field into its safe range. */
    fun clamp(settings: VisualQualitySettings): VisualQualitySettings {
        return settings.copy(
            brightness = settings.brightness.coerceIn(BRIGHTNESS_MIN, BRIGHTNESS_MAX),
            contrast = settings.contrast.coerceIn(CONTRAST_MIN, CONTRAST_MAX),
            saturation = settings.saturation.coerceIn(SATURATION_MIN, SATURATION_MAX),
            vibrance = settings.vibrance.coerceIn(VIBRANCE_MIN, VIBRANCE_MAX),
            gamma = settings.gamma.coerceIn(GAMMA_MIN, GAMMA_MAX),
            sharpness = settings.sharpness.coerceIn(SHARPNESS_MIN, SHARPNESS_MAX)
        )
    }

    /** True when the settings would change no pixel. */
    fun isNeutral(settings: VisualQualitySettings): Boolean {
        return settings.brightness == 0f &&
            settings.contrast == 1f &&
            settings.saturation == 1f &&
            settings.vibrance == 0f &&
            settings.gamma == 1f &&
            settings.sharpness == 0f
    }

    /** Effective settings for a mode (STANDARD always returns neutral). */
    fun effective(mode: VisualQualityMode, custom: VisualQualitySettings): VisualQualitySettings {
        return when (mode) {
            VisualQualityMode.STANDARD -> VisualQualitySettings()
            VisualQualityMode.ENHANCED -> ENHANCED
            VisualQualityMode.CUSTOM -> clamp(custom)
        }
    }

    /** Whether the mode installs a GPU filter at all. */
    fun usesFilter(mode: VisualQualityMode, custom: VisualQualitySettings): Boolean {
        return when (mode) {
            VisualQualityMode.STANDARD -> false
            VisualQualityMode.ENHANCED -> true
            VisualQualityMode.CUSTOM -> !isNeutral(clamp(custom))
        }
    }

    /** Parse a persisted mode (unknown/corrupt → null → caller defaults). */
    fun parseMode(raw: String?): VisualQualityMode? {
        return try {
            if (raw.isNullOrBlank()) null
            else VisualQualityMode.valueOf(raw)
        } catch (_: Exception) {
            null
        }
    }

    /** Compact custom-settings encoding for one prefs string. */
    fun encode(settings: VisualQualitySettings): String {
        return listOf(
            settings.brightness, settings.contrast, settings.saturation,
            settings.vibrance, settings.gamma, settings.sharpness
        ).joinToString(",")
    }

    /** Decode [encode] output (unparseable → neutral, never throws). */
    fun decode(raw: String?): VisualQualitySettings {
        try {
            val parts = raw?.split(",") ?: return VisualQualitySettings()
            if (parts.size != 6) return VisualQualitySettings()
            return clamp(
                VisualQualitySettings(
                    brightness = parts[0].toFloat(),
                    contrast = parts[1].toFloat(),
                    saturation = parts[2].toFloat(),
                    vibrance = parts[3].toFloat(),
                    gamma = parts[4].toFloat(),
                    sharpness = parts[5].toFloat()
                )
            )
        } catch (_: Exception) {
            return VisualQualitySettings()
        }
    }

    /** One-line mode description for the UI. */
    fun describe(mode: VisualQualityMode): String {
        return when (mode) {
            VisualQualityMode.STANDARD -> "Standard SDR — original color, crisp compositor pixels."
            VisualQualityMode.ENHANCED -> "Enhanced SDR — balanced GPU grade."
            VisualQualityMode.CUSTOM -> "Custom — your grade settings."
        }
    }
}

/** Persisted visual-quality store (prefs-backed in the activity/service). */
interface VisualQualityPrefs {
    fun mode(): String?
    fun setMode(value: String)
    fun custom(): String?
    fun setCustom(value: String)
}

/** In-memory prefs (tests + previews). */
class MapVisualQualityPrefs : VisualQualityPrefs {
    private var modeValue: String? = null
    private var customValue: String? = null

    override fun mode(): String? = modeValue
    override fun setMode(value: String) {
        modeValue = value
    }

    override fun custom(): String? = customValue
    override fun setCustom(value: String) {
        customValue = value
    }
}
