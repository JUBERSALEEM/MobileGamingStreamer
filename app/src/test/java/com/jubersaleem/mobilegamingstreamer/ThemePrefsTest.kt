package com.jubersaleem.mobilegamingstreamer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemePrefsTest {
    @Test fun decodeDefaultsToLight() {
        // Device ask: the app opens white & cream by default; Dark is a
        // user choice (or a system-wide override via the DARK value).
        assertEquals(ThemeMode.LIGHT, ThemePrefs.decode(null))
        assertEquals(ThemeMode.LIGHT, ThemePrefs.decode(""))
        assertEquals(ThemeMode.LIGHT, ThemePrefs.decode("garbage"))
        // An explicitly persisted SYSTEM choice keeps following the OS.
        assertEquals(ThemeMode.SYSTEM, ThemePrefs.decode("system"))
    }

    @Test fun encodeRoundTripsEveryMode() {
        for (mode in ThemeMode.values()) {
            assertEquals(mode, ThemePrefs.decode(ThemePrefs.encode(mode)))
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
