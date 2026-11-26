package com.jubersaleem.mobilegamingstreamer

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MgsMaterialTokensTest {

    @Test
    fun clayIsTheDefaultAndKeepsThePaletteUnchanged() {
        assertEquals(MgsMaterial.CLAY, ClayPalette.material)
        assertEquals(MgsMaterial.CLAY, ClayDarkPalette.material)
        assertEquals(ClayPalette, ClayPalette.withMaterial(MgsMaterial.CLAY))
        assertEquals(ClayDarkPalette, ClayDarkPalette.withMaterial(MgsMaterial.CLAY))
    }

    @Test
    fun neumorphismUsesOneToneSoEverySurfaceEqualsTheBackground() {
        for (base in listOf(ClayPalette, ClayDarkPalette)) {
            val neu = base.withMaterial(MgsMaterial.NEUMORPHISM)
            assertEquals(MgsMaterial.NEUMORPHISM, neu.material)
            assertEquals(neu.background, neu.surface)
            assertEquals(neu.background, neu.elevated)
            assertEquals(neu.background, neu.inset)
            // Text colours are unchanged, so contrast is still the palette's own.
            assertEquals(base.text, neu.text)
        }
    }

    @Test
    fun glassKeepsThePaletteColoursAndOnlyChangesTheMaterial() {
        val glass = ClayPalette.withMaterial(MgsMaterial.GLASS)
        assertEquals(MgsMaterial.GLASS, glass.material)
        assertEquals(ClayPalette.surface, glass.surface)
        assertEquals(ClayPalette.background, glass.background)
    }

    @Test
    fun fillOpacityStaysInTheTranslucentRangeAndRisesWithRank() {
        for (dark in listOf(false, true)) {
            val card = GlassTokens.fillAlpha(ClayRank.Card, dark)
            val control = GlassTokens.fillAlpha(ClayRank.Control, dark)
            val chip = GlassTokens.fillAlpha(ClayRank.Chip, dark)
            listOf(card, control, chip, GlassTokens.WELL_ALPHA).forEach {
                assertTrue("alpha $it must be translucent but readable", it in 0.5f..0.95f)
            }
            assertTrue(card <= control && control <= chip)
            assertTrue(GlassTokens.WELL_ALPHA >= chip)
        }
    }

    @Test
    fun glassHasThreeAmbientSpotsInsideTheCanvas() {
        assertEquals(3, GlassTokens.SPOTS.size)
        GlassTokens.SPOTS.forEach { spot ->
            assertTrue(spot.fx in 0f..1f)
            assertTrue(spot.fy in 0f..1f)
            assertTrue(spot.radiusFrac > 0f)
        }
        assertEquals(
            setOf(GlassSpotRole.PRIMARY, GlassSpotRole.ACCENT, GlassSpotRole.SECONDARY),
            GlassTokens.SPOTS.map { it.role }.toSet()
        )
    }

    @Test
    fun compositeOfAnOpaqueTopIsTheTopAndAClearTopIsTheUnder() {
        val top = Color(0xFF102030)
        val under = Color(0xFFF0F0F0)
        val full = GlassTokens.composite(top, 1f, under)
        assertEquals(top.red, full.red, 1e-6f)
        val none = GlassTokens.composite(top, 0f, under)
        assertEquals(under.red, none.red, 1e-6f)
    }

    @Test
    fun neumorphicShadowsGetSmallerWithRankAndTheLiftIsDeepest() {
        val card = NeuTokens.offsetDp(ClayRank.Card, lift = false)
        val control = NeuTokens.offsetDp(ClayRank.Control, lift = false)
        val chip = NeuTokens.offsetDp(ClayRank.Chip, lift = false)
        val lift = NeuTokens.offsetDp(ClayRank.Card, lift = true)
        assertTrue(chip < control && control < card && card < lift)
        assertTrue(NeuTokens.blurDp(ClayRank.Card, lift = true) > NeuTokens.blurDp(ClayRank.Card, lift = false))
        assertTrue(NeuTokens.shadeAlpha(isDark = true) > NeuTokens.shadeAlpha(isDark = false))
    }

    @Test
    fun materialPreferenceFallsBackToClayAndRoundTrips() {
        assertEquals(MgsMaterial.CLAY, ThemePrefs.decodeMaterial(null))
        assertEquals(MgsMaterial.CLAY, ThemePrefs.decodeMaterial(""))
        assertEquals(MgsMaterial.CLAY, ThemePrefs.decodeMaterial("chrome"))
        assertEquals(MgsMaterial.GLASS, ThemePrefs.decodeMaterial(" glass "))
        assertEquals(MgsMaterial.NEUMORPHISM, ThemePrefs.decodeMaterial("NEUMORPHISM"))
        MgsMaterial.values().forEach {
            assertEquals(it, ThemePrefs.decodeMaterial(ThemePrefs.encodeMaterial(it)))
        }
    }
}
