package com.jubersaleem.mobilegamingstreamer.overlay

import android.content.SharedPreferences
import com.jubersaleem.mobilegamingstreamer.ArcstreamOverlayMaterial
import com.jubersaleem.mobilegamingstreamer.ArcstreamOverlayPalette
import com.jubersaleem.mobilegamingstreamer.ArcstreamOverlayColors

/**
 * The app's theme choices, read for the floating overlay: the colour theme, the
 * surface style and the Dark or Light setting. The overlay uses the same palette
 * and material as the app, so the bar, the card and the chat match the app's look.
 *
 * Read when the overlay is built. A theme change applies the next time the
 * overlay is shown.
 */
internal object OverlayTheme {
    fun material(prefs: SharedPreferences): ArcstreamOverlayMaterial = ArcstreamOverlayMaterial.ARCSTREAM
    fun palette(prefs: SharedPreferences, darkTheme: Boolean): ArcstreamOverlayPalette = ArcstreamOverlayColors
}

/**
 * ARGB roles for the chat overlay, taken from the active palette. Replaces the
 * fixed purple-grey literals the chat views used before, so the chat follows the
 * app's colour theme.
 */
internal class OverlayChatColors(p: ArcstreamOverlayPalette) {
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
