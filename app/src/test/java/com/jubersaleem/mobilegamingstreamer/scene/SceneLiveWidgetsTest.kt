package com.jubersaleem.mobilegamingstreamer.scene

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * K9 data-widget contract: viewer-count states, compact counts, and the
 * on-air label. Renderer and previews share these functions, so the
 * assertions below pin the stream-visible text everywhere it appears.
 */
class SceneLiveWidgetsTest {

    @Test
    fun missingCountRendersStateToken() {
        assertEquals(
            SceneLiveWidgets.VIEWERS_LOADING_TOKEN,
            SceneLiveWidgets.renderViewers(
                SceneLiveWidgets.WidgetMetrics(viewerState = SceneLiveWidgets.ViewerState.LOADING)
            )
        )
        assertEquals(
            SceneLiveWidgets.VIEWERS_UNAVAILABLE_TOKEN,
            SceneLiveWidgets.renderViewers(SceneLiveWidgets.WidgetMetrics.EMPTY)
        )
        assertEquals(
            SceneLiveWidgets.VIEWERS_DISCONNECTED_TOKEN,
            SceneLiveWidgets.renderViewers(
                SceneLiveWidgets.WidgetMetrics(viewerState = SceneLiveWidgets.ViewerState.DISCONNECTED)
            )
        )
    }

    @Test
    fun zeroIsAValueNeverAPlaceholder() {
        assertEquals(
            "0",
            SceneLiveWidgets.renderViewers(
                SceneLiveWidgets.WidgetMetrics(viewerCount = 0L)
            )
        )
    }

    @Test
    fun negativeProviderGlitchClampsToZero() {
        assertEquals(
            "0",
            SceneLiveWidgets.renderViewers(
                SceneLiveWidgets.WidgetMetrics(viewerCount = -3L)
            )
        )
    }

    @Test
    fun deliveredCountBeatsAnyState() {
        assertEquals(
            "42",
            SceneLiveWidgets.renderViewers(
                SceneLiveWidgets.WidgetMetrics(
                    viewerCount = 42L,
                    viewerState = SceneLiveWidgets.ViewerState.DISCONNECTED
                )
            )
        )
    }

    @Test
    fun compactCounts() {
        assertEquals("999", SceneLiveWidgets.formatCount(999L))
        assertEquals("1K", SceneLiveWidgets.formatCount(1_000L))
        assertEquals("1.5K", SceneLiveWidgets.formatCount(1_500L))
        assertEquals("12K", SceneLiveWidgets.formatCount(12_000L))
        assertEquals("2.5M", SceneLiveWidgets.formatCount(2_500_000L))
        assertEquals("3B", SceneLiveWidgets.formatCount(3_000_000_000L))
        assertEquals("1M", SceneLiveWidgets.formatCount(999_999L))
        assertEquals("1B", SceneLiveWidgets.formatCount(999_999_999L))
    }

    @Test
    fun statusFollowsLiveTruthOnly() {
        assertEquals(
            SceneLiveWidgets.STATUS_LIVE_LABEL,
            SceneLiveWidgets.renderStatus(SceneLiveWidgets.WidgetMetrics(live = true))
        )
        assertEquals(
            SceneLiveWidgets.STATUS_OFF_AIR_LABEL,
            SceneLiveWidgets.renderStatus(SceneLiveWidgets.WidgetMetrics.EMPTY)
        )
    }

    @Test
    fun measureBoxesCoverEveryRenderedLabel() {
        // Worst-case boxes are string-length bounds (the renderer
        // measures glyphs; ASCII digits/letters make length a safe
        // proxy, same pattern as the H9 clock boxes).
        val viewersBox = SceneLiveWidgets.VIEWERS_WORST_CASE.length
        for (count in listOf(0L, 42L, 999L, 1_500L, 12_000L, 2_500_000L, 3_000_000_000L)) {
            val label = SceneLiveWidgets.formatCount(count)
            assertEquals("label $label exceeds VIEWERS box", true, label.length <= viewersBox)
        }
        for (token in listOf(
            SceneLiveWidgets.VIEWERS_LOADING_TOKEN,
            SceneLiveWidgets.VIEWERS_UNAVAILABLE_TOKEN,
            SceneLiveWidgets.VIEWERS_DISCONNECTED_TOKEN
        )) {
            assertEquals("token $token exceeds VIEWERS box", true, token.length <= viewersBox)
        }
        assertEquals(
            true,
            SceneLiveWidgets.STATUS_LIVE_LABEL.length <= SceneLiveWidgets.STATUS_WORST_CASE.length
        )
        assertEquals(
            SceneLiveWidgets.STATUS_OFF_AIR_LABEL,
            SceneLiveWidgets.STATUS_WORST_CASE
        )
    }
}
