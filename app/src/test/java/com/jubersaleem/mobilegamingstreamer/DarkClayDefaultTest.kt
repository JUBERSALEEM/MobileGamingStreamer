package com.jubersaleem.mobilegamingstreamer

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DarkClayDefaultTest {
    @Test fun defaultDarkClayUsesTheActualBlackPaletteAtTheThemeBoundary() {
        val palette = resolveStudioPalette(ThemePrefs.decodePalette(null), true, ThemePrefs.decodeMaterial(null))
        assertEquals(MgsMaterial.CLAY, palette.material)
        assertEquals(ClayDarkPalette.background, palette.background)
        assertEquals(Color(0xFF060608), palette.background)
        assertEquals(Color(0xFF15161A), palette.surface)
        assertEquals(Color(0xFF202126), palette.elevated)
        assertEquals(Color(0xFF08090B), palette.inset)
        assertEquals(Color(0xFFE6E8EC), palette.primary)
        assertEquals(StudioPalette.MATTE_BLACK, ThemePrefs.decodePalette(null))
        assertEquals(ThemeMode.DARK, ThemePrefs.decode(null))
        assertTrue(ThemePrefs.isDark(ThemeMode.SYSTEM, true))
        assertTrue(ThemePrefs.isDark(ThemeMode.DARK, false))
    }

    @Test fun explicitlySelectedDarkColourFamiliesRemainIntact() {
        for (family in StudioPalette.values()) {
            val expected = family.palette(true)
            val resolved = resolveStudioPalette(family, true, MgsMaterial.CLAY)
            assertEquals(family.name, expected.surface, resolved.surface)
            assertEquals(family.name, expected.background, resolved.background)
        }
    }

    @Test fun neutralDarkShoulderShadesToBlackNotTheLavenderAccent() {
        val palette = resolveStudioPalette(StudioPalette.DEFAULT, true, MgsMaterial.CLAY)
        val shade = ClayEngineSpec.resolve(2, true, false, false, 0f, false).shade
        assertEquals(mixColor(palette.surface, Color.Black, shade),
            clayLowerTone(palette, palette.surface, false, ClayRank.Card, shade))
    }

    @Test fun lightClayLowerTonesUseTheCurrentMaterialMixes() {
        val palette = resolveStudioPalette(StudioPalette.DEFAULT, false, MgsMaterial.CLAY)
        // Commit 9a2b88e deliberately refined the light neutral-card mixing;
        // keep the regression tied to those current material values.
        assertEquals(mixColor(palette.surface, palette.primary, .20f),
            clayLowerTone(palette, palette.surface, false, ClayRank.Card, .22f))
        assertEquals(mixColor(palette.surface, palette.primary, .12f),
            clayLowerTone(palette, palette.surface, false, ClayRank.Control, .14f))
        assertEquals(mixColor(palette.primary, palette.primaryDeep, .14f),
            clayLowerTone(palette, palette.primary, true, ClayRank.Control, .14f))
    }
}
