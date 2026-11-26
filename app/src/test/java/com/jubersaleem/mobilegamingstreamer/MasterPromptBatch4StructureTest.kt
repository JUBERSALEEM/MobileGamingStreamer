package com.jubersaleem.mobilegamingstreamer

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import java.io.File
import org.junit.Test

/**
 * Master engineering prompt, batch 4. TEST TYPE: SOURCE INSPECTION — the
 * floating card is built with Android views inside the AGP-only overlay
 * service (not compiled by the JVM harness), so its contracts are pinned
 * by source text; the colour values are pinned where the palette file is
 * plain Kotlin (the palette compiles in the harness).
 *
 * Workstreams pinned here:
 *  - Landscape usability (root cause found this batch): the floating
 *    panel was a FIXED 320x520dp window; a phone's landscape height is
 *    well under 520dp, so the bottom controls were unreachable. The
 *    panel now fits the actual screen at creation, follows rotation,
 *    and its scrollable content keeps every control reachable.
 *  - Colour consistency: the warm beige/cream (which read as the
 *    reported "brown") is replaced with warm-neutral paper (light) and
 *    neutral charcoal (dark); the red identity, the card washes and the
 *    dynamic plate system are untouched.
 *  - Status accuracy + STOP placement stay as shipped.
 */
class MasterPromptBatch4StructureTest {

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
    fun theFloatingPanelFitsTheScreenInAnyOrientation() {
        val overlay = src("overlay/FloatingControlService.kt")
        // Creation sizes the panel to the ACTUAL screen, not a fixed 520dp.
        assertTrue(
            "panel size comes from the screen bounds",
            overlay.contains("val panelW = min(dp(320), screenWidthPx() - dp(24))") &&
                overlay.contains("val panelH = min(dp(520), screenHeightPx() - dp(24))")
        )
        // The initial position is clamped so the panel opens on-screen.
        assertTrue(
            "the opening position is clamped",
            overlay.contains("OverlayPosition(dp(12), dp(250))\n                .clamp(")
        )
        // Rotation re-fits the open panel (the pill alone did not suffice).
        assertTrue(
            "rotation re-fits the panel",
            overlay.contains("fitPanelToScreen()") &&
                overlay.contains("refreshDashboardForDisplay()\n                // Batch 4")
        )
        // The re-fit keeps the window within the screen and is guarded.
        assertTrue(
            "the re-fit clamps and guards the update",
            overlay.contains("val clamped = OverlayPosition(lp.x, lp.y).clamp(screenWidthPx(), screenHeightPx(), w, h)") &&
                overlay.contains("try { wm.updateViewLayout(root, lp) } catch (_: Exception) {}")
        )
        // Content scrolls, so a smaller landscape window never clips controls.
        assertTrue(
            "panel content scrolls",
            overlay.contains("val root = ScrollView(this).apply {")
        )
    }

    @Test
    fun theColourSystemIsNeutralProfessionalNotBrown() {
        val theme = src("AppTheme.kt")
        // Light: warm-neutral paper replaces the beige/cream that read as brown.
        assertTrue(
            "light background is warm-neutral paper",
            theme.contains("background = Color(0xFFF6F4F1)") &&
                theme.contains("surface = Color(0xFFFCFBFA)")
        )
        assertFalse(
            "the beige paper is retired",
            theme.contains("Color(0xFFF6EBDD)")
        )
        // Dark: neutral charcoal replaces the brown surfaces.
        assertTrue(
            "dark surfaces are neutral charcoal",
            theme.contains("background = Color(0xFF201C1A)") &&
                theme.contains("surface = Color(0xFF2A2624)")
        )
        // The red identity and the dynamic plate system survive untouched.
        assertTrue(
            "the red identity stays",
            theme.contains("primary = Color(0xFFC81E1E)") &&
                theme.contains("val cardTint: Color = Color(0x12C81E1E)")
        )
        val plates = src("ColorPlateSpec.kt")
        assertTrue(
            "the plate system is intact",
            plates.contains("object ColorPlateRegistry") || plates.contains("ColorPlateSpec")
        )
        // Contrast helpers still exist (readability contract).
        assertTrue(
            "text contrast values kept",
            theme.contains("DisabledText, deepened for 4.5:1")
        )
    }

    @Test
    fun statusesStayDistinctAndViewerStatsStayHonest() {
        val status = src("StudioStatus.kt")
        // The classification keeps every state the master prompt lists
        // distinct (STARTING/CAPTURING/LIVE/RECONNECTING/PARTIAL/ERROR/STANDBY).
        assertTrue(
            "all states classify distinctly",
            status.contains("BroadcastStatusKind.RECONNECTING") &&
                status.contains("BroadcastStatusKind.PARTIAL") &&
                status.contains("BroadcastStatusKind.STARTING") &&
                status.contains("BroadcastStatusKind.ERROR")
        )
        val overlay = src("overlay/FloatingControlService.kt")
        // Viewer stats are never invented for Custom RTMP: they render only
        // while a broadcast is active AND the service published a real count.
        assertTrue(
            "watching renders only from a real source",
            overlay.contains("watching = if (broadcastActive && statsConcurrent >= 0) statsConcurrent else null")
        )
        // STOP is on the STREAM tab, one tap away, behind the confirm.
        assertTrue(
            "STOP stays on the STREAM tab",
            overlay.contains("tabStream.addView(stop,")
        )
    }
}
