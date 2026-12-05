package com.jubersaleem.mobilegamingstreamer

/**
 * Persistent appearance preference.
 *
 * Pure Kotlin (no Android types) so the mapping from stored string to
 * theme decision is unit-testable. The Activity owns the SharedPreferences
 * read/write; this object owns the vocabulary.
 */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

object ThemePrefs {
    const val KEY_THEME_RICHNESS = "theme_plate_richness_v1"
    fun decodeRichness(raw: String?): Float =
        (raw?.toFloatOrNull() ?: .5f).let { if (it.isFinite()) it.coerceIn(0f, 1f) else .5f }
    const val KEY_THEME_GRADIENT = "theme_gradient_v1"
    fun decodeGradient(raw: String?): MgsGradient =
        MgsGradient.values().firstOrNull { it.name == raw } ?: MgsGradient.DIAGONAL

    const val KEY_THEME_MODE = "theme_mode_v1"
    const val KEY_THEME_MATERIAL = "theme_material_v1"
    const val KEY_THEME_PALETTE = "theme_palette_v1"
    const val KEY_THEME_WALLPAPER = "theme_wallpaper_v1"
    const val KEY_THEME_FROST = "theme_frost_blur_v1"
    const val KEY_THEME_EXTRUDE = "theme_neu_extrude_v1"

    /** Wallpaper. Missing or unknown values fall back to AMBIENT, the shipped look. */
    fun decodeWallpaper(raw: String?): MgsWallpaper {
        val key = raw?.trim()?.uppercase()
        return MgsWallpaper.values().firstOrNull { it.name == key } ?: MgsWallpaper.AMBIENT
    }

    fun encodeWallpaper(wallpaper: MgsWallpaper): String = wallpaper.name

    /** Frost blur in dp. Unreadable values fall back to the shipped radius, then clamp. */
    fun decodeFrost(raw: String?): Float =
        (raw?.trim()?.toFloatOrNull() ?: GlassTokens.BLUR_DP)
            .let { if (it.isFinite()) it else GlassTokens.BLUR_DP }
            .coerceIn(MgsStyleSettings.FROST_MIN, MgsStyleSettings.FROST_MAX)

    /** Neumorphic extrusion scale. Unreadable values fall back to 1, then clamp. */
    fun decodeExtrude(raw: String?): Float =
        (raw?.trim()?.toFloatOrNull() ?: 1f)
            .let { if (it.isFinite()) it else 1f }
            .coerceIn(MgsStyleSettings.EXTRUDE_MIN, MgsStyleSettings.EXTRUDE_MAX)

    /** Float.toString is locale-independent, so the stored value always uses a dot. */
    fun encodeFloat(value: Float): String = value.toString()

    /** New installations start in matte black. Explicit saved choices remain untouched. */
    fun decodePalette(raw: String?): StudioPalette {
        if (raw == null) return StudioPalette.MATTE_BLACK
        val key = raw.trim().uppercase()
        return StudioPalette.values().firstOrNull { it.name == key } ?: StudioPalette.DEFAULT
    }

    fun encodePalette(palette: StudioPalette): String = palette.name

    /** Surface style. Missing or unknown values fall back to CLAY, the shipped look. */
    fun decodeMaterial(raw: String?): MgsMaterial = when (raw?.trim()?.uppercase()) {
        "GLASS" -> MgsMaterial.GLASS
        "NEUMORPHISM" -> MgsMaterial.NEUMORPHISM
        "HYBRID" -> MgsMaterial.HYBRID
        else -> MgsMaterial.CLAY
    }

    fun encodeMaterial(material: MgsMaterial): String = material.name

    fun decode(raw: String?): ThemeMode = when (raw?.trim()?.uppercase()) {
        null -> ThemeMode.DARK // New installs; a saved SYSTEM selection is still honoured.
        "LIGHT" -> ThemeMode.LIGHT
        "DARK" -> ThemeMode.DARK
        else -> ThemeMode.SYSTEM
    }

    fun encode(mode: ThemeMode): String = mode.name

    /**
     * Resolve the effective dark flag for [MgsTheme].
     *
     * SYSTEM follows the OS; LIGHT forces light; DARK forces dark.
     * Both palettes are complete (see [ClayPalette] / [ClayDarkPalette]),
     * so switching updates the whole app consistently.
     */
    fun isDark(mode: ThemeMode, systemDark: Boolean): Boolean = when (mode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
}
