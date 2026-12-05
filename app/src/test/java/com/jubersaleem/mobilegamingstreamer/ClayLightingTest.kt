package com.jubersaleem.mobilegamingstreamer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure lighting maths (ClayLighting.kt), ported from ProGlassAutomation 3.0
 * ThemeStudio-9. The token tests pin the source values so a retune is deliberate.
 */
class ClayLightingTest {

    private val fill = 0xFFE4DCF4.toInt()

    private fun settings(recessed: Boolean = false) = ClayMaterialSettings(
        fill = fill,
        shadow = 0xFF675080.toInt(),
        bevelWidth = 12.0,
        lightAngle = 135.0,
        lightElevation = 45.0,
        highlight = 0.58,
        shade = 0.22,
        gloss = 0.22,
        glossFocus = 28.0,
        curvature = 1.2,
        balanced = false,
        recessed = recessed
    )

    private val radii = doubleArrayOf(20.0, 20.0, 20.0, 20.0)

    private fun model(recessed: Boolean = false) =
        ClayLightingModel(100.0, 60.0, radii, settings(recessed), normalizeLimit = 40.0)

    private fun luma(argb: Int): Int =
        ((argb shr 16) and 0xFF) + ((argb shr 8) and 0xFF) + (argb and 0xFF)

    @Test
    fun theInteriorIsTheFillColour() {
        assertEquals(fill, model().sample(50.0, 30.0))
    }

    @Test
    fun theLeftSideOfTheBevelIsLitAndTheRightSideIsShaded() {
        // With a 45-degree light, the outer few pixels graze and read slightly shaded;
        // the lit band sits about 4-11 px in (ProGlass model). Probe 8 px in.
        val m = model()
        assertTrue("left bevel should be brighter than the fill", luma(m.sample(8.0, 30.0)) > luma(fill))
        assertTrue("right bevel should be darker than the fill", luma(m.sample(92.0, 30.0)) < luma(fill))
    }

    @Test
    fun aRecessedWellInvertsTheBevel() {
        val m = model(recessed = true)
        assertTrue("recessed left bevel should be darker", luma(m.sample(8.0, 30.0)) < luma(fill))
    }

    @Test
    fun pixelsOutsideTheRoundedOutlineAreTransparent() {
        // Corner centre is (20, 20) with radius 20; (0.5, 0.5) is outside the arc.
        assertEquals(0, model().sample(0.5, 0.5))
    }

    @Test
    fun radiiAreCappedAndNeverExceedHalfTheShortSide() {
        val r = ClayMath.normalizeRadii(100.0, 60.0, doubleArrayOf(80.0, 80.0, 80.0, 80.0), 40.0)
        // Cap = min(40, 60 * 0.45) = 27.
        r.forEach { assertEquals(27.0, it, 0.0001) }
    }

    @Test
    fun theBevelIsNineSlicedWithOneDirectionOfEachEdgeStrip() {
        val patches = ClayBevel.patches(100.0, 60.0, radii, settings(), normalizeLimit = 40.0)
        assertEquals(8, patches.size)
        patches.forEach { assertEquals(it.pixelWidth * it.pixelHeight, it.pixels.size) }
        // Order: TL, TR, BR, BL, top, bottom, left, right.
        assertEquals("top edge strip is one pixel across", 1, patches[4].pixelWidth)
        assertEquals("left edge strip is one pixel across", 1, patches[6].pixelHeight)
    }

    @Test
    fun noBevelIsDrawnForAZeroWidthOrTransparentFill() {
        val none = settings().let {
            ClayMaterialSettings(it.fill, it.shadow, 0.0, it.lightAngle, it.lightElevation, it.highlight,
                it.shade, it.gloss, it.glossFocus, it.curvature, it.balanced, it.recessed)
        }
        assertTrue(ClayBevel.patches(100.0, 60.0, radii, none, normalizeLimit = 40.0).isEmpty())
    }

    @Test
    fun lightTokensMatchProglassLightExtras() {
        assertEquals(0xFFA89CBC.toInt(), ClayLightTokens.shadowColor)
        assertEquals(0xFF675080.toInt(), ClayLightTokens.shadeColor)
        assertEquals(0xFF5A5478.toInt(), ClayLightTokens.edgeColor)
        assertEquals(0.58, ClayLightTokens.highlight, 0.0)
        assertEquals(0.22, ClayLightTokens.shade, 0.0)
        assertEquals(0.35, ClayLightTokens.rimOpacity, 0.0)
        assertEquals(ClayShadowLayer(14.0, 3.0, 315.0, 0.20), ClayLightTokens.cardShadow)
        assertEquals(ClayShadowLayer(10.0, 2.0, 315.0, 0.16), ClayLightTokens.controlShadow)
        assertEquals(ClayShadowLayer(18.0, 5.0, 315.0, 0.24), ClayLightTokens.liftShadow)
        assertEquals(12.0, ClayLightTokens.insetCard, 0.0)
        assertEquals(5.0, ClayLightTokens.insetControl, 0.0)
        assertEquals(2.0, ClayLightTokens.insetChip, 0.0)
    }

    @Test
    fun darkTokensMatchProglassDarkExtras() {
        // Dark tokens were deliberately retuned for the true-black cool dark root
        // (ClayLighting.kt ClayDarkTokens): shadow/edge are cool near-black/grey so
        // clay bevels read against the black background, and the shadow layer
        // opacities were raised slightly. Lighting maths is unchanged.
        assertEquals(0xFF050507.toInt(), ClayDarkTokens.shadowColor)
        assertEquals(0xFF3A3A48.toInt(), ClayDarkTokens.highlightColor)
        assertEquals(0xFF3A3A48.toInt(), ClayDarkTokens.edgeColor)
        assertEquals(0.26, ClayDarkTokens.highlight, 0.0)
        assertEquals(0.40, ClayDarkTokens.shade, 0.0)
        assertEquals(ClayShadowLayer(14.0, 3.0, 315.0, 0.42), ClayDarkTokens.cardShadow)
        assertEquals(ClayShadowLayer(10.0, 2.0, 315.0, 0.34), ClayDarkTokens.controlShadow)
        assertEquals(ClayShadowLayer(18.0, 5.0, 315.0, 0.50), ClayDarkTokens.liftShadow)
    }
}
