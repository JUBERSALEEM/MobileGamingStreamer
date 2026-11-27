package com.jubersaleem.mobilegamingstreamer

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Icons are tinted with the palette's primary colour (non-text graphics). WCAG 1.4.11
 * asks for 3:1 against the surface they sit on. Checked on the ambient backdrops a
 * glass surface uses (no fill, no sheen: the lowest case for a dark icon) and on the
 * hybrid composites.
 */
class IconTintContrastTest {

    private fun ratio(a: Color, b: Color): Double {
        val la = a.luminance().toDouble()
        val lb = b.luminance().toDouble()
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    private fun allPalettes(material: MgsMaterial): List<Pair<String, MgsPalette>> {
        val out = mutableListOf<Pair<String, MgsPalette>>()
        for (dark in listOf(false, true)) {
            out += "ProGlass-${if (dark) "dark" else "light"}" to
                StudioPalette.DEFAULT.palette(darkTheme = dark).withMaterial(material)
        }
        for (choice in StudioPalette.values().filter { it.spec != null }) {
            out += choice.name to choice.palette(darkTheme = true).withMaterial(material)
        }
        return out
    }

    private fun assertIconsReachThreeToOne(material: MgsMaterial, backdrops: (MgsPalette) -> List<Color>) {
        val failures = mutableListOf<String>()
        for ((name, p) in allPalettes(material)) {
            for (back in backdrops(p)) {
                val r = ratio(p.primary, back)
                if (r < 3.0) failures += "$name ${material.name} primary = ${"%.2f".format(r)}"
            }
        }
        assertTrue("Icon tint below 3:1: $failures", failures.isEmpty())
    }

    @Test
    fun glassIconsReachThreeToOneOnEveryAmbientBackdrop() {
        assertIconsReachThreeToOne(MgsMaterial.GLASS) { ambientBackdrops(it) }
    }

    @Test
    fun hybridIconsReachThreeToOneOnEveryComposite() {
        assertIconsReachThreeToOne(MgsMaterial.HYBRID) { hybridBackdrops(it) }
    }
}
