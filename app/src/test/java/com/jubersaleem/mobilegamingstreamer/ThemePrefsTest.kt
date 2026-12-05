package com.jubersaleem.mobilegamingstreamer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemePrefsTest {
    @Test fun gradientAndRichnessRoundTripAndRecoverInvalidPreferences() {
        for (direction in MgsGradient.values()) {
            assertEquals(direction, ThemePrefs.decodeGradient(direction.name))
            assertEquals(direction, MgsStyleSettings(gradient = direction).clamped().gradient)
        }
        assertEquals(MgsGradient.DIAGONAL, ThemePrefs.decodeGradient("unknown"))
        assertEquals(.5f, ThemePrefs.decodeRichness("NaN"), .001f)
        assertEquals(.5f, ThemePrefs.decodeRichness(null), .001f)
        assertEquals(1f, ThemePrefs.decodeRichness("9"), .001f)
        assertEquals(0f, ThemePrefs.decodeRichness("-2"), .001f)
        assertEquals(.5f, MgsStyleSettings(plateRichness = Float.NaN).clamped().plateRichness, .001f)
    }

    @Test fun missingPreferenceStartsDarkButSavedSystemRemainsSystem() {
        assertEquals(ThemeMode.DARK, ThemePrefs.decode(null))
        assertEquals(ThemeMode.SYSTEM, ThemePrefs.decode("SYSTEM"))
        assertEquals(ThemeMode.SYSTEM, ThemePrefs.decode(""))
        assertEquals(ThemeMode.SYSTEM, ThemePrefs.decode("garbage"))
    }

    @Test fun matteBlackIsTheMissingDefaultAndEverySavedPaletteStillRoundTrips() {
        assertEquals(StudioPalette.MATTE_BLACK, ThemePrefs.decodePalette(null))
        assertEquals(StudioPalette.DEFAULT, ThemePrefs.decodePalette("DEFAULT"))
        for (palette in StudioPalette.values()) {
            assertEquals(palette, ThemePrefs.decodePalette(ThemePrefs.encodePalette(palette)))
        }
    }

    @Test fun decodeRecognisesLightAndDark() {
        assertEquals(ThemeMode.LIGHT, ThemePrefs.decode("LIGHT"))
        assertEquals(ThemeMode.DARK, ThemePrefs.decode("dark"))
    }

    @Test fun encodeRoundTrips() {
        for (mode in ThemeMode.values()) {
            assertEquals(mode, ThemePrefs.decode(ThemePrefs.encode(mode)))
        }
    }

    @Test fun systemFollowsOs() {
        assertTrue(ThemePrefs.isDark(ThemeMode.SYSTEM, systemDark = true))
        assertFalse(ThemePrefs.isDark(ThemeMode.SYSTEM, systemDark = false))
    }

    @Test fun lightAndDarkOverrideOs() {
        assertFalse(ThemePrefs.isDark(ThemeMode.LIGHT, systemDark = true))
        assertTrue(ThemePrefs.isDark(ThemeMode.DARK, systemDark = false))
    }
}
