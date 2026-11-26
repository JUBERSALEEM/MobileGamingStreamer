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
    fun advancedSettingsDoesNotRepeatEncoderControls() {
        // Bitrate governor, I-frame interval and Output Engineering live once,
        // on Stream > Quality & encoder (StreamWorkspacePage).
        val advanced = src("AdvancedSettingsPage.kt")
        // Match code tokens only: the KDoc may still name the moved settings.
        assertFalse(advanced.contains("ClaySectionLabel(\"Bitrate governor\")"))
        assertFalse(advanced.contains("ClaySectionLabel(\"I-frame interval\")"))
        assertFalse(advanced.contains("ClayOptionGroup("))
        assertFalse(advanced.contains("ClayToggleRow("))
        assertFalse(advanced.contains("onAbrChange"))
        assertFalse(advanced.contains("OPEN OUTPUT ENGINEERING"))
        assertTrue("overlay controls stay on Settings > Advanced", advanced.contains("\"Floating controls\""))
        val pages = src("StudioPages.kt")
        assertTrue("bitrate governor kept on Quality & encoder", pages.contains("Auto-adjust bitrate to the network"))
        assertTrue("I-frame interval kept on Quality & encoder", pages.contains("\"I-frame interval\""))
        val shell = src("AppShell.kt")
        assertFalse("Advanced route must not pass removed encoder params", shell.contains("onOpenOutputEngineering"))
    }

    @Test
    fun qualityPageHasNoSecondGoLiveOrAudioCopy() {
        // Going live happens on the Stream tab only. The Audio tab owns the mix.
        val pages = src("StudioPages.kt")
        val start = pages.indexOf("fun StreamWorkspacePage(")
        assertTrue(start >= 0)
        val body = pages.substring(start, pages.indexOf("\n}\n", start))
        assertFalse(body.contains("\"GO LIVE\""))
        assertFalse(body.contains("\"STOP LIVE\""))
        assertFalse(body.contains("ClaySectionLabel(\"Audio source\")"))
        assertFalse(body.contains("ClaySectionLabel(\"Transport\")"))
    }

    @Test
    fun unreachableToolsPageIsRemoved() {
        // No code path sets the page to TOOLS; the nav has no Tools entry.
        assertFalse(src("StudioPages.kt").contains("fun ToolsPage("))
        assertFalse(src("AppShell.kt").contains("\"TOOLS\" -> ToolsPage("))
    }

    @Test
    fun streamTabOffersCaptureReconnect() {
        val stream = src("StreamControlCentre.kt")
        assertTrue(stream.contains("CaptureInterruptionBanner("))
        assertTrue(stream.contains("isCaptureInterruptedPhase(capturePhase)"))
        assertTrue(src("AppShell.kt").contains("onReconnectCapture = actions.onReconnectCapture"))
    }

    @Test
    fun settingsDestinationsCardIsGone() {
        val shell = src("AppShell.kt")
        assertFalse("Settings must not render a second destinations card", shell.contains("destinations = {"))
        val settings = src("ProductPages.kt")
        assertFalse(settings.contains("destinations?.invoke()"))
    }
}
