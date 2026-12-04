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
    fun neumorphismKeepsSeparatePagePlateAndWellRoles() {
        for (base in listOf(ClayPalette, ClayDarkPalette)) {
            val neu = base.withMaterial(MgsMaterial.NEUMORPHISM)
            assertEquals(MgsMaterial.NEUMORPHISM, neu.material)
            assertEquals(base.background, neu.background)
            assertEquals(base.surface, neu.surface)
            assertEquals(base.elevated, neu.elevated)
            assertEquals(base.inset, neu.inset)
            assertTrue(neu.surface != neu.inset)
            // Text colours are unchanged, so contrast is still the palette's own.
            assertEquals(base.text, neu.text)
        }
    }

    @Test
    fun glassKeepsSurfacesAndTextAndOnlyNudgesInk() {
        for (base in listOf(ClayPalette, ClayDarkPalette)) {
            val glass = base.withMaterial(MgsMaterial.GLASS)
            assertEquals(MgsMaterial.GLASS, glass.material)
            assertEquals(base.surface, glass.surface)
            assertEquals(base.background, glass.background)
            assertEquals(base.primary, glass.primary)
            assertEquals(base.secondary, glass.secondary)
            // Body text is never nudged; it already passes on the clear backdrop.
            assertEquals(base.text, glass.text)
        }
    }

    @Test
    fun inkNudgeMovesTowardBlackOnLightAndWhiteOnDark() {
        val lightBase = ClayPalette.warning
        val lightGlass = ClayPalette.withMaterial(MgsMaterial.GLASS).warning
        assertTrue(lightGlass.red <= lightBase.red && lightGlass.green <= lightBase.green)
        val darkBase = ClayDarkPalette.primaryInk
        val darkGlass = ClayDarkPalette.withMaterial(MgsMaterial.GLASS).primaryInk
        assertTrue(darkGlass.red >= darkBase.red && darkGlass.blue >= darkBase.blue)
    }

    @Test
    fun glassIsFullyClearOnEveryRankAndWell() {
        for (dark in listOf(false, true)) {
            assertEquals(0f, GlassTokens.fillAlpha(ClayRank.Card, dark), 0f)
            assertEquals(0f, GlassTokens.fillAlpha(ClayRank.Control, dark), 0f)
            assertEquals(0f, GlassTokens.fillAlpha(ClayRank.Chip, dark), 0f)
        }
        assertEquals(0f, GlassTokens.WELL_ALPHA, 0f)
    }

    @Test
    fun inkNudgeStaysWithinTheOfflineCheckedRange() {
        // Values checked offline (docs/THEME_ENGINE.md): light 0.06, dark 0.20.
        assertEquals(0.06f, GlassTokens.inkNudge(isDark = false), 0.0001f)
        assertEquals(0.20f, GlassTokens.inkNudge(isDark = true), 0.0001f)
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
