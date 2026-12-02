package com.jubersaleem.mobilegamingstreamer

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MgsStyleEngineTest {

    private fun ratio(a: Color, b: Color): Double {
        val la = a.luminance().toDouble()
        val lb = b.luminance().toDouble()
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    @Test
    fun restIsRaisedAndUnselected() {
        assertEquals(0f, MgsSurfaceState.REST.depth, 0f)
        assertEquals(MgsSurfaceState(), MgsSurfaceState.REST)
    }

    @Test
    fun selectedSurfaceSitsInItsWellAndPressedFollowsTheFinger() {
        assertEquals(1f, MgsSurfaceState(selected = true).depth, 0f)
        assertEquals(0.5f, MgsSurfaceState(pressed = 0.5f).depth, 1e-6f)
        assertEquals(1f, MgsSurfaceState(pressed = 1f).depth, 0f)
    }

    @Test
    fun depthIsClampedToTheUnitRange() {
        assertEquals(0f, MgsSurfaceState(pressed = -0.3f).depth, 0f)
        assertEquals(1f, MgsSurfaceState(pressed = 4f).depth, 0f)
    }

    @Test
    fun pressedSheenDimsAndNeverGoesNegative() {
        assertEquals(1f, GlassTokens.pressedSheenScale(0f), 0f)
        assertEquals(0.5f, GlassTokens.pressedSheenScale(1f), 1e-6f)
        assertEquals(0.5f, GlassTokens.pressedSheenScale(9f), 1e-6f)
    }

    @Test
    fun darkGlassHasNoSheenOrTintSoItsTextStaysReadable() {
        val dark = MgsStyleEngine.recipe(ClayDarkPalette)
        assertEquals(0f, dark.glassSheenAlpha, 0f)
        assertEquals(0f, dark.glassSelectedTint.alpha, 0f)
        val light = MgsStyleEngine.recipe(ClayPalette)
        assertTrue(light.glassSheenAlpha > 0f)
        assertTrue(light.glassSelectedTint.alpha > 0f)
    }

    @Test
    fun focusRingMeetsNonTextContrastOnEveryBackdrop() {
        // WCAG 2.2 SC 1.4.11: a focus indicator needs 3:1 against adjacent colours.
        for (p in listOf(ClayPalette, ClayDarkPalette)) {
            val ring = MgsStyleEngine.recipe(p).focusRing
            for (backdrop in listOf(p.background, p.surfaceDeep, p.surface)) {
                val r = ratio(ring, backdrop)
                assertTrue("focus ring ${p.isDark} on backdrop = ${"%.2f".format(r)}", r >= 3.0)
            }
        }
    }

    @Test
    fun recipeTakesItsAccentFromThePalette() {
        for (p in listOf(ClayPalette, ClayDarkPalette)) {
            val recipe = MgsStyleEngine.recipe(p)
            assertEquals(p.primary, recipe.accent)
            assertEquals(p.primary, recipe.focusRing)
            assertTrue(recipe.hybridBorder.alpha in 0.05f..0.5f)
            assertEquals(MgsStyleEngine.FOCUS_WIDTH_DP, recipe.focusWidthDp, 0f)
        }
    }
}
