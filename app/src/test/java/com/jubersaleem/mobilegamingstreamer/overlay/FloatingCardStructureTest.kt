package com.jubersaleem.mobilegamingstreamer.overlay

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Source-level checks of the expanded card and the compact pill. These prove
 * the wiring and the structure (icon placement, one surface, action targets,
 * stop routing). They do NOT prove visual quality: that needs a screenshot
 * or a device, which are not part of this test.
 */
class FloatingCardStructureTest {

    private val pkgPath = "com/jubersaleem/mobilegamingstreamer"

    private fun file(path: String): File {
        val candidates = listOf(File("app/$path"), File(path))
        return candidates.firstOrNull { it.exists() } ?: error("missing $path")
    }

    private val service: String by lazy {
        file("src/main/java/$pkgPath/overlay/FloatingControlService.kt").readText()
    }

    private val mainActivity: String by lazy {
        file("src/main/java/$pkgPath/MainActivity.kt").readText()
    }

    /** The text of one private member, from its signature to the next member. */
    private fun member(source: String, signature: String): String {
        val start = source.indexOf(signature)
        assertTrue("missing $signature", start >= 0)
        val next = listOf("\n    private fun ", "\n    fun ", "\n    /**", "\n    private val ", "\n    override fun ")
            .map { source.indexOf(it, start + signature.length) }
            .filter { it > 0 }
            .minOrNull() ?: source.length
        return source.substring(start, next)
    }

    private val panel: String by lazy { member(service, "private fun createPanel(") }

    @Test
    fun theLauncherIconIsTheFirstItemInsideTheCardHeader() {
        val iconAt = panel.indexOf("getApplicationIcon(applicationInfo)")
        val titlesAt = panel.indexOf("val titles = LinearLayout")
        assertTrue("icon must be in the card", iconAt > 0)
        assertTrue("icon must be added before the titles", iconAt < panel.indexOf("header.addView(titles"))
        assertTrue("icon must be above the titles", titlesAt > 0)
        assertTrue("header must be part of the card content", panel.contains("content.addView(header)"))
    }

    @Test
    fun theCardIsOneSurfaceWithNoNestedCard() {
        assertEquals("one card surface", 1, Regex("""panelSurfaceBackground\(\)""").findAll(panel).count())
        assertEquals("one scroll root", 1, Regex("""ScrollView\(this\)""").findAll(panel).count())
        assertEquals("content added to the root once", 1, Regex("""addView\(content\)""").findAll(panel).count())
        // Metric cells are small inset tiles, not panels of their own.
        val tile = member(service, "private fun addMetricTile(")
        assertFalse("tiles must not use the card surface", tile.contains("panelSurfaceBackground"))
    }

    @Test
    fun metricsAreOrganisedAsTilesNotTextLines() {
        assertEquals("six metric tiles", 6, Regex("""addMetricTile\(""").findAll(panel).count())
        listOf("metricViewers", "metricChat", "metricDuration", "metricResolution", "metricFps", "metricBitrate").forEach {
            assertTrue("$it must be bound to a tile", panel.contains("$it = addMetricTile("))
        }
        assertFalse("old unstructured session lines must be gone", service.contains("sessLine("))
        assertFalse("old statistics line must be gone", service.contains("statsLine()"))
    }

    @Test
    fun threeSwitchesWithTheirRealStateAndTheWholeRowAsTheTarget() {
        assertEquals("three pill switches in the card", 3, Regex("""pillSwitch\(\)""").findAll(panel).count())
        assertEquals("three labelled rows", 3, Regex("""toggleRow\(""").findAll(panel).count())
        assertTrue("row is the touch target", service.contains("setOnClickListener { sw.performClick() }"))
        assertTrue("state word beside the switch", service.contains("sw.stateLabel = stateText"))
    }

    @Test
    fun chatRevealsTheChatSectionInsideTheCard() {
        assertTrue(panel.contains("revealChatSection()"))
        val reveal = member(service, "private fun revealChatSection(")
        assertTrue("must scroll the card, not open a second window", reveal.contains("smoothScrollTo(0, section.top)"))
        assertFalse("must not create a second window", reveal.contains("wm.addView"))
        assertTrue("chat section is the one the card built", panel.contains("chatSectionView = chatSection"))
    }

    @Test
    fun settingsOpensTheAppSettingsPage() {
        assertTrue(panel.contains("openAppPage(PAGE_SETTINGS)"))
        assertTrue(service.contains("const val PAGE_SETTINGS = \"SETTINGS\""))
        val open = member(service, "private fun openAppPage(")
        assertTrue("page is passed as an extra", open.contains("putExtra(EXTRA_OPEN_PAGE, page)"))
        assertTrue("launches the app's main activity", open.contains("MainActivity::class.java"))
    }

