package com.jubersaleem.mobilegamingstreamer.studio.uitest

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.jubersaleem.mobilegamingstreamer.AetherSettingsPage
import com.jubersaleem.mobilegamingstreamer.MgsMaterial
import com.jubersaleem.mobilegamingstreamer.MgsTheme
import com.jubersaleem.mobilegamingstreamer.StudioPalette
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Production Settings, not a hand-drawn approximation. Pending native CI execution. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h900dp", sdk = [34])
class SettingsThemeScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private fun render(material: MgsMaterial, dark: Boolean) {
        compose.setContent {
            MgsTheme(darkTheme = dark, material = material) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    AetherSettingsPage(
                        versionLabel = "Theme test", destinations = emptyList(),
                        customRecords = emptyList(), customDestinationKeys = emptyMap(),
                        studioPalette = StudioPalette.MATTE_BLACK,
                        broadcastActive = false, broadcastStarting = false,
                        onToggleDestination = { _, _ -> }, onYouTubeSignIn = {},
                        onManageAccounts = {}, onAddCustomDestination = { _, _, _ -> },
                        onUpdateCustomDestination = { _, _, _, _ -> }, onDeleteCustomDestination = {},
                        onStudioPaletteChange = {}, onBroadcastManager = {}, onAppearance = {},
                        onAdvanced = {}, onDiagnostics = {}, onAbout = {}, onTerms = {}, onPrivacy = {}
                    )
                }
            }
        }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/settings_${material.name.lowercase()}_${if (dark) "dark" else "light"}.png")
    }
    @Test fun clayLight() = render(MgsMaterial.CLAY, false)
    @Test fun clayDark() = render(MgsMaterial.CLAY, true)
    @Test fun glassLight() = render(MgsMaterial.GLASS, false)
    @Test fun glassDark() = render(MgsMaterial.GLASS, true)
    @Test fun neuLight() = render(MgsMaterial.NEUMORPHISM, false)
    @Test fun neuDark() = render(MgsMaterial.NEUMORPHISM, true)
}
