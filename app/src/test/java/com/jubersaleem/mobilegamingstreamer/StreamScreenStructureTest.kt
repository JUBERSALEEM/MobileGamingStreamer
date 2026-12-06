package com.jubersaleem.mobilegamingstreamer

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pins the simplified streaming screens. The Stream tab is the one place to
 * choose destinations and go live. The duplicate pages stay removed:
 * Output Layout, the Settings destinations card, the Accounts Custom RTMP
 * list, and the Advanced page's destination picker and Manual RTMP form.
 */
class StreamScreenStructureTest {

    private fun src(path: String): String {
        val candidates = listOf(
            File("app/src/main/java/com/jubersaleem/mobilegamingstreamer/$path"),
            File("src/main/java/com/jubersaleem/mobilegamingstreamer/$path")
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: throw AssertionError("missing source: $path")
        return file.readText()
    }

    @Test
    fun outputLayoutPageIsGone() {
        val gone = listOf(
            File("app/src/main/java/com/jubersaleem/mobilegamingstreamer/OutputLayoutPage.kt"),
            File("src/main/java/com/jubersaleem/mobilegamingstreamer/OutputLayoutPage.kt")
        )
        assertTrue("Output Layout page file must be removed", gone.none { it.exists() })
        val shell = src("AppShell.kt")
        assertFalse(shell.contains("OUTPUT_LAYOUT"))
        assertFalse(shell.contains("OutputLayoutPage("))
        val settings = src("ProductPages.kt")
        assertFalse("Settings must not list Output Layout", settings.contains("\"Output Layout\""))
    }

    @Test
    fun streamTabIsTheOnlyPlaceToChooseDestinations() {
        val stream = src("StreamControlCentre.kt")
        assertTrue(stream.contains("fun StreamControlCentrePage("))
        assertTrue(stream.contains("\"ADD RTMP DESTINATION\""))
        assertTrue(stream.contains("RtmpDestinationDialog("))
        assertTrue(stream.contains("onToggleDestination"))
        assertTrue(stream.contains("\"GO LIVE\""))
        assertTrue(stream.contains("onConnectYouTube"))
        val shell = src("AppShell.kt")
        assertTrue(shell.contains("\"STREAM\" -> StreamControlCentrePage("))
        assertTrue(shell.contains("onToggleDestination = { id, on ->"))
    }

    @Test
    fun accountsNoLongerDuplicatesTheRtmpList() {
        val accounts = src("studio/accounts/AccountsPage.kt")
        assertFalse(accounts.contains("CustomRtmpDestinationsSection("))
        assertFalse(accounts.contains("onAddCustomDestination"))
        assertTrue("Accounts keeps YouTube sign-in", accounts.contains("YouTubeAccountCard("))
        assertTrue("Accounts keeps the dual-stream vertical", accounts.contains("YouTubeDualVerticalSection("))
    }

    @Test
    fun advancedPageKeepsOnlyEncoderSettings() {
        val pages = src("StudioPages.kt")
        assertFalse("destination picker must not repeat on the Advanced page", pages.contains("StreamDestinationSection("))
        assertFalse("Manual RTMP form must not repeat on the Advanced page", pages.contains("Manual RTMP setup"))
        assertTrue("streaming mode moved here", pages.contains("onSelectStreamingMode"))
        assertTrue("video profile stays", pages.contains("ClaySectionLabel(\"Video profile\")"))
        assertTrue("per-destination profile editor stays", pages.contains("DestinationProfileEditorCard("))
    }

    @Test
    fun simpleQualityPageShowsOnlyTheBasics() {
        // Stream > Video quality: mode, resolution, frame rate, auto quality.
        // Everything detailed starts at the "Detailed video" section.
        val pages = src("StudioPages.kt")
        val start = pages.indexOf("fun StreamWorkspacePage(")
        assertTrue(start >= 0)
        val body = pages.substring(start, pages.indexOf("\n}\n", start))
        val detailed = body.indexOf("ClaySectionLabel(\"Detailed video\")")
        assertTrue("the detailed section must exist", detailed > 0)
        assertTrue("the basics come before the detailed section", body.indexOf("\"Resolution\"") in 0 until detailed)
        assertTrue("the frame rate is a basic", body.indexOf("\"Frame rate\"") in 0 until detailed)
        assertTrue("I-frame stays in the detailed section", body.indexOf("\"I-frame interval\"") > detailed)
        assertTrue("orientation stays in the detailed section", body.indexOf("\"Orientation\"") > detailed)
        assertTrue("picture quality stays in the detailed section", body.indexOf("VisualQualityCard(") > detailed)
        assertTrue("per-output editor is gated", body.indexOf("DestinationProfileEditorCard(") > body.indexOf("if (showAdvanced)"))
        assertTrue("the simple page links to advanced settings", body.indexOf("\"ADVANCED SETTINGS\"") in 0 until detailed)
        assertFalse("no second GO LIVE on the quality page", body.contains("\"GO LIVE\""))
    }

    @Test
    fun advancedSettingsHostsTheDetailedSectionOnce() {
        val advanced = src("AdvancedSettingsPage.kt")
        assertTrue(advanced.contains("streamSettings: (@Composable () -> Unit)?"))
        assertTrue(advanced.contains("\"Floating controls\""))
        val shell = src("AppShell.kt")
        assertTrue(shell.contains("val streamWorkspace: @Composable (Boolean) -> Unit"))
        assertTrue(shell.contains("SettingsRoutes.OUTPUT_ENGINEERING -> streamWorkspace(true)"))
        assertTrue(shell.contains("streamSettings = { streamWorkspace(false) }"))
        assertFalse("the quality page must not be built twice", shell.contains("SettingsRoutes.OUTPUT_ENGINEERING -> StreamWorkspacePage("))
    }

    @Test
    fun sessionActionLeadsButRoutingMetadataAndGuidanceRemainAccessible() {
        val stream = src("StreamControlCentre.kt")
        val body = stream.substring(stream.indexOf("Column(verticalArrangement"))
        val status = body.indexOf("text = status")
        val action = body.indexOf("else \"GO LIVE\"")
        val routing = body.indexOf("\"Broadcast routing\"")
        val metadata = body.indexOf("\"Broadcast metadata\"")
        assertTrue(status >= 0 && action > status && routing > action && metadata > routing)
        assertTrue(body.contains("enabled = canGoLive && !broadcastStarting"))
        assertTrue(body.contains("CaptureInterruptionBanner(capturePhase, onReconnectCapture)"))
        assertTrue(body.contains("label = \"CANCEL STARTUP\""))
        assertTrue(body.contains("destinations.none { it.enabled }"))
        assertTrue(body.contains("onOpenStartupGuide"))
        assertTrue(body.contains("onConnectYouTube"))
        assertTrue(body.contains("Configuration only; encoder preparation follows consent."))
        assertTrue(body.contains("relief = ClayRelief.Concave"))
    }

    @Test
    fun removedControlsAreKeptInTheirNewHomes() {
        // Restored, not deleted: audio source (detailed section, read-only) and
        // the encoder test (Settings > Advanced). Duplicate GO LIVE stays removed.
        val pages = src("StudioPages.kt")
        assertTrue(pages.contains("ClaySectionLabel(\"Audio source\")"))
        assertTrue(pages.contains("audioModeLabel(audioMode)"))
        val advanced = src("AdvancedSettingsPage.kt")
        assertTrue(advanced.contains("\"START TEST\""))
        assertTrue(advanced.contains("\"Encoder test\""))
        val shell = src("AppShell.kt")
        assertTrue(shell.contains("onStartCaptureTest = actions.onStartCaptureTest"))
        assertTrue(shell.contains("audioMode = state.audioMode"))
    }

    @Test
    fun settingsDestinationsCardIsGone() {
        val shell = src("AppShell.kt")
        assertFalse("Settings must not render a second destinations card", shell.contains("destinations = {"))
        val settings = src("ProductPages.kt")
        assertFalse(settings.contains("destinations?.invoke()"))
    }
}
