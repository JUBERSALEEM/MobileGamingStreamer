package com.jubersaleem.mobilegamingstreamer

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Redesign phases 2–4 (source-level pins, so a silent revert fails fast):
 *
 *  - Phase 2: the Live page shows ONE toggle card per destination with a
 *    service-truth live dot and a plain-words caption.
 *  - Phase 3: each card opens a destination sheet; Output Layout and
 *    Broadcast Manager fold into the sheets (stream details, presets,
 *    vertical, per-destination quality).
 *  - Phase 4: the retired routes redirect to STREAM, the Settings page
 *    stops listing them, and Output Engineering hosts the streaming mode.
 */
class RedesignPhases234StructureTest {

    private fun src(path: String): String {
        val candidates = listOf(
            File("app/src/main/java/com/jubersaleem/mobilegamingstreamer/$path"),
            File("src/main/java/com/jubersaleem/mobilegamingstreamer/$path")
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: throw AssertionError("missing source: $path")
        return file.readText()
    }

    // ---- phase 2: destination cards on the Live page -----------------------

    @Test
    fun livePageRendersToggleCardsNotARowSummary() {
        val page = src("StreamControlCentre.kt")
        assertTrue(
            "the page must build DestinationCard rows",
            page.contains("destinationCards.forEach { card ->") &&
                page.contains("DestinationCardRow(")
        )
        assertTrue(
            "the card model must carry the toggle + live dot fields",
            page.contains("data class DestinationCard(") &&
                page.contains("val enabled: Boolean") &&
                page.contains("val live: Boolean = false")
        )
        assertFalse(
            "the old summary row must be gone",
            page.contains("data class DestinationSummaryRow(")
        )
        assertFalse(
            "the old MANAGE detour must be gone",
            page.contains("label = \"MANAGE\"")
        )
    }

    @Test
    fun cardsCaptionSpeaksPlainWords() {
        val page = src("StreamControlCentre.kt")
        assertTrue(
            "the caption must come from DestinationCardsUi",
            page.contains("DestinationCardsUi.caption(onCount)")
        )
        val ui = src("destination/DestinationCardsUi.kt")
        assertTrue(
            "2 ON must say dual in plain words",
            ui.contains("2 destinations ON — both get the same stream (dual).")
        )
    }

    @Test
    fun liveDotsComeFromTheServiceOutputsLine() {
        val activity = src("MainActivity.kt")
        assertTrue(
            "cards must parse the service's outputs line",
            activity.contains("DestinationCardsUi.isLive(outputsLine,") &&
                activity.contains("destinationCards = buildDestinationCards(),")
        )
    }

    // ---- phase 3: destination sheets --------------------------------------

    @Test
    fun youtubeSheetFoldsStreamDetailsAndPresets() {
        val sheet = src("DestinationSheets.kt")
        assertTrue(
            "the YouTube sheet must edit the real broadcast metadata",
            sheet.contains("fun YouTubeDestinationSheet(") &&
                sheet.contains("BroadcastMetadata.cap(it, BroadcastMetadata.MAX_TITLE)") &&
                sheet.contains("BroadcastMetadata.PRIVACY_VALUES")
        )
        assertTrue(
            "the YouTube sheet must host the metadata presets",
            sheet.contains("ClaySectionLabel(\"Metadata presets\")") &&
                sheet.contains("onApplyPreset(preset.id)")
        )
        assertTrue(
            "the YouTube sheet must offer the vertical feed + account route",
            sheet.contains("ClaySectionLabel(\"Vertical feed (9:16)\")") &&
                sheet.contains("OPEN ACCOUNT PAGE")
        )
    }

    @Test
    fun sheetsHostPerDestinationQuality() {
        val editor = src("DestinationQuality.kt")
        assertTrue(
            "the quality editor must own the per-destination groups",
            editor.contains("fun DestinationQualityEditor(") &&
                editor.contains("DestinationProfileRules.QUALITIES") &&
                editor.contains("profile.effectiveVideoBitrateKbps()")
        )
        val sheet = src("DestinationSheets.kt")
        assertTrue(
            "both YouTube and custom sheets embed the quality editor",
            sheet.split("DestinationQualityEditor(dest = dest").size - 1 == 2
        )
    }

    @Test
    fun customSheetKeepsTheVaultFields() {
        val sheet = src("DestinationSheets.kt")
        assertTrue(
            "the custom sheet must keep the key-keeping save + delete",
            sheet.contains("fun CustomDestinationSheet(") &&
                sheet.contains("password = true") &&
                sheet.contains("DELETE SERVER")
        )
    }

    // ---- phase 4: retired routes + vocabulary ------------------------------

    @Test
    fun retiredRoutesRedirectToTheLivePage() {
        val shell = src("AppShell.kt")
        assertTrue(
            "both retired tokens must redirect together",
            shell.contains("SettingsRoutes.OUTPUT_LAYOUT,\n                    SettingsRoutes.BROADCAST_MANAGER -> RetiredRouteRedirect(")
        )
        assertTrue(
            "the redirect must land on STREAM exactly once per composition",
            shell.contains("private fun RetiredRouteRedirect(onLanded: () -> Unit) {") &&
                shell.contains("LaunchedEffect(Unit) { onLanded() }")
        )
        assertFalse(
            "no branch may still render the retired pages",
            shell.contains("OutputLayoutPage(") || shell.contains("BroadcastManagerPage(")
        )
    }

    @Test
    fun retiredPageFilesAreGoneButTheCardModelSurvives() {
        val main = File("app/src/main/java/com/jubersaleem/mobilegamingstreamer/OutputLayoutPage.kt")
        val manager = File("app/src/main/java/com/jubersaleem/mobilegamingstreamer/BroadcastManagerPage.kt")
        assertFalse("OutputLayoutPage.kt must be deleted", main.isFile)
        assertFalse("BroadcastManagerPage.kt must be deleted", manager.isFile)
        val editor = src("DestinationQuality.kt")
        assertTrue(
            "the destination card model the activity builds must survive",
            editor.contains("data class OutputLayoutDestination(")
        )
        val activity = src("MainActivity.kt")
        assertTrue(
            "the activity still builds the destinations the editors edit",
            activity.contains("private fun buildOutputLayoutDestinations()")
        )
    }

    @Test
    fun settingsListsNeitherRetiredPage() {
        val pages = src("ProductPages.kt")
        assertFalse(
            "Settings must not list Output Layout",
            pages.contains("title = \"Output Layout\"")
        )
        assertFalse(
            "Settings must not list Broadcast Manager",
            pages.contains("title = \"Metadata / Broadcast Manager\"")
        )
        assertFalse(
            "the Settings page signature must drop the removed callbacks",
            pages.contains("onOutputLayout: () -> Unit") ||
                pages.contains("onBroadcastManager: () -> Unit")
        )
    }

    @Test
    fun outputEngineeringHostsTheStreamingMode() {
        val workspace = src("StudioPages.kt")
        assertTrue(
            "the streaming mode group must live in Output Engineering",
            workspace.contains("ClaySectionLabel(\"Streaming mode\")") &&
                workspace.contains("fun streamingModeDescription(")
        )
        val shell = src("AppShell.kt")
        assertTrue(
            "the shell must wire the mode into the workspace page",
            shell.contains("streamingMode = state.streamingMode,") &&
                shell.contains("onSelectStreamingMode = actions.onSelectStreamingMode,")
        )
    }

    @Test
    fun vocabularyStaysOnDestinationStreamAccount() {
        val page = src("StreamControlCentre.kt")
        assertFalse(
            "user-facing copy must not say Output Layout",
            page.contains("\"Output Layout\"")
        )
        val workspace = src("StudioPages.kt")
        assertFalse(
            "user-facing copy must not point at Output Layout",
            workspace.contains("Output Layout.")
        )
    }
}
