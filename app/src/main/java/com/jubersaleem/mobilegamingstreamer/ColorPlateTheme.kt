package com.jubersaleem.mobilegamingstreamer

import androidx.compose.ui.graphics.Color

/**
 * The Compose side of the color plates: applies a [ColorPlateSpec]'s
 * accent system to one of the clay palettes.
 *
 * Surfaces, text, shadows and the semantic status colours are NOT
 * touched — a plate re-skins the accents (primary/secondary/accent
 * families) only, so contrast and status truth stay the ProGlass
 * values. See [ColorPlateRegistry] for the pure specs and the
 * contrast contract.
 */
object ColorPlateTheme {

    /**
     * The palette for one plate in one mode. The default plate returns
     * the base clay palette unchanged (identity, not a copy — so the
     * existing palette identity checks keep their behaviour where they
     * are still used).
     */
    fun paletteFor(plateId: String?, dark: Boolean): MgsPalette {
        val base = if (dark) ClayDarkPalette else ClayPalette
        val spec = ColorPlateRegistry.resolve(plateId)
        if (spec.isDefault) return base
        return base.withPlate(spec)
    }

    /** How strongly the plate washes the main cards. */
    private const val CARD_TINT_ALPHA_LIGHT = 0.10f
    private const val CARD_TINT_ALPHA_DARK = 0.16f

    /** The floating HUD badge gradient for a plate (top → mid → bottom ARGB). */
    fun hudBadge(plateId: String?): Triple<Int, Int, Int> {
        val spec = ColorPlateRegistry.resolve(plateId)
        return Triple(spec.hudTop, spec.hudMid, spec.hudBottom)
    }

    private fun MgsPalette.withPlate(spec: ColorPlateSpec): MgsPalette = if (isDark) {
        copy(
            primary = Color(spec.darkPrimary),
            primaryDeep = Color(spec.darkPrimaryDeep),
            primaryInk = Color(spec.darkPrimaryInk),
            primarySoft = Color(spec.darkPrimarySoft),
            onPrimary = Color(spec.darkOnPrimary),
            secondary = Color(spec.darkSecondary),
            secondaryDeep = Color(spec.darkSecondaryDeep),
            secondaryInk = Color(spec.darkSecondaryInk),
            accent = Color(spec.darkAccent),
            accentDeep = Color(spec.darkAccentDeep),
            accentSoft = Color(spec.darkAccentSoft),
            cardTint = Color(spec.hudMid).copy(alpha = CARD_TINT_ALPHA_DARK)
        )
    } else {
        copy(
            primary = Color(spec.lightPrimary),
            primaryDeep = Color(spec.lightPrimaryDeep),
            primaryInk = Color(spec.lightPrimaryInk),
            primarySoft = Color(spec.lightPrimarySoft),
            onPrimary = Color(spec.lightOnPrimary),
            secondary = Color(spec.lightSecondary),
            secondaryDeep = Color(spec.lightSecondaryDeep),
            secondaryInk = Color(spec.lightSecondaryInk),
            accent = Color(spec.lightAccent),
            accentDeep = Color(spec.lightAccentDeep),
            accentSoft = Color(spec.lightAccentSoft),
            cardTint = Color(spec.hudMid).copy(alpha = CARD_TINT_ALPHA_LIGHT)
        )
    }
}
