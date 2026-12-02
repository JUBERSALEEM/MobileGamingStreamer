package com.jubersaleem.mobilegamingstreamer.studio.uitest

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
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
    private fun show(material: MgsMaterial, appearance: Boolean, rose: Boolean = false, landscape: Boolean = false, page: String = "AUDIO") {
        val palette = if (rose) StudioPalette.OBSIDIAN else StudioPalette.DEFAULT
        compose.setContent {
            MgsTheme(darkTheme = false, material = material, studio = palette,
                style = MgsStyleSettings(wallpaper = MgsWallpaper.SOFT_MATTE)) {
                val p = LocalMgsPalette.current
                val style = LocalMgsStyle.current
                if (appearance) Column(Modifier.fillMaxSize().drawBehind { drawMgsRootBackground(p, size, style) }.verticalScroll(rememberScrollState()).padding(18.dp)) {
                    AppearancePage(ThemeMode.LIGHT, {}, material, {}, palette, {}, onBack = {})
                } else StudioShell(StudioUiState(page = page,
                    broadcastMetadata = BroadcastMetadata(title = "BGMI Conqueror Rank Push", gameName = "BGMI"),
                    canGoLive = true,
                    // Synthetic configuration fixtures only: never used by the production controller.
                    outputLayoutDestinations = if (page == "STREAM") listOf(
                        OutputLayoutDestination("youtube", "YouTube", "YT", "Fixture · account configured", "ON", ClayTone.Idle, true, true,
                            com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile()),
                        OutputLayoutDestination("twitch", "Twitch", "TW", "Fixture · RTMP configured", "ON", ClayTone.Idle, true, true,
                            com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile()),
                        OutputLayoutDestination("tiktok", "TikTok Live", "TT", "Fixture · portrait output", "OFF", ClayTone.Idle, false, true,
                            com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile())
                    ) else emptyList()), StudioActions())
            }
        }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/reference_${material.name.lowercase()}_${if (appearance) "appearance" else page.lowercase()}_${if (rose) "rose" else "lavender"}_${if (landscape) "wide" else "phone"}.png")
    }
    @Test fun glassAudioLavender() = show(MgsMaterial.GLASS, false)
    @Test fun glassAppearanceLavender() = show(MgsMaterial.GLASS, true)
    @Test fun glassStreamLavender() = show(MgsMaterial.GLASS, false, page = "STREAM")
    @Test fun glassDiagnosticsLavender() = show(MgsMaterial.GLASS, false, page = SettingsRoutes.DIAGNOSTICS)
    @Test @Config(qualifiers = "w880dp-h411dp", sdk = [34])
    fun glassAudioLandscape() = show(MgsMaterial.GLASS, false, landscape = true)
    @Test fun clayAudioRose() = show(MgsMaterial.CLAY, false, true)
    @Test fun clayAppearanceRose() = show(MgsMaterial.CLAY, true, true)
    @Test fun clayAudioLavender() = show(MgsMaterial.CLAY, false)
    @Test fun neuAudioLavender() = show(MgsMaterial.NEUMORPHISM, false)
    @Test fun neuAppearanceLavender() = show(MgsMaterial.NEUMORPHISM, true)
    @Test @Config(qualifiers = "w880dp-h411dp", sdk = [34])
    fun neuAudioLandscape() = show(MgsMaterial.NEUMORPHISM, false, landscape = true)
    @Test fun clayStreamLavender() = show(MgsMaterial.CLAY, false, page = "STREAM")
    @Test fun neuStreamLavender() = show(MgsMaterial.NEUMORPHISM, false, page = "STREAM")
    @Test fun clayDiagnosticsLavender() = show(MgsMaterial.CLAY, false, page = SettingsRoutes.DIAGNOSTICS)
    @Test fun neuDiagnosticsLavender() = show(MgsMaterial.NEUMORPHISM, false, page = SettingsRoutes.DIAGNOSTICS)

}
