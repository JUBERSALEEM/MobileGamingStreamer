package com.jubersaleem.mobilegamingstreamer

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * WCAG contrast for text on glass. A glass surface is its fill composited over the
 * ambient backdrop, and the backdrop is a colour spot over either the top or the
 * bottom of the root wash. This test checks every combination the material can
 * draw, using the same [GlassTokens] values that the drawing code reads.
 *
 * Body text and every status ink must reach 4.5:1 on every surface and base.
 */
class GlassContrastTest {

    private fun ratio(a: Color, b: Color): Double {
        val la = a.luminance().toDouble()
        val lb = b.luminance().toDouble()
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    private fun tint(p: MgsPalette, role: GlassSpotRole): Color = when (role) {
        GlassSpotRole.PRIMARY -> p.primary
        GlassSpotRole.ACCENT -> p.accent
        GlassSpotRole.SECONDARY -> p.secondary
    }

    /** Every backdrop colour a glass surface can sit on: the wash ends, with and without each spot. */
    private fun backdrops(p: MgsPalette): List<Color> {
        val bases = listOf(p.background, p.surfaceDeep)
        val out = mutableListOf<Color>()
        for (base in bases) {
            out += base
            for (spot in GlassTokens.SPOTS) {
                out += GlassTokens.composite(tint(p, spot.role), GlassTokens.spotAlpha(p.isDark), base)
            }
        }
        return out
    }

    private fun assertGlassTextPasses(name: String, p: MgsPalette) {
        val inks = mapOf(
            "text" to p.text,
            "muted" to p.muted,
            "primaryInk" to p.primaryInk,
            "secondaryInk" to p.secondaryInk,
            "accent" to p.accent,
            "danger" to p.danger,
            "success" to p.success,
            "warning" to p.warning
        )
        val fills = mapOf(
            "card" to Pair(p.surface, GlassTokens.fillAlpha(ClayRank.Card, p.isDark)),
            "control" to Pair(p.surface, GlassTokens.fillAlpha(ClayRank.Control, p.isDark)),
            "chip" to Pair(p.elevated, GlassTokens.fillAlpha(ClayRank.Chip, p.isDark)),
            "well" to Pair(p.inset, GlassTokens.WELL_ALPHA)
        )
        val failures = mutableListOf<String>()
        for ((fillName, fill) in fills) {
            for (under in backdrops(p)) {
                val surface = GlassTokens.composite(fill.first, fill.second, under)
                for ((inkName, ink) in inks) {
                    val r = ratio(ink, surface)
                    if (r < 4.5) failures += "$name $fillName $inkName = ${"%.2f".format(r)}"
                }
            }
        }
        assertTrue("Glass text below 4.5:1: $failures", failures.isEmpty())
    }

    @Test
    fun lightGlassTextMeetsAaOnEveryFillAndBackdrop() = assertGlassTextPasses("LIGHT", ClayPalette)

    @Test
    fun darkGlassTextMeetsAaOnEveryFillAndBackdrop() = assertGlassTextPasses("DARK", ClayDarkPalette)

    @Test
    fun spotsStayBelowTheirFullTintSoTheBackdropReadsAsAField() {
        for (p in listOf(ClayPalette, ClayDarkPalette)) {
            assertTrue(GlassTokens.spotAlpha(p.isDark) in 0.05f..0.3f)
        }
    }
}
