package com.jubersaleem.mobilegamingstreamer.overlay

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.jubersaleem.mobilegamingstreamer.MgsMaterial
import com.jubersaleem.mobilegamingstreamer.StudioPalette
import com.jubersaleem.mobilegamingstreamer.ThemePrefs
import com.jubersaleem.mobilegamingstreamer.resolveStudioPalette
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Floating views must use exactly the same finish as the main Compose UI, including Neu. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OverlayThemeParityTest {
    @Test fun everySavedFamilyMaterialAndModeMatchesTheMainResolver() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("theme-parity-test", Context.MODE_PRIVATE)
        try {
            for (material in MgsMaterial.entries) for (family in StudioPalette.entries) {
                prefs.edit().putString(ThemePrefs.KEY_THEME_MATERIAL, material.name)
                    .putString(ThemePrefs.KEY_THEME_PALETTE, family.name).commit()
                for (dark in listOf(false, true)) {
                    assertEquals(resolveStudioPalette(family, dark, material), OverlayTheme.palette(prefs, dark))
                }
            }
        } finally { prefs.edit().clear().commit() }
    }
}
