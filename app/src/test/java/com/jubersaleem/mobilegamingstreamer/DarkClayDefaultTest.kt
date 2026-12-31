package com.jubersaleem.mobilegamingstreamer

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DarkClayDefaultTest {
    @Test fun freshInstallDarkClayUsesGraphiteAndBlueIndigoBrandTokensAtTheThemeBoundary() {
        val palette = resolveStudioPalette(ThemePrefs.decodePalette(null), true, ThemePrefs.decodeMaterial(null))
        assertEquals(MgsMaterial.CLAY, palette.material)
        assertEquals(ClayDarkPalette.background, palette.background)
        assertEquals(Color(0xFF060608), palette.background)
        val graphite = Color(0xFF171D27)
        val edgeLight = Color(0xFF344256)
        val shadow = Color(0xFF060A11)
        assertEquals(graphite, palette.surface)
        assertEquals(mixColor(graphite, edgeLight, .14f), palette.elevated)
        assertEquals(mixColor(graphite, shadow, .4f), palette.inset)
        assertEquals(Color(0xFF2563EB), palette.primary)
        assertEquals(Color(0xFF5143B9), palette.primaryDeep)
        assertEquals(Color.White, palette.onPrimary)
        assertEquals(ClayDarkPalette.secondary, palette.secondary)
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
        // Light cards stay luminous; their lower half uses a restrained pigment
        // so the 50/50 action/selection gradients do not darken neutral surfaces.
        assertEquals(mixColor(palette.surface, palette.primary, .16f),
            clayLowerTone(palette, palette.surface, false, ClayRank.Card, .22f))
        assertEquals(mixColor(palette.surface, palette.primary, .10f),
            clayLowerTone(palette, palette.surface, false, ClayRank.Control, .14f))
        assertEquals(mixColor(palette.primary, palette.primaryDeep, .14f),
            clayLowerTone(palette, palette.primary, true, ClayRank.Control, .14f))
    }
}
