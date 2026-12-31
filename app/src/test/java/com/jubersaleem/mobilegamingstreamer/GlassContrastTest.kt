package com.jubersaleem.mobilegamingstreamer

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * WCAG contrast for text on glass. A glass surface is its fill, then the accent
 * tint when selected, then the sheen, composited over the ambient backdrop. This
 * test checks every combination the material can draw, reading the same
 * [GlassTokens] and [MgsStyleEngine] values that the drawing code reads.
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

    private fun inks(p: MgsPalette): Map<String, Color> = mapOf(
        "text" to p.text,
        "muted" to p.muted,
        "primaryInk" to p.primaryInk,
        "secondaryInk" to p.secondaryInk,
        "accent" to p.accent,
        "danger" to p.danger,
        "success" to p.success,
        "warning" to p.warning
    )

    private fun assertGlassTextPasses(name: String, p: MgsPalette) {
        val recipe = MgsStyleEngine.recipe(p)
        val fills = mapOf(
            "card" to Pair(p.surface, GlassTokens.fillAlpha(ClayRank.Card, p.isDark)),
            "control" to Pair(p.surface, GlassTokens.fillAlpha(ClayRank.Control, p.isDark)),
            "chip" to Pair(p.elevated, GlassTokens.fillAlpha(ClayRank.Chip, p.isDark)),
            "well" to Pair(p.inset, GlassTokens.WELL_ALPHA)
        )
        val failures = mutableListOf<String>()
        for ((fillName, fill) in fills) {
            for (under in backdrops(p)) {
                val base = GlassTokens.composite(fill.first, fill.second, under)
                // Rest: fill plus full-area sheen, the worst case for the top of the card.
                val rest = GlassTokens.composite(Color.White, recipe.glassSheenAlpha, base)
                for ((inkName, ink) in inks(p)) {
                    val r = ratio(ink, rest)
                    if (r < 4.5) failures += "$name $fillName rest $inkName = ${"%.2f".format(r)}"
                }
                // Selected: accent tint, then the same sheen.
                val tinted = GlassTokens.composite(
                    recipe.glassSelectedTint,
                    recipe.glassSelectedTint.alpha,
                    base
                )
                val selected = GlassTokens.composite(Color.White, recipe.glassSheenAlpha, tinted)
                for ((inkName, ink) in inks(p)) {
                    val r = ratio(ink, selected)
                    if (r < 4.5) failures += "$name $fillName selected $inkName = ${"%.2f".format(r)}"
                }
            }
        }
        assertTrue("Glass text below 4.5:1: $failures", failures.isEmpty())
    }

    // Glass is checked on the GLASS palette, which carries the ink nudge the app renders.
    @Test
    fun lightGlassTextMeetsAaOnEveryFillAndBackdrop() =
        assertGlassTextPasses("LIGHT", ClayPalette.withMaterial(MgsMaterial.GLASS))

    @Test
    fun darkGlassTextMeetsAaOnEveryFillAndBackdrop() =
        assertGlassTextPasses("DARK", ClayDarkPalette.withMaterial(MgsMaterial.GLASS))

    @Test
    fun graphiteDefaultGlassTextMeetsAaAcrossBothModes() {
        for (dark in listOf(false, true)) {
            val palette = resolveStudioPalette(StudioPalette.MATTE_BLACK, dark, MgsMaterial.GLASS)
            assertGlassTextPasses(if (dark) "GRAPHITE DARK" else "GRAPHITE LIGHT", palette)
        }
    }

    @Test
    fun spotsStayBelowTheirFullTintSoTheBackdropReadsAsAField() {
        for (p in listOf(ClayPalette, ClayDarkPalette)) {
            assertTrue(GlassTokens.spotAlpha(p.isDark) in 0.05f..0.3f)
        }
    }
}
