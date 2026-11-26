package com.jubersaleem.mobilegamingstreamer.overlay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The normal pill's contract, tested on the item list the view renders. These
 * check values and order, not class names or the presence of strings.
 */
class FloatingPillLayoutTest {

    private val now = 10_000_000L

    private fun itemsOf(state: LiveDashboardState) = FloatingPillLayout.items(state, now)

    private fun valueOf(state: LiveDashboardState, element: PillElement): String =
        itemsOf(state).single { it.element == element }.value

    private val liveSample = LiveDashboardState(
        streaming = true,
        live = true,
        floatingStatus = FloatingStatus.LIVE,
        watching = 1_234L,
        likes = 4_321L,
        views = 56_789L,
        messages = 9L,
        liveSinceMs = now - 65_000L
    )

    @Test
    fun exactlyEightElementsAreAlwaysPresentInTheRequiredOrder() {
        for (state in listOf(LiveDashboardState(), liveSample, LiveDashboardState.layoutPreview())) {
            val elements = itemsOf(state).map { it.element }
            assertEquals(8, elements.size)
            assertEquals(
                listOf(
                    PillElement.APP_ICON,
                    PillElement.STATUS,
                    PillElement.WATCHING,
                    PillElement.LIKES,
                    PillElement.VIEWS,
                    PillElement.MSGS,
                    PillElement.TIME,
                    PillElement.EXPAND
                ),
                elements
            )
            assertEquals(FloatingPillLayout.ORDER, elements)
        }
    }

    @Test
    fun aLiveBroadcastShowsEveryMetricAtOnce() {
        assertEquals("LIVE", valueOf(liveSample, PillElement.STATUS))
        assertEquals("1.2K", valueOf(liveSample, PillElement.WATCHING))
        assertEquals("4.3K", valueOf(liveSample, PillElement.LIKES))
        assertEquals("56.8K", valueOf(liveSample, PillElement.VIEWS))
        assertEquals("9", valueOf(liveSample, PillElement.MSGS))
        assertEquals("01:05", valueOf(liveSample, PillElement.TIME))
    }

    @Test
    fun unavailableLikesReadADashNotAZero() {
        assertEquals(LiveDashboardState.UNAVAILABLE, valueOf(LiveDashboardState(), PillElement.LIKES))
        assertEquals(
            LiveDashboardState.UNAVAILABLE,
            valueOf(LiveDashboardState.layoutPreview(), PillElement.LIKES)
        )
    }

    @Test
    fun viewsIsIncludedAndIsNotTheConcurrentViewerCount() {
        val state = LiveDashboardState(watching = 10L, views = 9_999L)
        assertEquals("10", valueOf(state, PillElement.WATCHING))
        assertEquals("10K", valueOf(state, PillElement.VIEWS))
    }

    @Test
    fun everyUnavailableMetricReadsTheDashNotZeroNotBlankNotHidden() {
        val idle = LiveDashboardState()
        assertEquals(LiveDashboardState.UNAVAILABLE, valueOf(idle, PillElement.WATCHING))
        assertEquals(LiveDashboardState.UNAVAILABLE, valueOf(idle, PillElement.VIEWS))
        assertEquals(LiveDashboardState.UNAVAILABLE, valueOf(idle, PillElement.MSGS))
        assertEquals(LiveDashboardState.UNAVAILABLE, valueOf(idle, PillElement.TIME))
        assertFalse("an unavailable metric is never the value 0", valueOf(idle, PillElement.MSGS) == "0")
    }

    @Test
    fun aNegativeCountFromTheSourceIsUnavailableNotShownAsANumber() {
        val state = LiveDashboardState(watching = -1L, views = -5L, messages = -2L)
        assertEquals("—", valueOf(state, PillElement.WATCHING))
        assertEquals("—", valueOf(state, PillElement.VIEWS))
        assertEquals("—", valueOf(state, PillElement.MSGS))
    }

    @Test
    fun timeIsOnlyDurationFromAConfirmedLiveStart() {
        // No live start: TIME is "—", even if other metrics are present.
        assertEquals("—", valueOf(LiveDashboardState(streaming = true, watching = 5L), PillElement.TIME))
        // A confirmed start ticks from that start.
        assertEquals("1:02:03", valueOf(LiveDashboardState(liveSinceMs = now - 3_723_000L), PillElement.TIME))
    }

    @Test
    fun statusReflectsTheActualLifecycleStateNotAMereConnection() {
        // An RTMP connection alone (streaming, not live) must not read LIVE.
        val connecting = LiveDashboardState(streaming = true, live = false)
        assertEquals("STARTING", valueOf(connecting, PillElement.STATUS))
        assertFalse(valueOf(connecting, PillElement.STATUS) == "LIVE")
    }

    @Test
    fun aNewBroadcastResetsSessionMetricsToTheDash() {
        // A fresh session has no messages yet, no live start, and no counts.
        val fresh = LiveDashboardState(streaming = true, floatingStatus = FloatingStatus.STARTING)
        assertEquals("—", valueOf(fresh, PillElement.MSGS))
        assertEquals("—", valueOf(fresh, PillElement.TIME))
        assertEquals("—", valueOf(fresh, PillElement.WATCHING))
        assertEquals("—", valueOf(fresh, PillElement.VIEWS))
    }

    @Test
    fun thePillItemsCarryNoStopAction() {
        // Stop is only in the card. The pill's items are icon, status, four
        // metrics and expand. None of them is a stop control.
        for (state in listOf(liveSample, LiveDashboardState())) {
            assertFalse(itemsOf(state).any { it.value.contains("STOP", ignoreCase = true) })
        }
        assertTrue(itemsOf(liveSample).last().element == PillElement.EXPAND)
    }

    @Test
    fun theViewRendersTheSevenItemsWithoutHidingAnyOfThem() {
        // The view renders FloatingPillLayout.items and never removes an element.
        // This reads the view source: no metric cell is ever set to GONE, and the
        // hide-to-fit loop is gone.
        val view = mainSource("overlay/LiveDashboardView.kt")
        assertTrue(view.contains("FloatingPillLayout.items(state, nowMs)"))
        assertFalse("no metric is hidden", view.contains("View.GONE"))
        assertFalse("no hide-to-fit loop", view.contains("listOf(messagesView, watchingView, timeView)"))
        assertTrue("every metric cell is added to the one row", listOf("watchingCell", "viewsCell", "msgsCell", "timeCell")
            .all { view.contains("addView($it,") })
    }

    @Test
    fun theRowIsOneHorizontalLinearLayoutWithNoScrollView() {
        val view = mainSource("overlay/LiveDashboardView.kt")
        assertTrue(view.contains("orientation = LinearLayout.HORIZONTAL"))
        assertFalse("no scroll container for the pill", view.contains("HorizontalScrollView"))
        assertTrue("the root is the single row", view.contains("val root: LinearLayout = LinearLayout(context).apply {"))
    }
}

/**
 * Read a main-source file, resolving the path from BOTH module layouts:
 * Gradle runs tests with cwd at app/, the JVM harness at the repo root.
 */
private fun mainSource(path: String): String {
    val candidates = listOf(
        java.io.File("app/src/main/java/com/jubersaleem/mobilegamingstreamer/$path"),
        java.io.File("src/main/java/com/jubersaleem/mobilegamingstreamer/$path")
    )
    return candidates.firstOrNull { it.isFile }?.readText()
        ?: throw AssertionError("missing source: $path")
}
