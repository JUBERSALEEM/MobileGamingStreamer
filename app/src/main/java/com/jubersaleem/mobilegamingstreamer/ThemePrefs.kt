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
    const val KEY_THEME_MODE = "theme_mode_v1"
    const val KEY_THEME_MATERIAL = "theme_material_v1"
    const val KEY_THEME_PALETTE = "theme_palette_v1"

    /** Colour theme. Missing or unknown values fall back to DEFAULT (ProGlass). */
    fun decodePalette(raw: String?): StudioPalette {
        val key = raw?.trim()?.uppercase()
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
