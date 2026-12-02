package com.jubersaleem.mobilegamingstreamer

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hybrid Clay-Glass: a 64% blurred surface. Every ink and text colour must reach
 * WCAG 4.5:1 on every hybrid composite, for ProGlass and every studio palette.
 */
class HybridMaterialTest {

    private fun ratio(a: Color, b: Color): Double {
        val la = a.luminance().toDouble()
        val lb = b.luminance().toDouble()
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    private fun allPalettes(): List<Pair<String, MgsPalette>> {
        val out = mutableListOf<Pair<String, MgsPalette>>()
        for (dark in listOf(false, true)) {
            out += "ProGlass-${if (dark) "dark" else "light"}" to
                StudioPalette.DEFAULT.palette(darkTheme = dark).withMaterial(MgsMaterial.HYBRID)
        }
        for (choice in StudioPalette.values().filter { it.spec != null }) {
            out += choice.name to choice.palette(darkTheme = true).withMaterial(MgsMaterial.HYBRID)
        }
        return out
    }

    @Test
    fun hybridInksReachAaOnEveryHybridComposite() {
        val failures = mutableListOf<String>()
        for ((name, p) in allPalettes()) {
            val backs = hybridBackdrops(p)
            val inks = listOf(
                "text" to p.text, "muted" to p.muted, "disabled" to p.disabled,
                "primaryInk" to p.primaryInk, "secondaryInk" to p.secondaryInk,
                "accent" to p.accent, "danger" to p.danger, "success" to p.success,
                "warning" to p.warning
            )
            for ((inkName, ink) in inks) {
                for (back in backs) {
                    val r = ratio(ink, back)
                    if (r < 4.5) failures += "$name $inkName = ${"%.2f".format(r)}"
                }
            }
        }
        assertTrue("Hybrid ink below 4.5:1: $failures", failures.isEmpty())
    }

    @Test
    fun hybridFillIsMostlyOpaqueButNotGlass() {
        assertTrue(GlassTokens.HYBRID_FILL_ALPHA in 0.5f..0.8f)
        assertEquals(0f, GlassTokens.fillAlpha(ClayRank.Card, isDark = false), 0f)
    }

    @Test
    fun hybridKeepsSurfacesAndTextAndNudgesOnlyInk() {
        for (base in listOf(ClayPalette, ClayDarkPalette)) {
            val hybrid = base.withMaterial(MgsMaterial.HYBRID)
            assertEquals(MgsMaterial.HYBRID, hybrid.material)
            assertEquals(base.surface, hybrid.surface)
            assertEquals(base.background, hybrid.background)
            assertEquals(base.text, hybrid.text)
        }
    }

    @Test
    fun decodeReadsHybridAndStillFallsBackToClay() {
        assertEquals(MgsMaterial.HYBRID, ThemePrefs.decodeMaterial("HYBRID"))
        assertEquals(MgsMaterial.HYBRID, ThemePrefs.decodeMaterial(" hybrid "))
        assertEquals(MgsMaterial.CLAY, ThemePrefs.decodeMaterial("bogus"))
        assertEquals(MgsMaterial.CLAY, ThemePrefs.decodeMaterial(null))
    }
}
