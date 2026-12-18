package com.jubersaleem.mobilegamingstreamer.studio.uitest

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import com.github.takahirom.roborazzi.captureRoboImage
import com.jubersaleem.mobilegamingstreamer.*
import com.jubersaleem.mobilegamingstreamer.destinations.RtmpProviderIdentity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Real production UI. No reference bitmap is drawn over a screen to manufacture parity. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h880dp", sdk = [34])
class NeuReferenceScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun render(page: String, name: String, scrolls: Int = 0, overlayReady: Boolean = false, dark: Boolean = false) {
        compose.setContent {
            MgsTheme(darkTheme = dark, material = MgsMaterial.NEUMORPHISM,
                style = MgsStyleSettings(wallpaper = MgsWallpaper.SOFT_MATTE)) {
                StudioShell(StudioUiState(page = page, canGoLive = true,
                    floatingControlsAvailable = overlayReady,
                    broadcastMetadata = BroadcastMetadata(title = "BGMI Ranked Push Live", gameName = "BGMI"),
                    outputLayoutDestinations = listOf(
                        OutputLayoutDestination("youtube", "YouTube", RtmpProviderIdentity.YOUTUBE, "Fixture · account configured", "ON", ClayTone.Idle,
                            true, true, com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile()),
                        OutputLayoutDestination("twitch", "Twitch", RtmpProviderIdentity.TWITCH, "Fixture · RTMP configured", "OFF", ClayTone.Idle,
                            false, true, com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile())
                    )), StudioActions())
            }
        }
        repeat(scrolls) {
            // Start in the body, never on the dock or on a slider's horizontal gesture region.
            compose.onRoot().performTouchInput { swipeUp(startY = height * .75f, endY = height * .25f) }
            compose.waitForIdle()
        }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/reference_neu_ice_$name.png")
    }
    @Test fun liveMetadata() = render("STREAM", "01_live_metadata")
    @Test fun liveActions() = render("STREAM", "02_live_actions", scrolls = 2)
    @Test fun encoderAndNetwork() = render(SettingsRoutes.ADVANCED, "03_encoder")
    @Test fun encoderControls() = render(SettingsRoutes.ADVANCED, "04_encoder_controls", scrolls = 2)
    @Test fun outputEngineering() = render(SettingsRoutes.OUTPUT_ENGINEERING, "05_output_engineering")
    @Test fun overlayPermissionNeeded() = render(SettingsRoutes.ADVANCED, "06_overlay_needed", scrolls = 10)
    @Test fun overlayPermissionGranted() = render(SettingsRoutes.ADVANCED, "07_overlay_ready", scrolls = 10, overlayReady = true)
    @Test fun sessionDiagnostics() {
        render(SettingsRoutes.DIAGNOSTICS, "08_session")
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText("Ready to stream", useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertTrue("Status text exposes a real layout", layouts.isNotEmpty())
        assertEquals("Short status must not wrap", 1, layouts.first().lineCount)
    }
    @Test fun videoNetworkDiagnostics() = render(SettingsRoutes.DIAGNOSTICS, "09_video_network", scrolls = 1)
    @Test fun audioDiagnostics() = render(SettingsRoutes.DIAGNOSTICS, "10_audio", scrolls = 4)
    @Test fun darkMode() = render(SettingsRoutes.DIAGNOSTICS, "11_dark", dark = true)
    @Test @Config(qualifiers = "w880dp-h411dp", sdk = [34])
    fun landscape() = render(SettingsRoutes.DIAGNOSTICS, "12_landscape")
    @Test @Config(qualifiers = "w411dp-h712dp", sdk = [34])
    fun compactReferenceViewport() = render("STREAM", "13_compact_live")
    @Test @Config(qualifiers = "w411dp-h712dp", sdk = [34])
    fun compactReferenceDiagnostics() = render(SettingsRoutes.DIAGNOSTICS, "14_compact_diagnostics")

}
