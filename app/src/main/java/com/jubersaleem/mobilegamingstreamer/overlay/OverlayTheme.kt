package com.jubersaleem.mobilegamingstreamer.overlay

import android.content.SharedPreferences
import com.jubersaleem.mobilegamingstreamer.ArcstreamOverlayMaterial
import com.jubersaleem.mobilegamingstreamer.ArcstreamOverlayPalette
import com.jubersaleem.mobilegamingstreamer.ArcstreamOverlayColors

/** Fixed design shared with the app. Legacy preference arguments are ignored;
 * no wallpaper, palette or material switching is reintroduced. */
internal object OverlayTheme {
    fun material(prefs: SharedPreferences): ArcstreamOverlayMaterial = ArcstreamOverlayMaterial.ARCSTREAM
    fun palette(prefs: SharedPreferences, darkTheme: Boolean): ArcstreamOverlayPalette = ArcstreamOverlayColors
}

/** Fixed ARGB roles for the Android View chat overlay. */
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
