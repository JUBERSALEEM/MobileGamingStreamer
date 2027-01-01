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
    fun theCardHeaderHasStatusAndMinimizeAndHideIcons() {
        assertTrue("live status pulse in header", panel.contains("OverlayIcon.LIVE_DOT"))
        assertTrue("minimize icon action", panel.contains("OverlayIcon.CHEVRON_DOWN"))
        assertTrue("close icon action", panel.contains("OverlayIcon.CLOSE"))
        assertTrue("minimize collapses to the pill", panel.contains("collapseCard()"))
        assertTrue("hide dismisses the bubble", panel.contains("dismissBubbleByDrag()"))
        assertTrue("header is part of the one card root", panel.contains("root.addView(header)"))
        assertTrue("pinned action bar is part of the one card root", panel.contains("root.addView(actionBar)"))
    }

    @Test
    fun theCardIsOneCompactTranslucentSurfaceWithOneScrollingBody() {
        assertEquals("one glass root", 1, Regex("""FloatingGlassDrawable\(hudFill""").findAll(panel).count())
        assertEquals("one scrolling body", 1, Regex("""ScrollView\(this\)""").findAll(panel).count())
        assertTrue("compact height cap", panel.contains("FloatingDeckTabs.MAX_HEIGHT_DP"))
        assertTrue("compact width cap", panel.contains("FloatingDeckTabs.MAX_WIDTH_DP"))
        assertTrue("glass fill uses HUD_CARD_ALPHA", panel.contains("HUD_CARD_ALPHA"))
        assertTrue("pixel format is translucent", panel.contains("PixelFormat.TRANSLUCENT"))
        // Inset metric tiles and chips are translucent glass, never the card surface.
        val tile = member(service, "private fun addMetricTile(")
        assertTrue("tiles use light glass", tile.contains("FloatingGlassDrawable(0x1AFFFFFF"))
    }

    @Test
    fun metricsAreOrganisedAsCompactTilesAndTabsAreFixed() {
        assertEquals("seven metric tiles", 7, Regex("""addMetricTile\(""").findAll(panel).count())
        listOf("metricWatching", "metricViews", "metricMessages", "metricDuration", "metricResolution", "metricFps", "metricBitrate").forEach {
            assertTrue("$it must be bound to a tile", panel.contains("$it = addMetricTile("))
        }
        assertFalse("old unstructured session lines must be gone", service.contains("sessLine("))
        assertFalse("old statistics line must be gone", service.contains("statsLine()"))
        // One button construction inside the fixed three-tab ORDER loop.
        assertEquals("fixed tab button loop", 1, Regex("""tabButtons\[tab.title\] = button""").findAll(panel).count())
        assertTrue("fixed tab contract", panel.contains("FloatingDeckTabs.ORDER.forEach"))
        assertFalse("no horizontal tab strip", panel.contains("HorizontalScrollView"))
        assertFalse("no merged long page", service.contains("mergedPanel"))
    }

    @Test
    fun threeSwitchesWithTheirRealStateAndTheWholeRowAsTheTarget() {
        assertEquals("three pill switches in the card", 3, Regex("""pillSwitch\(\)""").findAll(panel).count())
        assertEquals("three icon-driven rows", 3, Regex("""toggleRow\(""").findAll(panel).count())
        assertTrue("row is the touch target", service.contains("setOnClickListener { sw.performClick() }"))
        assertTrue("state word beside the switch", service.contains("sw.stateLabel = stateText"))
        assertTrue("unified vector icon language", service.contains("OverlayIcon.SPEAKER"))
    }

    @Test
    fun chatSwitchesTheSingleCardBodyAndNeverOpensASecondWindow() {
        assertTrue(panel.contains("chatSectionView = chatSection"))
        val reveal = member(service, "private fun revealChatSection(")
        assertTrue("switches to the chat tab", reveal.contains("FloatingDeckTabs.Tab.CHAT.title"))
        assertTrue("resets body scroll", reveal.contains("tabBody?.smoothScrollTo(0, 0)"))
        assertFalse("must not create a second window", reveal.contains("wm.addView"))
        val layout = member(service, "private fun applyPanelLayout(")
        assertTrue("body swaps one child", layout.contains("body.removeAllViews()"))
        assertTrue("focus follows visible chat only", service.contains("activeTab == FloatingDeckTabs.Tab.CHAT.title && panel?.visibility == View.VISIBLE"))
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
    fun stopFromTheCardRequiresTwoTapsAndIsPinnedOnEveryTab() {
        assertTrue("first tap goes through the confirmation", panel.contains("stopConfirm.onTap(now, attempt)"))
        assertTrue("the confirmation is not bypassed", panel.indexOf("stopConfirm.onTap(now, attempt)") < panel.indexOf("RtmpBroadcastService.requestStop"))
        assertTrue("action bar is pinned outside the scrolling body", panel.contains("root.addView(actionBar)"))
        assertTrue("pinned settings icon", panel.contains("OverlayIcon.SETTINGS"))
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
        assertTrue("the view paints the one glass capsule", compact.contains("LiveDashboardView already paints the one smoked-glass capsule"))
        val measure = member(read("overlay/LiveDashboardView.kt"), "private fun measureRow(")
        assertTrue("content is measured without a size constraint", measure.contains("View.MeasureSpec.UNSPECIFIED"))
        assertFalse("no fixed info-column width", read("overlay/LiveDashboardView.kt").contains("INFO_MAX_DP"))
        assertFalse("no preferred-width strip", compact.contains("choice.widthPx"))
    }

    @Test
    fun thePillResizesToItsContentAfterEveryRender() {
        val resize = member(service, "private fun resizeCompactToContent(")
        assertTrue("the window is updated in place", resize.contains("updateOverlay(root, lp)"))
        val adapter = member(service, "private fun updateOverlay(")
        assertTrue("updates retain attachment/permission checks", adapter.contains("windows.update(view)"))
        assertTrue(adapter.contains("wm.updateViewLayout(view, params)"))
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
    fun thePillCarriesTheSixEssentialElementsAndNoSecondChatControl() {
        val layout = read("overlay/FloatingPillLayout.kt")
        assertTrue("views is a pill element", layout.contains("\"VIEWS\""))
        assertTrue("messages is a pill element", layout.contains("\"MSGS\""))
        assertTrue("watching is a pill element", layout.contains("\"WATCHING\""))
        assertTrue("time is a pill element", layout.contains("\"TIME\""))
        assertFalse("app icon removed from the HUD", layout.contains("APP_ICON"))
        assertFalse("likes removed from the HUD",
            layout.contains("PillElement.LIKES") || layout.contains("\"LIKES\""))
        val view = read("overlay/LiveDashboardView.kt")
        assertFalse("pill must not carry a second chat control (the card has Chat)", view.contains("\"CHAT\""))
    }

    @Test
    fun theCardCarriesEveryRequiredField() {
        // Stream title, destination, watching, total views, messages, duration,
        // prepared resolution, codec FPS, measured bitrate, connection status.
        listOf("\"TITLE\"", "\"WATCHING\"", "\"VIEWS\"", "\"MESSAGES\"", "\"DURATION\"",
            "\"PREPARED\"", "\"CODEC FPS\"", "\"BITRATE\"").forEach {
            assertTrue("card must show $it", panel.contains(it))
        }
        assertTrue("destination is bound", panel.contains("destinationLabel = TextView("))
        assertTrue("connection status is bound", panel.contains("connectionLabel = TextView("))
        assertTrue("stream title is bound", panel.contains("metricTitle = TextView("))
        assertTrue("the title is blank-safe", service.contains("FloatingMetrics.title(streamTitle)"))
    }

    @Test
    fun theCardAudioSwitchesCallTheRealAudioState() {
        assertTrue("speaker toggles the device stream", panel.contains("toggleSpeakerMute()"))
        assertTrue("stream audio calls the service", panel.contains("RtmpBroadcastService.requestStreamAudioMutedForAttempt("))
        assertTrue("microphone calls the service", panel.contains("RtmpBroadcastService.requestMicMutedForAttempt("))
        assertTrue("the switches show the real state, not the last tap", service.contains("FloatingToggles.streamAudioSwitchOn("))
    }

    @Test
    fun collapseFromTheCardReturnsToThePillWhileLive() {
        assertTrue("collapse goes through the tested rule", panel.contains("collapseCard()"))
        val collapse = member(service, "private fun collapseCard(")
        assertTrue(collapse.contains("collapseTarget("))
        assertTrue("the pill is shown when that is the target", collapse.contains("CollapseTarget.PILL -> showCompact()"))
    }

    @Test
    fun overlayRecreationRecoversTheLifecycleTruth() {
        // A recreated overlay must not show STARTING and no TIME for a live stream.
        val refresh = member(service, "private fun refreshBroadcastState(")
        assertTrue(refresh.contains("KEY_DIRECT_LIVE_CONFIRMED"))
        assertTrue(refresh.contains("KEY_LIVE_START"))
        assertTrue(refresh.contains("KEY_DIRECT_PHASE"))
    }

    @Test
    fun liveIsGatedOnTheLifecycleInTheCardAndThePill() {
        assertTrue(member(service, "private fun renderBroadcastState(").contains("gatedByLifecycle(directPhase, directLiveConfirmed)"))
        assertTrue(member(service, "private fun renderDashboard(").contains("gatedByLifecycle(directPhase, directLiveConfirmed)"))
    }

    @Test
    fun broadcastStatesAreMappedAndStopIsShownUntilTheServiceReportsNoLiveOrStart() {
        val render = member(service, "private fun renderBroadcastState(")
        assertTrue(render.contains("floatingStatusFor("))
        listOf("FloatingStatus.LIVE", "FloatingStatus.STOPPING", "FloatingStatus.RECONNECTING", "FloatingStatus.STARTING", "FloatingStatus.ERROR", "FloatingStatus.IDLE")
            .forEach { assertTrue("$it must be rendered", render.contains(it)) }
        assertTrue("stop request is cleared only when not live or starting", service.contains("if (!broadcastActive && !broadcastStarting) {\n                stopRequested = false"))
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
