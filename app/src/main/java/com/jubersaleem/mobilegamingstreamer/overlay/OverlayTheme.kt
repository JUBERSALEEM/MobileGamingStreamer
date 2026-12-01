package com.jubersaleem.mobilegamingstreamer.overlay

import android.content.SharedPreferences
import com.jubersaleem.mobilegamingstreamer.MgsMaterial
import com.jubersaleem.mobilegamingstreamer.MgsPalette
import com.jubersaleem.mobilegamingstreamer.ThemePrefs
import com.jubersaleem.mobilegamingstreamer.withMaterial
import com.jubersaleem.mobilegamingstreamer.StudioPalette
import com.jubersaleem.mobilegamingstreamer.renewedStudioPalette

/**
 * The app's theme choices, read for the floating overlay: the colour theme, the
 * surface style and the Dark or Light setting. The overlay uses the same palette
 * and material as the app, so the bar, the card and the chat match the app's look.
 *
 * Read when the overlay is built. A theme change applies the next time the
 * overlay is shown.
 */
internal object OverlayTheme {
    fun material(prefs: SharedPreferences): MgsMaterial =
        ThemePrefs.decodeMaterial(prefs.getString(ThemePrefs.KEY_THEME_MATERIAL, null))

    fun palette(prefs: SharedPreferences, darkTheme: Boolean): MgsPalette {
        val choice = ThemePrefs.decodePalette(prefs.getString(ThemePrefs.KEY_THEME_PALETTE, null))
        val base = choice.palette(darkTheme)
        return (if (choice == StudioPalette.DEFAULT) renewedStudioPalette(base) else base)
            .withMaterial(material(prefs))
    }

}

/**
 * ARGB roles for the chat overlay, taken from the active palette. Replaces the
 * fixed purple-grey literals the chat views used before, so the chat follows the
 * app's colour theme.
 */
internal class OverlayChatColors(p: MgsPalette) {
    val card: Int = argbOf(p.surface)
    val cardFill: Int = (0xCC shl 24) or (argbOf(p.surface) and 0xFFFFFF)
    val stroke: Int = argbOf(p.edge)
    val text: Int = argbOf(p.text)
    val muted: Int = argbOf(p.muted)
    val field: Int = argbOf(p.surfaceDeep)
    val button: Int = argbOf(p.elevated)
    val warning: Int = argbOf(p.warning)
    val live: Int = argbOf(p.secondary)
    val danger: Int = argbOf(p.danger)
    val accent: Int = argbOf(p.accent)
}
