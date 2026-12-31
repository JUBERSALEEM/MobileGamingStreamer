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
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.jubersaleem.mobilegamingstreamer.*
import com.jubersaleem.mobilegamingstreamer.destinations.RtmpProviderIdentity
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
    private fun show(material: MgsMaterial, appearance: Boolean, rose: Boolean = false, landscape: Boolean = false,
        page: String = "AUDIO", dark: Boolean = false, wallpaper: MgsWallpaper = MgsWallpaper.AMBIENT,
        paletteOverride: StudioPalette? = null) {
        val palette = paletteOverride ?: if (rose) StudioPalette.OBSIDIAN else StudioPalette.DEFAULT
        compose.setContent {
            MgsTheme(darkTheme = dark, material = material, studio = palette,
                style = MgsStyleSettings(wallpaper = wallpaper)) {
                val p = LocalMgsPalette.current
                val style = LocalMgsStyle.current
                if (appearance) Column(Modifier.fillMaxSize().drawBehind { drawMgsRootBackground(p, size, style) }.verticalScroll(rememberScrollState()).padding(18.dp)) {
                    AppearancePage(if (dark) ThemeMode.DARK else ThemeMode.LIGHT, {}, material, {}, palette, {}, onBack = {})
                } else StudioShell(StudioUiState(page = page,
                    broadcastMetadata = BroadcastMetadata(title = "BGMI Conqueror Rank Push", gameName = "BGMI"),
                    canGoLive = true,
                    // Synthetic configuration fixtures only: never used by the production controller.
                    outputLayoutDestinations = if (page == "STREAM") listOf(
                        OutputLayoutDestination("youtube", "YouTube", RtmpProviderIdentity.YOUTUBE, "Fixture · account configured", "ON", ClayTone.Idle, true, true,
                            com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile()),
                        OutputLayoutDestination("twitch", "Twitch", RtmpProviderIdentity.TWITCH, "Fixture · RTMP configured", "ON", ClayTone.Idle, true, true,
                            com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile()),
                        OutputLayoutDestination("tiktok", "TikTok Live", RtmpProviderIdentity.TIKTOK, "Fixture · portrait output", "OFF", ClayTone.Idle, false, true,
                            com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile())
                    ) else emptyList()), StudioActions())
            }
        }
        val paletteLabel = when (palette) {
            StudioPalette.MATTE_BLACK -> "graphite"
            StudioPalette.OBSIDIAN -> "rose"
            else -> "lavender"
        }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/reference_${material.name.lowercase()}_${if (appearance) "appearance" else page.lowercase()}_${paletteLabel}_${if (landscape) "wide" else "phone"}${if (dark) "_dark" else ""}${if (wallpaper == MgsWallpaper.SOFT_MATTE) "_soft_matte" else ""}.png")
    }
    // Exercise the actual dark Clay host routes, not just the light reference pages.
    @Test fun clayDarkLive() = show(MgsMaterial.CLAY, false, page = "STREAM", dark = true)
    @Test fun graphiteDefaultDarkLive() = show(MgsMaterial.CLAY, false, page = "STREAM", dark = true,
        paletteOverride = StudioPalette.MATTE_BLACK)
    @Test fun graphiteDefaultDarkStudio() = show(MgsMaterial.CLAY, false, page = "SCENES", dark = true,
        paletteOverride = StudioPalette.MATTE_BLACK)
    @Test fun graphiteDefaultLightAppearance() = show(MgsMaterial.CLAY, true, dark = false,
        paletteOverride = StudioPalette.MATTE_BLACK)
    @Test fun clayDarkStudio() = show(MgsMaterial.CLAY, false, page = "SCENES", dark = true)
    @Test fun clayDarkAccount() = show(MgsMaterial.CLAY, false, page = "SETTINGS", dark = true)
    @Test fun clayDarkEncoder() = show(MgsMaterial.CLAY, false, page = SettingsRoutes.OUTPUT_ENGINEERING, dark = true)
    @Test fun clayDarkTelemetry() = show(MgsMaterial.CLAY, false, page = SettingsRoutes.DIAGNOSTICS, dark = true)
    @Test fun clayDarkAsiControlCenter() {
        show(MgsMaterial.CLAY, false, page = SettingsRoutes.ASI_CONTROL, dark = true)
        compose.onNodeWithText("WAITING FOR A STREAMING SESSION").assertExists()
        compose.onNodeWithText("No active learning session").assertExists()
        compose.onNodeWithText("BACK TO STREAM").assertExists()
    }
    @Test @Config(qualifiers = "w880dp-h411dp", sdk = [34])
    fun clayDarkAsiControlCenterLandscape() = show(MgsMaterial.CLAY, false, landscape = true,
        page = SettingsRoutes.ASI_CONTROL, dark = true)
    @Test fun clayDarkAppearance() = show(MgsMaterial.CLAY, true, dark = true)
    @Test fun clayDarkSoftMatte() = show(MgsMaterial.CLAY, false, page = "STREAM", dark = true, wallpaper = MgsWallpaper.SOFT_MATTE)
    @Test @Config(qualifiers = "w880dp-h411dp", sdk = [34])
    fun clayDarkEncoderLandscape() = show(MgsMaterial.CLAY, false, landscape = true, page = SettingsRoutes.OUTPUT_ENGINEERING, dark = true)
    @Test fun liquidGlassDarkLive() = show(MgsMaterial.GLASS, false, page = "STREAM", dark = true)
    @Test fun liquidGlassDarkTelemetry() = show(MgsMaterial.GLASS, false, page = SettingsRoutes.DIAGNOSTICS, dark = true)
    @Test fun liquidGlassDarkAccount() = show(MgsMaterial.GLASS, false, page = "SETTINGS", dark = true)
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

    // Complete main-host route coverage; these render production pages, not a mock gallery.
    @Test fun glassRouteSettings() = show(MgsMaterial.GLASS, false, page = "SETTINGS")
    @Test fun glassRouteBroadcastManager() = show(MgsMaterial.GLASS, false, page = SettingsRoutes.BROADCAST_MANAGER)
    @Test fun glassRouteAdvanced() = show(MgsMaterial.GLASS, false, page = SettingsRoutes.ADVANCED)
    @Test fun glassRouteOutputEngineering() = show(MgsMaterial.GLASS, false, page = SettingsRoutes.OUTPUT_ENGINEERING)
    @Test fun glassRouteAbout() = show(MgsMaterial.GLASS, false, page = "ABOUT")
    @Test fun glassRouteTerms() = show(MgsMaterial.GLASS, false, page = "TERMS")
    @Test fun glassRoutePrivacy() = show(MgsMaterial.GLASS, false, page = "PRIVACY")
    @Test fun clayRouteSettings() = show(MgsMaterial.CLAY, false, page = "SETTINGS")
    @Test fun clayRouteBroadcastManager() = show(MgsMaterial.CLAY, false, page = SettingsRoutes.BROADCAST_MANAGER)
    @Test fun clayRouteAdvanced() = show(MgsMaterial.CLAY, false, page = SettingsRoutes.ADVANCED)
    @Test fun clayRouteOutputEngineering() = show(MgsMaterial.CLAY, false, page = SettingsRoutes.OUTPUT_ENGINEERING)
    @Test fun clayRouteAbout() = show(MgsMaterial.CLAY, false, page = "ABOUT")
    @Test fun clayRouteTerms() = show(MgsMaterial.CLAY, false, page = "TERMS")
    @Test fun clayRoutePrivacy() = show(MgsMaterial.CLAY, false, page = "PRIVACY")
    @Test fun neumorphismRouteSettings() = show(MgsMaterial.NEUMORPHISM, false, page = "SETTINGS")
    @Test fun neumorphismRouteBroadcastManager() = show(MgsMaterial.NEUMORPHISM, false, page = SettingsRoutes.BROADCAST_MANAGER)
    @Test fun neumorphismRouteAdvanced() = show(MgsMaterial.NEUMORPHISM, false, page = SettingsRoutes.ADVANCED)
    @Test fun neumorphismRouteOutputEngineering() = show(MgsMaterial.NEUMORPHISM, false, page = SettingsRoutes.OUTPUT_ENGINEERING)
    @Test fun neumorphismRouteAbout() = show(MgsMaterial.NEUMORPHISM, false, page = "ABOUT")
    @Test fun neumorphismRouteTerms() = show(MgsMaterial.NEUMORPHISM, false, page = "TERMS")
    @Test fun neumorphismRoutePrivacy() = show(MgsMaterial.NEUMORPHISM, false, page = "PRIVACY")

}
