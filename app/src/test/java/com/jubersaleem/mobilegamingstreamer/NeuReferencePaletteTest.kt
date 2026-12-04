package com.jubersaleem.mobilegamingstreamer

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.*
import org.junit.Test

class NeuReferencePaletteTest {
    @Test fun defaultNeuIsLavenderWithSeparateSurfaceRoles() {
        val p = referenceNeuPalette(ClayPalette, StudioPalette.DEFAULT).withMaterial(MgsMaterial.NEUMORPHISM)
        assertEquals(Color(0xFFE7E1F2), p.background)
        assertEquals(Color(0xFFE9E3F3), p.surface)
        assertEquals(Color(0xFF7C30E8), p.primary)
        assertTrue(p.elevated.luminance() > p.surface.luminance())
        assertTrue(p.surface.luminance() > p.inset.luminance())
        assertTrue(p.background != p.surface)
    }
    @Test fun customPigmentIsNotOverwrittenByTheDefaultReference() {
        val base = StudioPalette.EMERALD.palette(false)
        assertEquals(base, referenceNeuPalette(base, StudioPalette.EMERALD))
    }
    @Test fun lightAndDarkNeuBodyAndCaptionRemainReadable() {
        for (base in listOf(ClayPalette, ClayDarkPalette)) {
            val p = referenceNeuPalette(base, StudioPalette.DEFAULT)
            for (ink in listOf(p.text, p.muted, p.primaryInk)) for (back in listOf(p.background, p.surface, p.inset)) {
                val a = ink.luminance(); val b = back.luminance()
                assertTrue("Ink contrast below 4.5:1", (maxOf(a,b) + .05f) / (minOf(a,b) + .05f) >= 4.5f)
            }
        }
    }
}
