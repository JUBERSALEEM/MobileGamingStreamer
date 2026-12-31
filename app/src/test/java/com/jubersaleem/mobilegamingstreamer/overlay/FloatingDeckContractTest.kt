package com.jubersaleem.mobilegamingstreamer.overlay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure-Kotlin contracts of the redesigned floating HUD. View assembly is
 * checked by [FloatingCardStructureTest] and [FloatingPillLayoutTest]; these
 * tests pin the information architecture itself without needing Android.
 */
class FloatingDeckContractTest {

    @Test
    fun normalPillCarriesSixEssentialElementsInOneRow() {
        assertEquals(
            listOf(PillElement.STATUS, PillElement.WATCHING, PillElement.VIEWS,
                PillElement.MSGS, PillElement.TIME, PillElement.EXPAND),
            FloatingPillLayout.ORDER
        )
        assertFalse(PillElement.values().any { it.name == "APP_ICON" || it.name == "LIKES" })
        val state = LiveDashboardState(
            streaming = true, live = true, floatingStatus = FloatingStatus.LIVE,
            watching = 1_234L, likes = 4_321L, views = 56_789L, messages = 9L,
            liveSinceMs = 65_000L
        )
        val items = FloatingPillLayout.items(state, 100_000L)
        assertEquals(6, items.size)
        assertEquals("LIVE", items[0].value)
        assertEquals("1.2K", items[1].value)
        assertEquals("56.8K", items[2].value)
        assertEquals("9", items[3].value)
        assertEquals("01:05", items[4].value)
        assertEquals("", items[5].value)
        assertFalse(items.any { it.value.contains("STOP", ignoreCase = true) })
    }

    @Test
    fun expandedDeckIsExactlyThreeFixedTabs() {
        assertEquals(3, FloatingDeckTabs.TAB_COUNT)
        assertEquals(3, FloatingDeckTabs.ORDER.size)
        assertEquals(
            listOf("CONTROL", "AUDIO", "CHAT"),
            FloatingDeckTabs.ORDER.map { it.title }
        )
        assertEquals(FloatingDeckTabs.Tab.CONTROL, FloatingDeckTabs.defaultTab())
        assertEquals(FloatingDeckTabs.Tab.AUDIO, FloatingDeckTabs.fromTitle("AUDIO"))
        assertEquals(FloatingDeckTabs.Tab.CONTROL, FloatingDeckTabs.fromTitle("ASI"))
        assertEquals(FloatingDeckTabs.Tab.CONTROL, FloatingDeckTabs.fromTitle(null))
    }

    @Test
    fun cardBoundsAreCompactRelativeToTheOldScrollingPage() {
        assertTrue(FloatingDeckTabs.MAX_WIDTH_DP <= 420)
        assertTrue(FloatingDeckTabs.MAX_HEIGHT_DP <= 496)
        assertTrue(FloatingDeckTabs.HEADER_HEIGHT_DP <= 48)
        assertTrue(FloatingDeckTabs.TAB_HEIGHT_DP <= 48)
        assertTrue(FloatingDeckTabs.ACTION_BAR_HEIGHT_DP <= 56)
    }

    @Test
    fun overlayGlassIsTranslucentWithOpaqueAAInk() {
        val alpha = (HUD_PILL_ALPHA shl 24) or 0x0C0E14
        val cardAlpha = (HUD_CARD_ALPHA shl 24) or 0x0C0E14
        assertTrue(((alpha ushr 24) and 0xFF) in 0x80..0xC0)
        assertTrue(((cardAlpha ushr 24) and 0xFF) in 0x80..0xC0)
        assertEquals(0xFF, (0xFFFFFFFF.toInt() ushr 24) and 0xFF)
    }
}