    @Test
    fun mainActivityOnlyAcceptsKnownPagesFromTheCard() {
        assertTrue(mainActivity.contains("FloatingControlService.EXTRA_OPEN_PAGE"))
        val apply = member(mainActivity, "private fun applyRequestedPage(")
        assertTrue("unknown pages are ignored", apply.contains("if (requested in knownStudioPages)"))
        assertTrue("warm launches are handled too", mainActivity.contains("override fun onNewIntent(intent: Intent)"))
        assertTrue("SETTINGS is a known page", mainActivity.contains("\"SETTINGS\""))
    }

    @Test
    fun stopFromTheCardRequiresTwoTaps() {
        assertTrue("first tap goes through the confirmation", panel.contains("stopConfirm.onTap(now)"))
        assertTrue("the confirmation is not bypassed", panel.indexOf("stopConfirm.onTap(now)") < panel.indexOf("RtmpBroadcastService.requestStop"))
    }

    @Test
    fun theCompactPillNeverStopsDirectly() {
        assertTrue("the pill's expand target opens the card", service.contains("onExpand = { showPanel() }"))
        val compact = member(service, "private fun createCompact(")
        assertFalse("pill must not call requestStop", compact.contains("requestStop"))
    }

    @Test
    fun thePillIsSizedToItsContent() {
        val compact = member(service, "private fun createCompact(")
        assertTrue("the width is the measured row, capped to the screen", compact.contains("CompactPillFit.widthPx(view.pillWidthPx(available), screenW, density)"))
        assertTrue("the usable width leaves a screen margin", compact.contains("OverlayBarFit.availablePx"))
        val measure = member(read("overlay/LiveDashboardView.kt"), "private fun measureRow(")
        assertTrue("content is measured without a size constraint", measure.contains("View.MeasureSpec.UNSPECIFIED"))
        assertFalse("no fixed info-column width", read("overlay/LiveDashboardView.kt").contains("INFO_MAX_DP"))
        assertFalse("no preferred-width strip", compact.contains("choice.widthPx"))
    }

    @Test
    fun thePillResizesToItsContentAfterEveryRender() {
        val resize = member(service, "private fun resizeCompactToContent(")
        assertTrue("the window is updated in place", resize.contains("wm.updateViewLayout(root, lp)"))
        assertTrue("the position stays on screen after a resize", resize.contains("clamp(screenW, screenH, width, lp.height)"))
        assertTrue("a width change is the only thing that resizes", resize.contains("if (width == lp.width) return"))
        val render = member(service, "private fun renderDashboard(")
        assertTrue("every render re-measures the pill", render.contains("resizeCompactToContent()"))
    }

    @Test
    fun theDragClampUsesTheLiveWidthBecauseThePillResizes() {
        assertTrue("drag reads the current width, not a fixed one", service.contains("widthOf?.invoke()"))
        assertTrue("the pill passes its live width to the drag", service.contains("widthOf = { compactParams?.width ?: width }"))
    }

    @Test
    fun thePillShowsOnlyTheStatisticsItNeedsAndNoSecondChatControl() {
        val view = read("overlay/LiveDashboardView.kt")
        assertFalse("pill must not carry a total-views column", view.contains("\"VIEWS\""))
        assertFalse("pill must not carry a second chat control (the card has Chat)", view.contains("\"CHAT\""))
        assertTrue("chat count stays on the pill", view.contains("\"MSGS\""))
        assertTrue("viewers stay on the pill", view.contains("\"WATCHING\""))
        assertTrue("duration stays on the pill", view.contains("\"TIME "))
    }

    @Test
    fun broadcastStatesAreMappedAndStopIsShownUntilTheServiceReportsNoLiveOrStart() {
        val render = member(service, "private fun renderBroadcastState(")
        assertTrue(render.contains("floatingStatusFor("))
        listOf("FloatingStatus.LIVE", "FloatingStatus.STOPPING", "FloatingStatus.RECONNECTING", "FloatingStatus.STARTING", "FloatingStatus.ERROR", "FloatingStatus.IDLE")
            .forEach { assertTrue("$it must be rendered", render.contains(it)) }
        assertTrue("stop request is cleared only when not live or starting", service.contains("if (!broadcastActive && !broadcastStarting) stopRequested = false"))
    }

    @Test
    fun cardDurationTicksOnlyWhileTheCardIsVisible() {
        assertTrue(service.contains("if (panel?.visibility != View.VISIBLE) return"))
        assertTrue(service.contains("handler.post(sessionTicker)"))
    }

    @Test
    fun viewerAndViewCountsAreGatedOnTheActiveBroadcast() {
        val dashboard = member(service, "private fun renderDashboard(")
        assertTrue(dashboard.contains("if (broadcastActive && statsConcurrent >= 0) statsConcurrent else null"))
        assertTrue(dashboard.contains("if (broadcastActive && statsTotal >= 0) statsTotal else null"))
    }

    private fun read(path: String): String = file("src/main/java/$pkgPath/$path").readText()
}
