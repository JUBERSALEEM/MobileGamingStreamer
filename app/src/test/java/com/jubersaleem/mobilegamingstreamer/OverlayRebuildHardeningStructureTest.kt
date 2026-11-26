package com.jubersaleem.mobilegamingstreamer

import org.junit.Assert.assertTrue
import java.io.File
import org.junit.Test

/**
 * Device-reported crash guard for the floating dashboard rebuild.
 *
 * `refreshDashboardForDisplay` runs on the MAIN thread via the
 * service's configuration callback; an exception escaping it killed
 * the whole process — the overlay AND the live stream. The service is
 * census-excluded from the JVM harness (android.app deps), so these
 * pins keep the hardening structure from regressing:
 *  - the rebuild is wrapped so no exception escapes to the looper;
 *  - an unsettled display (0-width/height mid-rotation) skips the tick;
 *  - a rejected window add rolls the bar back to a clean state instead
 *    of crashing, and clears the snapshot so the next trigger retries.
 */
class OverlayRebuildHardeningStructureTest {

    private fun src(path: String): String {
        val candidates = listOf(
            File("app/src/main/java/com/jubersaleem/mobilegamingstreamer/$path"),
            File("src/main/java/com/jubersaleem/mobilegamingstreamer/$path")
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: throw AssertionError("missing source: $path")
        return file.readText()
    }

    private val service = src("overlay/FloatingControlService.kt")

    @Test
    fun theConfigChangeRebuildCanNeverKillTheProcess() {
        val refresh = service
            .substringAfter("private fun refreshDashboardForDisplay()")
            .substringBefore("/** Push the current service truth into the dashboard. */")
        assertTrue(
            "the rebuild body must be wrapped in try/catch",
            refresh.contains("try {") && refresh.contains("catch (error: Exception)")
        )
        assertTrue(
            "the rebuild must log what it skipped",
            refresh.contains("dashboard rebuild skipped")
        )
        assertTrue(
            "a failed rebuild must leave a clean no-bar state",
            refresh.contains("compact = null") &&
                refresh.contains("compactParams = null") &&
                refresh.contains("liveDashboardView = null")
        )
    }

    @Test
    fun anUnsettledDisplayIsSkippedNotCrashed() {
        val refresh = service
            .substringAfter("private fun refreshDashboardForDisplay()")
            .substringBefore("/** Push the current service truth into the dashboard. */")
        assertTrue(
            "zero screen dimensions mid-configuration-change must skip the tick",
            refresh.contains("if (screenW <= 0 || screenH <= 0) return")
        )
        val create = service
            .substringAfter("private fun createCompact(type: Int, flags: Int)")
            .substringBefore("private fun resizeCompactToContent")
        assertTrue(
            "createCompact must guard the same unsettled-display case",
            create.contains("if (screenW <= 0 || screenH <= 0) return")
        )
    }

    @Test
    fun aRejectedWindowRollsBackInsteadOfCrashing() {
        val add = service
            .substringAfter("dashSnapshot = DashSnapshot(density, screenW, screenH, isDark, currentPlateId(), usedDense)")
            .substringBefore("if (layoutPreview) logLayoutPreview")
        assertTrue(
            "the window add must be guarded",
            add.contains("try {") && add.contains("wm.addView(root, lp)") &&
                add.contains("catch (error: Exception)")
        )
        assertTrue(
            "the rejected window must roll the bar back to a clean state",
            add.contains("dashboard window rejected") &&
                add.contains("dashSnapshot = null") &&
                add.contains("return")
        )
    }
}
