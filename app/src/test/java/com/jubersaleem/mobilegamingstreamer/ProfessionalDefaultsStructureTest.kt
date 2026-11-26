package com.jubersaleem.mobilegamingstreamer

import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfileRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import java.io.File
import org.junit.Test

/**
 * Device-ask professional pass, pinned at the source level for the
 * pieces the JVM harness cannot compile (Compose shell, activity,
 * sheets) or that must never drift back:
 *  - default quality 2K60 on the Live page and the default profile;
 *  - the theme opens white & cream (LIGHT) with an explicit SYSTEM
 *    choice still honoured;
 *  - the chosen color plate washes the main cards dynamically while
 *    the default stays transparent;
 *  - enabling a destination pops its setup sheet (the "ask");
 *  - the metadata pipeline routes (videos.update PUT + thumbnails.set
 *    media upload) live beside the other YouTube routes;
 *  - the activity enriches a fresh broadcast with the user's metadata
 *    and stores a re-encoded thumbnail.
 */
class ProfessionalDefaultsStructureTest {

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
    fun theDefaultQualityIs2K60Everywhere() {
        assertEquals("1440p", DestinationProfileRules.DEFAULT_QUALITY)
        assertEquals(60, DestinationProfileRules.DEFAULT_FPS)
        val activity = src("MainActivity.kt")
        assertTrue(
            "the Live page default must be 1440p",
            activity.contains("private var quality by mutableStateOf(\"1440p\")")
        )
        assertTrue(
            "the Live page default must be 60 fps",
            activity.contains("private var fps by mutableStateOf(\"60\")")
        )
    }

    @Test
    fun theThemeOpensWhiteAndCream() {
        val prefs = src("ThemePrefs.kt")
        assertTrue(
            "an absent theme value must open LIGHT (white & cream)",
            prefs.contains("\"SYSTEM\" -> ThemeMode.SYSTEM") &&
                prefs.contains("else -> ThemeMode.LIGHT")
        )
        val theme = src("AppTheme.kt")
        assertTrue(
            "the light surfaces must be warm-neutral paper (master prompt: not brown, not washed out)",
            theme.contains("background = Color(0xFFF6F4F1)") &&
                theme.contains("surface = Color(0xFFFCFBFA)")
        )
    }

    @Test
    fun thePlateWashFollowsTheChoiceOnMainCards() {
        val theme = src("AppTheme.kt")
        assertTrue(
            "the palette carries the card wash — the DEFAULT plate too (device ask)",
            theme.contains("val cardTint: Color = Color(0x12C81E1E)") &&
                theme.contains("cardTint = Color(0x1A8E1414)") &&
                theme.contains(".then(Modifier.drawBehind { drawRect(p.cardTint) })")
        )
        val adapter = src("ColorPlateTheme.kt")
        assertTrue(
            "a non-default plate must wash the cards in both modes",
            adapter.contains("cardTint = Color(spec.hudMid).copy(alpha = CARD_TINT_ALPHA_LIGHT)") &&
                adapter.contains("cardTint = Color(spec.hudMid).copy(alpha = CARD_TINT_ALPHA_DARK)")
        )
    }

    @Test
    fun enablingADestinationAsksThroughItsSheet() {
        val centre = src("StreamControlCentre.kt")
        assertTrue(
            "turning a destination ON must open its setup sheet",
            centre.contains("if (on) openSheetId = card.id")
        )
    }

    @Test
    fun theLivePageUpdatesTheMomentAnActionLands() {
        val activity = src("MainActivity.kt")
        val wiring = activity
            .substringAfter("onSaveDestinationProfile = { id, profile ->")
            .substringBefore("onSelectStreamingMode")
        assertTrue(
            "a profile save must bump the derivation tick (device-reported stale trigger)",
            wiring.contains("authGateTick += 1")
        )
    }

    @Test
    fun theMetadataRoutesLiveBesideTheOtherYouTubeRoutes() {
        val api = src("direct/YouTubeDirectApi.kt")
        assertTrue(
            "videos.update must be PUT on the documented route",
            api.contains("API_BASE + \"/videos?part=snippet\"") &&
                api.contains("transport.putJson(")
        )
        assertTrue(
            "thumbnails.set must POST raw bytes to the upload root",
            api.contains("API_UPLOAD_BASE = \"https://www.googleapis.com/upload/youtube/v3\"") &&
                api.contains("/thumbnails/set?videoId=") &&
                api.contains("uploadType=media") &&
                api.contains("transport.postRaw(")
        )
        assertTrue(
            "the 2 MB thumbnail ceiling is enforced before upload",
            api.contains("2_097_152")
        )
    }

    @Test
    fun theActivityEnrichesAFreshBroadcastAndStoresTheThumbnail() {
        val activity = src("MainActivity.kt")
        assertTrue(
            "provisioning must hand off to the metadata pipeline",
            activity.contains("enrichBroadcast(\n                            token,")
        )
        assertTrue(
            "the picked image must be re-encoded into app storage",
            activity.contains("private fun storePickedThumbnail(uri: android.net.Uri)") &&
                activity.contains("broadcast_thumbnail.jpg")
        )
        val sheets = src("DestinationSheets.kt")
        assertTrue(
            "the sheet must offer the category list",
            sheets.contains("VideoMetadataPlan.CATEGORY_IDS.keys.toList()")
        )
        assertTrue(
            "the sheet must say what is really sent",
            sheets.contains("Discoverability (sent with new broadcasts)")
        )
    }
}
