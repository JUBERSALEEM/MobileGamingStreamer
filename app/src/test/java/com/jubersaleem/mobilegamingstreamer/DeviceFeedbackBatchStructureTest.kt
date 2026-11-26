package com.jubersaleem.mobilegamingstreamer

import com.jubersaleem.mobilegamingstreamer.direct.DirectQuota
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import java.io.File
import org.junit.Test

/**
 * Device feedback batch (0.5.39): false quota-limit error, rich default
 * wash on main cards, the three-tab floating big card with an always-
 * reachable chat tab, 10 broadcast templates, game quick picks, and the
 * 4 MB→2 MB thumbnail path. AGP-only surfaces are pinned at source level.
 */
class DeviceFeedbackBatchStructureTest {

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
    fun theQuotaGuardrailMatchesRealityAndSaysSo() {
        // Device-reported: a 1,000 cap false-positived while the real pool
        // had balance. The cap is 3,000 and the message names the guardrail
        // honestly instead of claiming YouTube itself refused.
        assertEquals(3_000, DirectQuota.DAY_CAP)
        val errors = src("direct/DirectErrors.kt")
        assertTrue(
            "the message must not claim YouTube's own limit",
            errors.contains("it protects your real YouTube quota") &&
                errors.contains("this is NOT YouTube's own")
        )
    }

    @Test
    fun theTenTemplatesSeedOnceAndNeverOverrideTheUser() {
        assertEquals(10, BroadcastMetadataSeeder.templates().size)
        val ids = BroadcastMetadataSeeder.templates().map { it.id }
        assertEquals("template ids are unique", ids.size, ids.toSet().size)
        val names = BroadcastMetadataSeeder.templates().map { it.name }
        assertTrue("BGMI template exists", names.contains("BGMI Ranked Grind"))
        assertTrue("Free Fire template exists", names.contains("Free Fire Ranked"))
        for (template in BroadcastMetadataSeeder.templates()) {
            assertNotNull(template.metadata.gameName)
            assertTrue(template.metadata.valid)
        }
        val activity = src("MainActivity.kt")
        assertTrue(
            "the seed is flag-guarded and only when the user has no presets",
            activity.contains("BroadcastMetadataSeeder.SEEDED_FLAG") &&
                activity.contains("loadedPresets.isEmpty()")
        )
    }

    @Test
    fun theGameNameFieldOffersTheRealMobileGames() {
        val picks = com.jubersaleem.mobilegamingstreamer.direct.VideoMetadataPlan.GAME_QUICK_PICKS
        assertTrue(picks.contains("BGMI"))
        assertTrue(picks.contains("PUBG Mobile"))
        assertTrue(picks.contains("Free Fire MAX"))
        assertTrue(picks.size >= 10)
        val sheets = src("DestinationSheets.kt")
        assertTrue(
            "the sheet renders the picks",
            sheets.contains("VideoMetadataPlan.GAME_QUICK_PICKS")
        )
    }

    @Test
    fun theThumbnailTakesUpTo4MBAndFitsYouTubes2MB() {
        val activity = src("MainActivity.kt")
        assertTrue(
            "the stored thumbnail steps quality down until it fits 2 MB",
            activity.contains("2_097_152L") &&
                activity.contains("for (quality in intArrayOf(88, 80, 72, 64, 56, 48))")
        )
        val sheets = src("DestinationSheets.kt")
        assertTrue(
            "the sheet tells the truth about the 4 MB pick",
            sheets.contains("up to 4 MB")
        )
    }

    @Test
    fun theDefaultBroadcastCarriesProfessionalMetadata() {
        val defaults = com.jubersaleem.mobilegamingstreamer.BroadcastMetadata()
        assertTrue(defaults.description.contains("#gaming"))
        assertTrue(defaults.tags.contains("#live"))
        assertTrue(defaults.valid)
        val sheets = src("DestinationSheets.kt")
        assertTrue(
            "the chat quick-send / defaults flow sees the new template defaults",
            sheets.contains("Discoverability (sent with new broadcasts)")
        )
    }

    @Test
    fun theOverlayChatLogSkipsHiddenWindowRenders() {
        val log = src("overlay/OverlayChatLogController.kt")
        assertTrue(
            "a hidden window is re-rendered by no tick (lag-free overlay ask)",
            log.contains("if (root?.visibility == View.VISIBLE) refresh()")
        )
    }

    @Test
    fun theSceneLayoutPlanExistsAndIsHonest() {
        val candidates = listOf(
            File("docs/SCENE_LAYOUT_PLAN.md"),
            File("../docs/SCENE_LAYOUT_PLAN.md")
        )
        val doc = candidates.firstOrNull { it.isFile }
            ?: throw AssertionError("missing docs/SCENE_LAYOUT_PLAN.md")
        val text = doc.readText()
        assertTrue(
            "the plan states it is not implemented",
            text.contains("PLAN ONLY")
        )
        assertTrue(
            "the plan follows the Streamlabs/OBS source model",
            text.contains("ordered list of sources") &&
                text.contains("Studio Mode") &&
                text.contains("stinger")
        )
    }
}
