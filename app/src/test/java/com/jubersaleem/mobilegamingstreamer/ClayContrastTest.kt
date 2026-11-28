package com.jubersaleem.mobilegamingstreamer

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * WCAG 2.x contrast for every text colour the Clay screens draw on every
 * surface they sit on. Small text needs 4.5:1. The palettes were deepened or
 * lightened in one shade where ProGlass fell short; this test pins that.
 */
class ClayContrastTest {

    private fun ratio(a: Color, b: Color): Double {
        val la = a.luminance().toDouble()
        val lb = b.luminance().toDouble()
        val hi = maxOf(la, lb)
        val lo = minOf(la, lb)
        return (hi + 0.05) / (lo + 0.05)
    }

    private fun assertTextPairs(name: String, p: MgsPalette) {
        val inks = mapOf(
            "text" to p.text,
            "muted" to p.muted,
            "disabled" to p.disabled,
            "primaryInk" to p.primaryInk,
            "danger" to p.danger,
            "dangerDeep" to p.dangerDeep,
            "success" to p.success,
            "successDeep" to p.successDeep,
            "warning" to p.warning,
            "warningDeep" to p.warningDeep,
            "accent" to p.accent,
            "accentDeep" to p.accentDeep,
            "secondaryInk" to p.secondaryInk
        )
        val surfaces = mapOf(
            "background" to p.background,
            "surface" to p.surface,
            "surfaceDeep" to p.surfaceDeep,
            "elevated" to p.elevated,
            "inset" to p.inset
        )
        val failures = mutableListOf<String>()
        for ((inkName, ink) in inks) {
            for ((surfaceName, surface) in surfaces) {
                val r = ratio(ink, surface)
                if (r < 4.5) failures += "$name $inkName on $surfaceName = ${"%.2f".format(r)}"
            }
        }
        assertTrue("Text below 4.5:1: $failures", failures.isEmpty())
    }

    @Test
    fun lightClayTextMeetsAaOnEverySurface() = assertTextPairs("LIGHT", ClayPalette)

    @Test
    fun darkClayTextMeetsAaOnEverySurface() = assertTextPairs("DARK", ClayDarkPalette)

    @Test
    fun onPrimaryMeetsAaOnFilledButtons() {
        assertTrue(ratio(ClayPalette.onPrimary, ClayPalette.primary) >= 4.5)
        assertTrue(ratio(ClayDarkPalette.onPrimary, ClayDarkPalette.primary) >= 4.5)
    }
}
