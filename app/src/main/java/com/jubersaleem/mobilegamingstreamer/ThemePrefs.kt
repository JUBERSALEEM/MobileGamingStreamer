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

    fun decode(raw: String?): ThemeMode = when (raw?.trim()?.uppercase()) {
        "LIGHT" -> ThemeMode.LIGHT
        "DARK" -> ThemeMode.DARK
        "SYSTEM" -> ThemeMode.SYSTEM
        // Device ask: a fresh install opens white & cream. An absent
        // value used to mean SYSTEM; LIGHT is the new default while an
        // explicitly persisted SYSTEM choice keeps following the OS.
        else -> ThemeMode.LIGHT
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
