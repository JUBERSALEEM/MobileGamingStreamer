package com.jubersaleem.mobilegamingstreamer

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb

/** Colour families are independent of the material engine. Every choice follows
 * Light/Dark/System; persisted enum keys remain compatible with previous builds.
 */
enum class StudioPalette(val label: String, val spec: StudioSpec?) {
    MATTE_BLACK("Matte Black", null),
    DEFAULT("Lavender Clay", null),
    SLATE(
        "Sky Blue",
        StudioSpec(
            surface = Color(0xFF1E2638), highlight = Color(0xFFFFFFFF), shadow = Color(0xFF070A12),
            accent = Color(0xFF22D3EE), text = Color(0xFFF8FAFC), muted = Color(0xFF94A3B8), isDark = true
        )
    ),
    PASTEL(
        "Periwinkle",
        StudioSpec(
            surface = Color(0xFFEEF2FF), highlight = Color(0xFFFFFFFF), shadow = Color(0xFF6366F1),
            accent = Color(0xFF4F46E5), text = Color(0xFF1E1B4B), muted = Color(0xFF4338CA), isDark = false
        )
    ),
    EMERALD(
        "Mint Frost",
        StudioSpec(
            surface = Color(0xFF0E2A26), highlight = Color(0xFFA7F3D0), shadow = Color(0xFF040F0D),
            accent = Color(0xFF10B981), text = Color(0xFFECFDF5), muted = Color(0xFF6EE7B7), isDark = true
        )
    ),
    CORAL(
        "Peach Glow",
        StudioSpec(
            surface = Color(0xFF381C26), highlight = Color(0xFFFECDD3), shadow = Color(0xFF14080C),
            accent = Color(0xFFFB7185), text = Color(0xFFFFF1F2), muted = Color(0xFFFDA4AF), isDark = true
        )
    ),
    OBSIDIAN(
        "Rose Quartz",
        StudioSpec(
            surface = Color(0xFF16161A), highlight = Color(0xFFFFFFFF), shadow = Color(0xFF000000),
            accent = Color(0xFFA78BFA), text = Color(0xFFFAFAFA), muted = Color(0xFFA1A1AA), isDark = true
        )
    ),
    AMBER(
        "Amber Clay",
        StudioSpec(
            surface = Color(0xFF2A2010), highlight = Color(0xFFFFD9A0), shadow = Color(0xFF0A0600),
            accent = Color(0xFFA86200), text = Color(0xFFFFF3E0), muted = Color(0xFFD9B27A), isDark = true
        )
    ),
    IRIS(
        "Iris Clay",
        StudioSpec(
            surface = Color(0xFF1A1430), highlight = Color(0xFFD9C2FF), shadow = Color(0xFF080414),
            accent = Color(0xFF7C3AED), text = Color(0xFFF3EAFF), muted = Color(0xFFB8A0E8), isDark = true
        )
    );

