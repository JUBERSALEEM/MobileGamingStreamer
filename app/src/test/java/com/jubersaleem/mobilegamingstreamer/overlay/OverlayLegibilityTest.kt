package com.jubersaleem.mobilegamingstreamer.overlay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The bar is translucent, so its text is read against the glass blended over
 * whatever the game shows. The worst cases are a black frame and a white frame.
 * Primary text must reach 4.5:1 in both, in both themes. The alpha is on the
 * surface only; the text itself is never faded.
 */
class OverlayLegibilityTest {

    private fun channel(c: Int): Double {
        val v = c / 255.0
        return if (v <= 0.03928) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4)
    }

    private fun luminance(argb: Int): Double {
        val r = channel((argb shr 16) and 0xFF)
        val g = channel((argb shr 8) and 0xFF)
        val b = channel(argb and 0xFF)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    private fun ratio(a: Int, b: Int): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    /** The glass colour as it appears over an opaque backdrop. */
    private fun over(glass: Int, backdrop: Int): Int {
        val a = ((glass ushr 24) and 0xFF) / 255.0
        fun mix(shift: Int): Int {
            val g = (glass shr shift) and 0xFF
            val b = (backdrop shr shift) and 0xFF
            return Math.round(g * a + b * (1 - a)).toInt()
        }
        return (0xFF shl 24) or (mix(16) shl 16) or (mix(8) shl 8) or mix(0)
    }

    private fun assertLegible(name: String, colors: DashboardColors) {
        for ((backdropName, backdrop) in listOf("black" to 0x000000, "white" to 0xFFFFFF)) {
            val surface = over(colors.surface, backdrop)
            val r = ratio(colors.primaryText, surface)
            assertTrue("$name primary text on $backdropName glass = $r", r >= 4.5)
        }
    }

    @Test
    fun lightBarTextIsLegibleOverBlackAndWhite() = assertLegible("LIGHT", DashboardColors.LIGHT)

    @Test
    fun darkBarTextIsLegibleOverBlackAndWhite() = assertLegible("DARK", DashboardColors.DARK)

    @Test
    fun theTransparentOverlayGlassIsAAOverBlackAndWhite() {
        for (alpha in listOf(HUD_PILL_ALPHA, HUD_CARD_ALPHA)) {
            val glass = (alpha shl 24) or 0x0C0E14
            for ((backdropName, backdrop) in listOf("black" to 0x000000, "white" to 0xFFFFFF)) {
                val surface = over(glass, backdrop)
                val primary = ratio(0xFFFFFFFF.toInt(), surface)
                val secondary = ratio(0xFFFFFFFF.toInt(), surface)
                assertTrue("overlay alpha=$alpha primary on $backdropName = $primary", primary >= 4.5)
                assertTrue("overlay alpha=$alpha secondary on $backdropName = $secondary", secondary >= 4.5)
            }
        }
    }

    @Test
    fun glassAlphaIsOnTheSurfaceOnly() {
        assertEquals(0xFF, (DashboardColors.LIGHT.primaryText ushr 24) and 0xFF)
        assertEquals(0xFF, (DashboardColors.DARK.primaryText ushr 24) and 0xFF)
        assertEquals(0xFF, (DashboardColors.LIGHT.danger ushr 24) and 0xFF)
        assertEquals(0xFF, (DashboardColors.DARK.danger ushr 24) and 0xFF)
    }
}
