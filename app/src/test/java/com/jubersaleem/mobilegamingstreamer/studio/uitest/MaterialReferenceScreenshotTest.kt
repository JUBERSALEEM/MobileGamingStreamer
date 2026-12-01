package com.jubersaleem.mobilegamingstreamer.studio.uitest

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.jubersaleem.mobilegamingstreamer.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Actual production pages at phone dimensions, not illustrative/generated mockups. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h880dp", sdk = [34])
class MaterialReferenceScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private fun show(material: MgsMaterial, appearance: Boolean, rose: Boolean = false, landscape: Boolean = false) {
        val palette = if (rose) StudioPalette.OBSIDIAN else StudioPalette.DEFAULT
        compose.setContent {
            MgsTheme(darkTheme = false, material = material, studio = palette,
                style = MgsStyleSettings(wallpaper = MgsWallpaper.SOFT_MATTE)) {
                if (appearance) Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp)) {
                    AppearancePage(ThemeMode.LIGHT, {}, material, {}, palette, {}, onBack = {})
                } else StudioShell(StudioUiState(page = "AUDIO"), StudioActions())
            }
        }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/reference_${material.name.lowercase()}_${if (appearance) "appearance" else "audio"}_${if (rose) "rose" else "lavender"}_${if (landscape) "wide" else "phone"}.png")
    }
    @Test fun clayAudioRose() = show(MgsMaterial.CLAY, false, true)
    @Test fun clayAppearanceRose() = show(MgsMaterial.CLAY, true, true)
    @Test fun clayAudioLavender() = show(MgsMaterial.CLAY, false)
    @Test fun neuAudioLavender() = show(MgsMaterial.NEUMORPHISM, false)
    @Test fun neuAppearanceLavender() = show(MgsMaterial.NEUMORPHISM, true)
    @Test @Config(qualifiers = "w880dp-h411dp", sdk = [34])
    fun neuAudioLandscape() = show(MgsMaterial.NEUMORPHISM, false, landscape = true)
}