    /** Resolve both modes explicitly; no colour family silently forces dark UI. */
    fun palette(darkTheme: Boolean): MgsPalette {
        // Matte graphite is the fresh-install default. Blue-to-indigo actions are
        // the only saturated surfaces; cyan is reserved for information and the
        // inherited live/success colors stay green. Light mode uses cool slate.
        if (this == MATTE_BLACK) return matteGraphitePalette(darkTheme)
        val saved = spec ?: return if (darkTheme) ClayDarkPalette else ClayPalette
        val hue = when (this) {
            SLATE -> if (darkTheme) Color(0xFFBCEAF5) else Color(0xFFAADCEB)
            PASTEL -> Color(0xFFCDC8FF)
            EMERALD -> Color(0xFFBEECDD)
            CORAL -> Color(0xFFFFD3C5)
            OBSIDIAN -> Color(0xFFF5CAE4)
            AMBER -> Color(0xFFFFD9A0)
            IRIS -> Color(0xFFD9C2FF)
            DEFAULT, MATTE_BLACK -> Color(0xFFE3D6FF)
        }
        val accent = when (this) {
            SLATE -> Color(0xFF006C88)
            PASTEL -> Color(0xFF5040BE)
            EMERALD -> Color(0xFF006C52)
            CORAL -> Color(0xFFA64131)
            OBSIDIAN -> Color(0xFF903A76)
            AMBER -> Color(0xFFA86200)
            IRIS -> Color(0xFF7C3AED)
            DEFAULT, MATTE_BLACK -> Color(0xFF7030D9)
        }
        return buildStudioPalette(saved.copy(
            surface = if (darkTheme) mixColor(hue, Color(0xFF110D20), .88f) else mixColor(hue, Color.White, if (this == SLATE) .32f else .42f),
            highlight = if (darkTheme) hue else Color.White,
            shadow = if (darkTheme) Color(0xFF05030C) else mixColor(hue, accent, .30f),
            accent = if (darkTheme) mixColor(accent, hue, .62f) else accent,
            text = if (darkTheme) Color(0xFFF8F3FF) else if (this == SLATE) Color(0xFF102D3B) else Color(0xFF211832),
            muted = if (darkTheme) Color(0xFFD5CCE5) else if (this == SLATE) Color(0xFF385666) else Color(0xFF514461),
            isDark = darkTheme
        ))
    }

    companion object {
        /** The choice with this picker label. An unknown label falls back to DEFAULT. */
        fun fromLabel(label: String): StudioPalette =
            values().firstOrNull { it.label == label } ?: DEFAULT
    }
}

/**
 * New-install graphite family. Semantic success/live, warning and danger roles
 * are inherited from the established mode palette; only brand and information
 * accents are changed. The same blue-indigo action gradient works in light and
 * dark mode with white labels at WCAG AA contrast.
 */
private fun matteGraphitePalette(darkTheme: Boolean): MgsPalette {
    val spec = if (darkTheme) {
        StudioSpec(
            surface = Color(0xFF171D27), highlight = Color(0xFF344256), shadow = Color(0xFF060A11),
            accent = Color(0xFF2563EB), text = Color(0xFFF2F5FA), muted = Color(0xFFB1BDCE), isDark = true
        )
    } else {
        StudioSpec(
            surface = Color(0xFFE5EBF2), highlight = Color.White, shadow = Color(0xFF8495AD),
            accent = Color(0xFF2563EB), text = Color(0xFF132235), muted = Color(0xFF465A74), isDark = false
        )
    }
    val base = buildStudioPalette(spec)
    val info = if (darkTheme) Color(0xFF46C8D8) else Color(0xFF095A74)
    return base.copy(
        primaryDeep = Color(0xFF5143B9),
        onPrimary = Color.White,
        accent = info,
        accentDeep = info,
        accentSoft = mixColor(info, base.surface, .82f)
    )
}

/** The six colours a studio theme is given. Status hues come from the base family for [isDark]. */
data class StudioSpec(
    val surface: Color,
    val highlight: Color,
    val shadow: Color,
    val accent: Color,
    val text: Color,
    val muted: Color,
    val isDark: Boolean
)

/** Text on a filled accent button. Chosen as the better of white or near-black. */
private val AccentLabelDark = Color(0xFF090D16)

/** WCAG contrast target for every ink and label. */
private const val INK_MIN_RATIO = 4.5

