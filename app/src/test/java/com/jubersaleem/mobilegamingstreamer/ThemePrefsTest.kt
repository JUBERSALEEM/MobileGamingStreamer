package com.jubersaleem.mobilegamingstreamer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemePrefsTest {
    @Test fun decodeDefaultsToSystem() {
        assertEquals(ThemeMode.SYSTEM, ThemePrefs.decode(null))
        assertEquals(ThemeMode.SYSTEM, ThemePrefs.decode(""))
        assertEquals(ThemeMode.SYSTEM, ThemePrefs.decode("garbage"))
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
