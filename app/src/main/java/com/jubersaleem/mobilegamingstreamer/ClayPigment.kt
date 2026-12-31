package com.jubersaleem.mobilegamingstreamer

import androidx.compose.ui.graphics.Color

/**
 * Multi-colour pastel clay pigments for per-card surfaces.
 *
 * The six light ramps are sampled from the reference claymorphism palette
 * (lavender #CFB8FF, blush #FEBED1, sky #ACDAFF, butter #FFE89C, coral #FFC1B2,
 * mint #B4EED4). Each ramp is harmonised toward the active [MgsPalette] so all
 * nine StudioPalettes and both modes retain their identity, while every card
 * gets its own distinct pastel volume. Dark ramps are the jewel-tone
 * counterparts that keep dark cards multi-coloured without lifting luminance.
 *
 * Reference ramps are pure Compose gradients — no PNG, no bitmap, no generated
 * image asset.
 */
enum class ClayPigment {
    Coral, Blush, Lavender, Butter, Sky, Mint;

    /** Three-stop top-left → centre → bottom-right clay gradient for this mode. */
    fun stops(p: MgsPalette): List<Color> {
        val ramp = if (p.isDark) darkRamp() else lightRamp()
        val target = if (p.isDark) p.primary else p.primarySoft
        val amount = if (p.isDark) 0.14f else 0.10f
        return ramp.map { mixColor(it, target, amount) }
    }

    /** Under-lit edge tone, used for the lower clay bevel and tinted cast shadow. */
    fun shade(p: MgsPalette): Color = stops(p).last()

    /** Cast-shadow tint derived from the pigment rather than flat black. */
    fun shadow(p: MgsPalette): Color =
        mixColor(shade(p), Color.Black, if (p.isDark) 0.45f else 0.28f)

    /** Circular icon pedestal: a white clay orb in light mode, elevated in dark. */
    fun badgeFill(p: MgsPalette): Color = if (p.isDark) p.elevated else Color.White

    /**
     * Deep hue-preserving icon ink, clamped to >= 3:1 (WCAG 1.4.11 non-text)
     * against the circular badge fill so provider and section icons stay legible.
     */
    fun badgeInk(p: MgsPalette): Color {
        val fill = badgeFill(p)
        val base = if (p.isDark) mixColor(shade(p), p.text, 0.35f) else shade(p)
        for (step in 0..100) {
            val candidate = mixColor(base, p.text, step / 100f)
            if (contrastRatio(candidate, fill) >= 3.0) return candidate
        }
        return p.text
    }

    /** Solid decorative pip for section labels and info tiles. */
    fun dot(p: MgsPalette): Color = mixColor(shade(p), p.primary, if (p.isDark) 0.18f else 0.10f)

    private fun lightRamp(): List<Color> = when (this) {
        Coral -> listOf(Color(0xFFFFD2C5), Color(0xFFF9A28F), Color(0xFFF08D7D))
        Blush -> listOf(Color(0xFFFFE0EA), Color(0xFFFEBED1), Color(0xFFF7A8C3))
        Lavender -> listOf(Color(0xFFEAE0FF), Color(0xFFCFB8FF), Color(0xFFBCA0FA))
        Butter -> listOf(Color(0xFFFFF6DC), Color(0xFFFFE89C), Color(0xFFF9D97E))
        Sky -> listOf(Color(0xFFE0F2FF), Color(0xFFACDAFF), Color(0xFF90C9FC))
        Mint -> listOf(Color(0xFFE0F9EC), Color(0xFFB4EED4), Color(0xFF98DFC0))
    }

    private fun darkRamp(): List<Color> = when (this) {
        Coral -> listOf(Color(0xFF5C2E2A), Color(0xFF4A2321), Color(0xFF381A19))
        Blush -> listOf(Color(0xFF5A2A3E), Color(0xFF472034), Color(0xFF351728))
        Lavender -> listOf(Color(0xFF3E2E5C), Color(0xFF302348), Color(0xFF231A36))
        Butter -> listOf(Color(0xFF574522), Color(0xFF44361B), Color(0xFF322814))
        Sky -> listOf(Color(0xFF22415E), Color(0xFF19324B), Color(0xFF122639))
        Mint -> listOf(Color(0xFF1C483A), Color(0xFF15382D), Color(0xFF0F2A22))
    }

    companion object {
        /** Deterministic neighbour-distinct card order, matching the reference rhythm. */
        private val CARD_ORDER = listOf(Lavender, Blush, Sky, Butter, Mint, Coral)

        /** Stable pigment for a card index; adjacent cards never share a hue. */
        fun forCard(index: Int): ClayPigment {
            val i = if (index >= 0) index else 0
            return CARD_ORDER[i % CARD_ORDER.size]
        }

        /** A hue guaranteed distinct from [parent], used for nested cards/rows. */
        fun nextInside(parent: ClayPigment): ClayPigment {
            val i = CARD_ORDER.indexOf(parent)
            return CARD_ORDER[(i + 3) % CARD_ORDER.size]
        }
    }
}

/**
 * A palette with every semantic ink clamped to WCAG AA (>= 4.5:1) across all
 * three stops of [pigment]. Provided to content inside a pigmented [ClaySurface]
 * via [LocalMgsPalette] so ordinary `p.text` / `p.muted` / `p.disabled` calls
 * stay readable on any pastel or dark jewel card without editing every screen.
 *
 * Base tokens (surface, primary, status fills, clay shadow/highlight) stay
 * unchanged so buttons, dialogs and nested neutral controls keep their identity.
 */
internal fun MgsPalette.forPigment(pigment: ClayPigment): MgsPalette {
    val backs = pigment.stops(this)
    fun ink(c: Color): Color = readableInk(c, text, backs)
    return copy(
        text = ink(text),
        muted = ink(muted),
        disabled = ink(disabled),
        primaryInk = ink(primaryInk),
        secondaryInk = ink(secondaryInk),
        accent = ink(accent),
        accentDeep = ink(accentDeep),
        success = ink(success),
        successDeep = ink(successDeep),
        warning = ink(warning),
        warningDeep = ink(warningDeep),
        danger = ink(danger),
        dangerDeep = ink(dangerDeep)
    )
}
