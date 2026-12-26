package com.jubersaleem.mobilegamingstreamer

import androidx.compose.ui.graphics.Color

/**
 * Semantic pigment roles for the colourful clay design system.
 *
 * Every value resolves from the active [MgsPalette], so switching Light/Dark or
 * any [StudioPalette] recolours icons, headers, badges, tiles and status pills
 * together. No role hardcodes an RGB value and no role requires an image asset:
 * colour is produced by the palette and sculpted by [clayMaterial].
 */
enum class ClayAccent {
    Primary, Secondary, Info, Success, Warning, Danger;

    /** Tinted container for a circular icon orb or a soft status surface. */
    fun container(p: MgsPalette): Color = when (this) {
        Primary -> p.primarySoft
        Secondary -> p.successSoft
        Info -> p.accentSoft
        Success -> p.successSoft
        Warning -> p.warningSoft
        Danger -> p.dangerSoft
    }

    /** Contrast-safe ink for an icon or label drawn on [container]. */
    fun ink(p: MgsPalette): Color = when (this) {
        Primary -> p.primaryInk
        Secondary -> p.secondaryInk
        Info -> p.accentDeep
        Success -> p.successDeep
        Warning -> p.warningDeep
        Danger -> p.dangerDeep
    }

    /** Saturated solid fill for a raised clay orb or a coloured dot. */
    fun solid(p: MgsPalette): Color = when (this) {
        Primary -> p.primary
        Secondary -> p.secondary
        Info -> p.accent
        Success -> p.success
        Warning -> p.warning
        Danger -> p.danger
    }

    /**
     * A restrained colour wash over a clay card or tile, blended toward the
     * contrast-validated soft container rather than the saturated pigment.
     * All 18 palette/mode combinations keep every semantic ink at WCAG AA
     * (>= 4.5:1) on this derived surface.
     */
    fun cardTint(p: MgsPalette, base: Color = p.surface): Color =
        mixColor(base, container(p), if (p.isDark) 0.45f else 0.55f)
}

/** Resolve a [ClayTone] to its matching pigment role, so status and section accents agree. */
internal fun ClayTone.accent(): ClayAccent = when (this) {
    ClayTone.Live -> ClayAccent.Info
    ClayTone.Active -> ClayAccent.Success
    ClayTone.Idle -> ClayAccent.Primary
    ClayTone.Accent -> ClayAccent.Primary
    ClayTone.Info -> ClayAccent.Info
    ClayTone.Warning -> ClayAccent.Warning
    ClayTone.Alert -> ClayAccent.Danger
}
