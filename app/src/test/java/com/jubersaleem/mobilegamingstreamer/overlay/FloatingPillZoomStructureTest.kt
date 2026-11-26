package com.jubersaleem.mobilegamingstreamer.overlay

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Structure pins for the floating pill's user zoom (device-reported: the
 * pill was still too small, so the user can pinch it bigger or smaller).
 *
 * The service is census-excluded from the JVM harness (android.view deps),
 * so these pins keep the FIX STRUCTURE from regressing:
 *  - a ScaleGestureDetector drives dashZoom, clamped, persisted;
 *  - the pinch is the compact pill only; drag and tap stay untouched;
 *  - the window carries the scaled size and the view renders at that scale
 *    from its top-left pivot, so chrome and text zoom together;
 *  - the dense fit-stage decision uses the ZOOMED row width.
 */
class FloatingPillZoomStructureTest {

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
    fun pinchDrivesAPersistedClampedZoom() {
        assertTrue("pinch detector missing", service.contains("ScaleGestureDetector"))
        assertTrue("zoom field missing", service.contains("private var dashZoom"))
        assertTrue("zoom clamp missing", service.contains("coerceIn(ZOOM_MIN, ZOOM_MAX)"))
        assertTrue("zoom persistence missing", service.contains("putFloat(KEY_DASHBOARD_ZOOM, dashZoom)"))
        assertTrue("zoom restore missing", service.contains("getFloat(KEY_DASHBOARD_ZOOM, 1f)"))
        assertTrue(
            "zoom bounds must allow bigger and slightly smaller",
            service.contains("const val ZOOM_MIN = 0.8f") && service.contains("const val ZOOM_MAX = 2.5f")
        )
    }

    @Test
    fun pinchAppliesInPlaceWithoutBreakingDragOrTap() {
        assertTrue("in-place zoom applier missing", service.contains("private fun applyCompactZoom()"))
        // The scaled view renders from its top-left pivot inside the scaled window.
        assertTrue("pivot missing", service.contains("root.pivotX = 0f"))
        assertTrue(
            "an active pinch must own the gesture (no drag, no tap)",
            service.contains("if (scaleDetector.isInProgress) {")
        )
        assertTrue(
            "a finished pinch must not fold the pill on lift",
            service.contains("if (pinched) {")
        )
        // Only the compact pill zooms; the panel and cards keep their gestures.
        assertTrue(
            "zoom must be gated to the compact pill",
            service.contains("if (windowView !== compact) return true")
        )
    }

    @Test
    fun theDenseFitStageSeesTheZoomedRow() {
        assertTrue(
            "the dense flip must compare the ZOOMED width against the screen",
            service.contains("view.contentWidthPx() * dashZoom > available")
        )
        assertTrue(
            "creation must scale the window",
            service.contains("Math.round(metrics.heightPx * effective)")
        )
        assertTrue(
            "resize must scale the window",
            service.contains("Math.round(compactBaseHeightPx * effective)")
        )
    }

    @Test
    fun zoomSaturatesInsteadOfClipping() {
        // Device-reported: pinching large clipped the scaled row. The
        // effective zoom must be capped by the screen fit, while the
        // requested zoom stays persisted (it saturates, never clips).
        assertTrue(
            "an effective-zoom cap must exist",
            service.contains("private fun effectiveZoom(baseWidthPx: Int, screenW: Int): Float")
        )
        assertTrue(
            "the cap is the screen fit over the unscaled row",
            service.contains("min(dashZoom, screenW.toFloat() / baseWidthPx)")
        )
        assertTrue(
            "all three size paths must use the effective zoom",
            Regex("effectiveZoom\\(base, screenW\\)").findAll(service).count() == 2 &&
                Regex("effectiveZoom\\(baseWidth, screenW\\)").findAll(service).count() == 1
        )
    }
}
