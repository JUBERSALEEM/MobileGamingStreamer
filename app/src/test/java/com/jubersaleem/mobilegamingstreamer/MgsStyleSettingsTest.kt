package com.jubersaleem.mobilegamingstreamer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MgsStyleSettingsTest {

    @Test
    fun defaultsAreTheShippedLook() {
        val d = MgsStyleSettings()
        assertEquals(MgsWallpaper.AMBIENT, d.wallpaper)
        assertEquals(GlassTokens.BLUR_DP, d.frostBlurDp, 0f)
        assertEquals(1f, d.neuExtrude, 0f)
    }

    @Test
    fun clampKeepsValuesInRange() {
        val high = MgsStyleSettings(frostBlurDp = 500f, neuExtrude = 9f).clamped()
        assertEquals(MgsStyleSettings.FROST_MAX, high.frostBlurDp, 0f)
        assertEquals(MgsStyleSettings.EXTRUDE_MAX, high.neuExtrude, 0f)

        val low = MgsStyleSettings(frostBlurDp = -4f, neuExtrude = -1f).clamped()
        assertEquals(MgsStyleSettings.FROST_MIN, low.frostBlurDp, 0f)
        assertEquals(MgsStyleSettings.EXTRUDE_MIN, low.neuExtrude, 0f)
    }

    @Test
    fun clampResetsNonFiniteValuesToDefaults() {
        val c = MgsStyleSettings(frostBlurDp = Float.NaN, neuExtrude = Float.POSITIVE_INFINITY).clamped()
        assertEquals(GlassTokens.BLUR_DP, c.frostBlurDp, 0f)
        assertEquals(1f, c.neuExtrude, 0f)
    }

    @Test
    fun clampLeavesInRangeValuesAlone() {
        val c = MgsStyleSettings(wallpaper = MgsWallpaper.AURORA, frostBlurDp = 12f, neuExtrude = 0.75f).clamped()
        assertEquals(MgsWallpaper.AURORA, c.wallpaper)
        assertEquals(12f, c.frostBlurDp, 0f)
        assertEquals(0.75f, c.neuExtrude, 0f)
    }

    @Test
    fun unknownWallpaperFallsBackToAmbient() {
        assertEquals(MgsWallpaper.AMBIENT, ThemePrefs.decodeWallpaper(null))
        assertEquals(MgsWallpaper.AMBIENT, ThemePrefs.decodeWallpaper("nope"))
        assertEquals(MgsWallpaper.TACTICAL_GRID, ThemePrefs.decodeWallpaper(" tactical_grid "))
        for (w in MgsWallpaper.values()) {
            assertEquals(w, ThemePrefs.decodeWallpaper(ThemePrefs.encodeWallpaper(w)))
        }
    }

    @Test
    fun wallpaperLabelsRoundTrip() {
        for (w in MgsWallpaper.values()) {
            assertEquals(w, MgsWallpaper.fromLabel(w.label))
        }
        assertEquals(MgsWallpaper.AMBIENT, MgsWallpaper.fromLabel("unknown"))
        assertEquals(MgsWallpaper.values().size, MgsWallpaper.labels().size)
    }

    @Test
    fun softMatteDrawsNoSpotsAndTacticalGridDrawsTheGrid() {
        assertFalse(MgsWallpaper.SOFT_MATTE.spots)
        assertFalse(MgsWallpaper.SOFT_MATTE.grid)
        assertTrue(MgsWallpaper.TACTICAL_GRID.grid)
        assertTrue(MgsWallpaper.AMBIENT.spots)
        assertTrue(MgsWallpaper.AURORA.spotRadiusScale > 1f)
    }

    @Test
    fun frostDecodesDefaultsClampsAndRejectsGarbage() {
        assertEquals(GlassTokens.BLUR_DP, ThemePrefs.decodeFrost(null), 0f)
        assertEquals(GlassTokens.BLUR_DP, ThemePrefs.decodeFrost("banana"), 0f)
        assertEquals(GlassTokens.BLUR_DP, ThemePrefs.decodeFrost("NaN"), 0f)
        assertEquals(MgsStyleSettings.FROST_MAX, ThemePrefs.decodeFrost("999"), 0f)
        assertEquals(MgsStyleSettings.FROST_MIN, ThemePrefs.decodeFrost("-3"), 0f)
        assertEquals(12.5f, ThemePrefs.decodeFrost(ThemePrefs.encodeFloat(12.5f)), 0f)
    }

    @Test
    fun extrudeDecodesDefaultsClampsAndRejectsGarbage() {
        assertEquals(1f, ThemePrefs.decodeExtrude(null), 0f)
        assertEquals(1f, ThemePrefs.decodeExtrude("x"), 0f)
        assertEquals(1f, ThemePrefs.decodeExtrude("Infinity"), 0f)
        assertEquals(MgsStyleSettings.EXTRUDE_MAX, ThemePrefs.decodeExtrude("3"), 0f)
        assertEquals(MgsStyleSettings.EXTRUDE_MIN, ThemePrefs.decodeExtrude("0"), 0f)
        assertEquals(1.25f, ThemePrefs.decodeExtrude(ThemePrefs.encodeFloat(1.25f)), 0f)
    }

    @Test
    fun storageKeysAreDistinctFromTheExistingThemeKeys() {
        val keys = setOf(
            ThemePrefs.KEY_THEME_MODE,
            ThemePrefs.KEY_THEME_MATERIAL,
            ThemePrefs.KEY_THEME_PALETTE,
            ThemePrefs.KEY_THEME_WALLPAPER,
            ThemePrefs.KEY_THEME_FROST,
            ThemePrefs.KEY_THEME_EXTRUDE
        )
        assertEquals(6, keys.size)
    }
}
