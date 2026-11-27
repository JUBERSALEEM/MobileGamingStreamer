package com.jubersaleem.mobilegamingstreamer

import androidx.compose.ui.graphics.Color

/** Fixed Android View overlay color roles; not a selectable theme engine. */
enum class ArcstreamOverlayMaterial { ARCSTREAM }
class ArcstreamOverlayPalette {
    val isDark = false
    val surface = ArcstreamDesign.pill.first()
    val surfaceDeep = ArcstreamDesign.pill.last()
    val elevated = ArcstreamDesign.card.first()
    val inset = Color(0xFFD5E2F0)
    val edge = Color.White
    val text = Color(0xFF0F253D)
    val muted = ArcstreamDesign.muted
    val disabled = Color(0xFF64748B)
    val primary = Color(0xFF2563EB)
    val primaryInk = Color(0xFF1E3A5F)
    val secondary = Color(0xFF16A34A)
    val accent = Color(0xFF0284C7)
    val warning = Color(0xFFB45309)
    val danger = Color(0xFFE11D48)
    val highlight = Color.White
    val clayEdge = Color(0xFF667F9E)
    val onPrimary = Color.White
}
val ArcstreamOverlayColors = ArcstreamOverlayPalette()
