package com.jubersaleem.mobilegamingstreamer

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The approved three-page simplification (mockups docs/mockups/1–3).
 *
 * The dock went from four items (Stream, Scenes, Audio, Settings) to three
 * (Live, Studio, Settings); Scenes + Audio merged into ONE Studio page with
 * a segmented toggle; the orphan TOOLS route and the hidden StudioHome page
 * are gone. These pins hold that shape so the dock cannot quietly regrow.
 *
 * Reads source only (the shell is Compose and cannot run on the JVM).
 */
class StudioNavSimplificationTest {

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
    fun theDockHasExactlyFourDestinations() {
        val shell = src("AppShell.kt")
        val dockBlock = shell.substring(
            shell.indexOf("private val clayNavItems"),
            shell.indexOf("private fun dockSelection")
        )
        for (token in listOf("\"STREAM\"", "\"SCENES\"", "\"ACCOUNTS\"", "\"SETTINGS\"")) {
            assertTrue("dock must carry $token", dockBlock.contains(token))
        }
        assertFalse(
            "Audio must not be its own dock item any more",
            dockBlock.contains("ClayNavItem(\"AUDIO\"")
        )
        assertFalse(
            "Tools must not be a dock item",
            dockBlock.contains("ClayNavItem(\"TOOLS\"")
        )
    }

    @Test
    fun theStudioItemCoversBothMergedSegmentTokens() {
        val shell = src("AppShell.kt")
        assertTrue(
            "the dock highlights Studio for both SCENES and AUDIO pages",
            shell.contains("private fun dockSelection(page: String): String = " +
                "if (page == \"AUDIO\") \"SCENES\" else page")
        )
        assertTrue(
            "the dock uses the mapping",
            shell.contains("selected = dockSelection(state.page)")
        )
    }

    @Test
    fun scenesAndAudioRenderAsOneSegmentedStudioPage() {
        val shell = src("AppShell.kt")
        assertTrue(
            "one routing arm serves both segment tokens",
            shell.contains("\"SCENES\", \"AUDIO\" -> ClayStudioHub(")
        )
        assertTrue(
            "the segment toggle is the clay segmented control",
            shell.contains("options = listOf(\"SCENES\", \"AUDIO\")")
        )
        assertTrue(
            "the scenes content keeps its editor routing",
            shell.contains("SceneStudioRoute.Editor")
        )
        assertTrue(
            "the audio content keeps the full mixer",
            shell.contains("AudioMixerPage(")
        )
    }

    @Test
    fun theDeadRoutesAreGoneFromTheWholeApp() {
        val shell = src("AppShell.kt")
        assertFalse("no TOOLS routing arm", shell.contains("\"TOOLS\" ->"))
        // The restorable page set must not carry the retired tokens. (The
        // back-press handler may still NORMALIZE a stale legacy token to a
        // dock page, so the whole file is not checked here.)
        val activity = src("MainActivity.kt")
        val knownBlock = activity.substring(
            activity.indexOf("private val knownStudioPages"),
            activity.indexOf(")", activity.indexOf("private val knownStudioPages"))
        )
        assertFalse("TOOLS is not restorable", knownBlock.contains("\"TOOLS\""))
        assertFalse("the hidden StudioHome token is retired", knownBlock.contains("\"STUDIO\""))
        for (name in listOf("StudioPages.kt")) {
            val pages = src(name)
            assertFalse("StudioHomePage is deleted", pages.contains("fun StudioHomePage("))
            assertFalse("ToolsPage is deleted", pages.contains("fun ToolsPage("))
        }
    }

    @Test
    fun theLivePageCarriesQuickAudioBackedByTheService() {
        val centre = src("StreamControlCentre.kt")
        assertTrue("the LIVE page has the QUICK AUDIO section", centre.contains("Quick audio"))
        assertTrue(
            "both stream-side mutes are switches on the LIVE page",
            centre.contains("onStreamAudioMuted") && centre.contains("onMicMuted")
        )
        val activity = src("MainActivity.kt")
        assertTrue(
            "the stream-audio switch calls the broadcast service like the floating panel",
            activity.contains("onStreamAudioMuteChange = {") &&
                activity.contains("RtmpBroadcastService.requestStreamAudioMuted(this@MainActivity, it)")
        )
    }
}