internal fun buildStudioPalette(sp: StudioSpec): MgsPalette {
    val base = if (sp.isDark) ClayDarkPalette else ClayPalette
    val s = sp.surface
    val h = sp.highlight
    val d = sp.shadow
    val a = sp.accent
    val t = sp.text
    val m = sp.muted

    // Dark root is true black; the tinted surface carries the palette hue so a palette
    // switch is visible on cards/controls rather than washing out a dimmed tinted root.
    val background = if (sp.isDark) Color(0xFF060608) else mixColor(s, Color.White, 0.5f)
    val surfaceDeep = if (sp.isDark) mixColor(s, d, 0.2f) else mixColor(s, d, 0.2f)
    val elevated = if (sp.isDark) mixColor(s, h, 0.14f) else mixColor(s, h, 0.5f)
    val inset = if (sp.isDark) mixColor(s, d, 0.4f) else mixColor(s, d, 0.35f)
    val primarySoft = mixColor(a, s, 0.82f)

    // Status and info hues come from the base family for this mode, so they keep their meaning.
    val infoRaw = base.accent
    val successRaw = base.success
    val warningRaw = base.warning
    val dangerRaw = base.danger

    // Every surface an ink can sit on, including the soft status fills.
    val backs = listOf(
        background, s, surfaceDeep, elevated, inset, primarySoft,
        mixColor(infoRaw, s, 0.82f),
        mixColor(successRaw, s, 0.82f),
        mixColor(warningRaw, s, 0.82f),
        mixColor(dangerRaw, s, 0.82f)
    )
    fun ink(c: Color): Color = readableInk(c, t, backs)

    val onAccent = if (contrastRatio(Color.White, a) >= contrastRatio(AccentLabelDark, a)) {
        Color.White
    } else {
        AccentLabelDark
    }

    return base.copy(
        isDark = sp.isDark,
        background = background,
        backgroundDeep = mixColor(background, d, 0.25f),
        surface = s,
        surfaceDeep = surfaceDeep,
        elevated = elevated,
        inset = inset,
        highlight = h,
        text = t,
        muted = ink(m),
        disabled = ink(mixColor(m, s, 0.35f)),
        primary = a,
        primaryDeep = mixColor(a, d, 0.3f),
        primaryInk = ink(a),
        primarySoft = primarySoft,
        onPrimary = onAccent,
        secondaryInk = ink(base.secondaryInk),
        accent = ink(infoRaw),
        accentDeep = ink(base.accentDeep),
        accentSoft = mixColor(infoRaw, s, 0.82f),
        success = ink(successRaw),
        successDeep = ink(base.successDeep),
        successSoft = mixColor(successRaw, s, 0.82f),
        warning = ink(warningRaw),
        warningDeep = ink(base.warningDeep),
        warningSoft = mixColor(warningRaw, s, 0.82f),
        danger = ink(dangerRaw),
        dangerDeep = ink(base.dangerDeep),
        dangerSoft = mixColor(dangerRaw, s, 0.82f),
        edge = mixColor(s, d, 0.25f),
        clayShadow = d,
        clayEdge = m,
        clayHighlight = h,
        clay = base.clay.copy(
            shadowColor = d.toArgb(),
            highlightColor = h.toArgb(),
            shadeColor = d.toArgb(),
            edgeColor = m.toArgb()
        ),
        material = MgsMaterial.CLAY
    )
}

/** Linear blend of [a] toward [b] by [t] (opaque result). */
internal fun mixColor(a: Color, b: Color, t: Float): Color = Color(
    red = a.red + (b.red - a.red) * t,
    green = a.green + (b.green - a.green) * t,
    blue = a.blue + (b.blue - a.blue) * t,
    alpha = 1f
)

/** WCAG contrast ratio between two opaque colours. */
internal fun contrastRatio(a: Color, b: Color): Double {
    val la = a.luminance().toDouble()
    val lb = b.luminance().toDouble()
    return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
}

/**
 * The first point on the blend from [c] to [text] that reaches 4.5:1 on every
 * backdrop. If c already passes, it is returned unchanged.
 */
internal fun readableInk(c: Color, text: Color, backs: List<Color>): Color {
    for (step in 0..100) {
        val candidate = mixColor(c, text, step / 100f)
        if (backs.all { contrastRatio(candidate, it) >= INK_MIN_RATIO }) return candidate
    }
    return text
}

/** Deep action stop, clamped toward the primary until the actual button ink
 * stays WCAG AA across both plateaus of the balanced gradient. */
internal fun MgsPalette.safePrimaryGradientEnd(): Color {
    for (step in 100 downTo 0) {
        val candidate = mixColor(primary, primaryDeep, step / 100f)
        if (contrastRatio(onPrimary, candidate) >= INK_MIN_RATIO) return candidate
    }
    return primary
}
