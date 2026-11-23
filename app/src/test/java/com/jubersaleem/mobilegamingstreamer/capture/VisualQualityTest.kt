package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Enhanced SDR policy pins: safe ranges, neutral identity,
 * mode→settings mapping, single-filter discipline (Standard
 * installs nothing; Custom installs only when non-neutral), and
 * prefs encode/decode round-trips. The GL filter itself is
 * device-gated (GLES20 cannot run on the JVM).
 */
class VisualQualityTest {

    @Test fun clampKeepsEveryFieldInRange() {
        val clamped = VisualQualityPolicy.clamp(
            VisualQualitySettings(
                brightness = 9f,
                contrast = -3f,
                saturation = 99f,
                vibrance = -1f,
                gamma = 0f,
                sharpness = 5f
            )
        )
        assertEquals(VisualQualityPolicy.BRIGHTNESS_MAX, clamped.brightness, 0f)
        assertEquals(VisualQualityPolicy.CONTRAST_MIN, clamped.contrast, 0f)
        assertEquals(VisualQualityPolicy.SATURATION_MAX, clamped.saturation, 0f)
        assertEquals(VisualQualityPolicy.VIBRANCE_MIN, clamped.vibrance, 0f)
        assertEquals(VisualQualityPolicy.GAMMA_MIN, clamped.gamma, 0f)
        assertEquals(VisualQualityPolicy.SHARPNESS_MAX, clamped.sharpness, 0f)
    }

    @Test fun neutralIdentity() {
        assertTrue(VisualQualityPolicy.isNeutral(VisualQualitySettings()))
        assertTrue(VisualQualityPolicy.isNeutral(VisualQualityPolicy.CUSTOM_DEFAULT))
        assertFalse(VisualQualityPolicy.isNeutral(VisualQualityPolicy.ENHANCED))
        assertFalse(VisualQualityPolicy.isNeutral(VisualQualitySettings(sharpness = 0.01f)))
    }

    @Test fun effectiveSettingsPerMode() {
        val custom = VisualQualitySettings(brightness = 0.1f)
        assertTrue(
            VisualQualityPolicy.isNeutral(
                VisualQualityPolicy.effective(VisualQualityMode.STANDARD, custom)
            )
        )
        assertEquals(
            VisualQualityPolicy.ENHANCED,
            VisualQualityPolicy.effective(VisualQualityMode.ENHANCED, custom)
        )
        assertEquals(
            custom,
            VisualQualityPolicy.effective(VisualQualityMode.CUSTOM, custom)
        )
        // Custom out-of-range input comes back clamped, never raw.
        val wild = VisualQualityPolicy.effective(
            VisualQualityMode.CUSTOM,
            VisualQualitySettings(contrast = 99f)
        )
        assertEquals(VisualQualityPolicy.CONTRAST_MAX, wild.contrast, 0f)
    }

    @Test fun filterInstalledOnlyWhenGrading() {
        assertFalse(
            VisualQualityPolicy.usesFilter(
                VisualQualityMode.STANDARD, VisualQualityPolicy.ENHANCED
            )
        )
        assertTrue(
            VisualQualityPolicy.usesFilter(
                VisualQualityMode.ENHANCED, VisualQualitySettings()
            )
        )
        assertFalse(
            VisualQualityPolicy.usesFilter(
                VisualQualityMode.CUSTOM, VisualQualitySettings()
            )
        )
        assertTrue(
            VisualQualityPolicy.usesFilter(
                VisualQualityMode.CUSTOM, VisualQualitySettings(saturation = 1.2f)
            )
        )
    }

    @Test fun parseModeRejectsUnknown() {
        assertEquals(
            VisualQualityMode.ENHANCED,
            VisualQualityPolicy.parseMode("ENHANCED")
        )
        assertNull(VisualQualityPolicy.parseMode(null))
        assertNull(VisualQualityPolicy.parseMode(""))
        assertNull(VisualQualityPolicy.parseMode("HDR"))
        assertNull(VisualQualityPolicy.parseMode("enhanced"))
    }

    @Test fun customRoundTripAndCorruptFallsBackToNeutral() {
        val settings = VisualQualitySettings(
            brightness = 0.05f,
            contrast = 1.1f,
            saturation = 1.2f,
            vibrance = 0.3f,
            gamma = 0.95f,
            sharpness = 0.4f
        )
        assertEquals(settings, VisualQualityPolicy.decode(VisualQualityPolicy.encode(settings)))
        assertEquals(VisualQualitySettings(), VisualQualityPolicy.decode(null))
        assertEquals(VisualQualitySettings(), VisualQualityPolicy.decode(""))
        assertEquals(VisualQualitySettings(), VisualQualityPolicy.decode("1,2,3"))
        assertEquals(VisualQualitySettings(), VisualQualityPolicy.decode("a,b,c,d,e,f"))
    }

    @Test fun prefsRoundTrip() {
        val prefs: VisualQualityPrefs = MapVisualQualityPrefs()
        assertNull(prefs.mode())
        assertNull(prefs.custom())
        prefs.setMode(VisualQualityMode.CUSTOM.name)
        prefs.setCustom(VisualQualityPolicy.encode(VisualQualitySettings(sharpness = 0.5f)))
        assertEquals(VisualQualityMode.CUSTOM, VisualQualityPolicy.parseMode(prefs.mode()))
        assertEquals(0.5f, VisualQualityPolicy.decode(prefs.custom()).sharpness, 0f)
    }

    @Test fun describeLabelsEveryMode() {
        assertTrue(VisualQualityPolicy.describe(VisualQualityMode.STANDARD).contains("Standard"))
        assertTrue(VisualQualityPolicy.describe(VisualQualityMode.ENHANCED).contains("Enhanced"))
        assertTrue(VisualQualityPolicy.describe(VisualQualityMode.CUSTOM).contains("Custom"))
    }
}
