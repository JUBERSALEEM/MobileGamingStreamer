package com.jubersaleem.mobilegamingstreamer

import androidx.compose.ui.graphics.Color

/** Screenshot-derived opaque Clay plates. Palette choice and night mode stay authoritative.
 * Light plates carry a pale ground, milky crown, saturated lower body and violet action ink.
 * Those are material roles, not a coloured border painted around content.
 */
internal fun referenceClayPalette(base: MgsPalette, family: StudioPalette): MgsPalette {
    // Keep the selected dark palette: repainting DEFAULT through the renewed
    // lavender finish silently replaced the near-black palette in the actual app.
    if (base.isDark || family == StudioPalette.MATTE_BLACK) return base
    val seed = when (family) {
        StudioPalette.MATTE_BLACK -> Color(0xFFE4DCF4) // returned above for the light variant
        StudioPalette.DEFAULT -> Color(0xFFD5B8FF)
        StudioPalette.PASTEL -> Color(0xFFC6CAFF)
        StudioPalette.SLATE -> Color(0xFFAEDCEB)
        StudioPalette.EMERALD -> Color(0xFFB7E6D5)
        StudioPalette.CORAL -> Color(0xFFF4C6B8)
        StudioPalette.OBSIDIAN -> Color(0xFFEAC0EA)
        StudioPalette.AMBER -> Color(0xFFFFD9A0)
        StudioPalette.IRIS -> Color(0xFFD9C2FF)
    }
    val sky = family == StudioPalette.SLATE
    val accent = if (family == StudioPalette.DEFAULT) Color(0xFF7C30EB) else base.primary
    return base.copy(
        background = mixColor(seed, Color.White, .52f),
        backgroundDeep = mixColor(seed, if (sky) Color(0xFFDCEFF4) else Color(0xFFDCE5FF), .30f),
        surface = mixColor(seed, Color.White, .22f),
        surfaceDeep = mixColor(seed, accent, if (sky) .20f else .36f),
        elevated = mixColor(seed, Color.White, if (sky) .48f else .82f),
        inset = mixColor(seed, accent, .12f),
        highlight = Color.White, clayHighlight = Color.White,
        clayShadow = mixColor(accent, if (sky) seed else Color(0xFF6C4F96), .48f),
        primary = accent, primaryDeep = mixColor(accent, if (sky) Color(0xFF123E50) else Color(0xFF38116F), .38f),
        primarySoft = mixColor(seed, Color.White, .45f),
        primaryInk = if (family == StudioPalette.DEFAULT) Color(0xFF52219B) else base.primaryInk,
        text = if (sky) base.text else Color(0xFF1C1531), muted = if (sky) base.muted else Color(0xFF50415F), onPrimary = if (sky) base.onPrimary else Color.White
    )
}
