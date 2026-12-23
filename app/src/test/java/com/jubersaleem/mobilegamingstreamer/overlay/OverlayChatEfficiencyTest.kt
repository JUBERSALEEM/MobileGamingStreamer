package com.jubersaleem.mobilegamingstreamer.overlay

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 04 regression guards for the floating chat/overlay lifecycle.
 *
 * These complement the runtime [OverlayRefreshPolicyTest] by pinning the
 * production wiring that the JVM harness cannot execute directly (it needs
 * Android View/WindowManager/Handler). Each assertion checks a concrete
 * defect that was observed in the audit, not a style preference.
 */
class OverlayChatEfficiencyTest {

    private fun mainSource(path: String): String {
        val candidates = listOf(
            java.io.File("app/src/main/java/com/jubersaleem/mobilegamingstreamer/$path"),
            java.io.File("src/main/java/com/jubersaleem/mobilegamingstreamer/$path")
        )
        return candidates.firstOrNull { it.isFile }?.readText()
            ?: throw AssertionError("missing source: $path")
    }

    @Test
    fun chatCardsWindowUsesSharedClampAndRestoresSavedPosition() {
        val cards = mainSource("overlay/OverlayChatCardsController.kt")
        assertTrue(cards.contains("OverlayPosition.restore("))
        assertTrue(cards.contains("OverlayPosition(initialX, initialY).clampDraggedTo("))
        assertTrue(cards.contains("fun fitToDisplay()"))
        // The old hardcoded dp(120) clamp could leave a 280dp window mostly offscreen.
        assertFalse(cards.contains("bounds.width() - dp(120)"))
        assertFalse(cards.contains("bounds.height() - dp(120)"))
    }

    @Test
    fun chatCardsTickerAndVisibilityStayCoupled() {
        val cards = mainSource("overlay/OverlayChatCardsController.kt")
        assertTrue(cards.contains("OverlayRefreshPolicy.cardsVisible(ticking"))
        assertTrue(cards.contains("container?.visibility = View.GONE"))
        assertTrue(cards.contains("fun resetForNewSession()"))
        assertTrue(cards.contains("lastSeenSnapshot = snap"))
        // Card views are reused by key through the pure reconciler, which
        // detaches before re-inserting a view that needs a new child index.
        assertTrue(cards.contains("OverlayChatCardsReconciler.reconcile(host, window)"))
        assertTrue(cards.contains("view.parent != null"))
        assertTrue(cards.contains("renderedKeys = emptyList()"))
        // The old unsafe reorder branch is gone; addView lives only in the
        // parent-checked host adapter.
        assertFalse(cards.contains("if (view.parent !== box || box.getChildAt(index) !== view)"))
        val reconciler = mainSource("overlay/OverlayChatCardsReconciler.kt")
        assertTrue(reconciler.contains("if (current >= 0) host.removeViewAt(current)"))
        assertTrue(reconciler.contains("check(host.childCount == window.size)"))
    }

    @Test
    fun panelChatTickerReschedulesAndBaselinesOnStart() {
        val chat = mainSource("overlay/OverlayChatController.kt")
        assertTrue(chat.contains("if (ticking) handler.postDelayed(this, TICK_MS)"))
        assertTrue(chat.contains("lastSnapshot = ChatBus.current"))
        assertTrue(chat.contains("fun resetForNewSession()"))
    }

    @Test
    fun overlayServiceRefreshesAllWindowsOnDisplayChangeAndClearsSessionChat() {
        val service = mainSource("overlay/FloatingControlService.kt")
        val displayRefresh = service.substringAfter("private val displayRefresh = Runnable {")
            .substringBefore("private val permissionChanged")
        assertTrue(displayRefresh.contains("chatCards?.fitToDisplay()"))
        assertTrue(service.contains("chatController?.resetForNewSession()"))
        assertTrue(service.contains("chatCards?.resetForNewSession()"))
    }

    @Test
    fun stopClearsStaleDirectLikesAndSessionChat() {
        val service = mainSource("capture/RtmpBroadcastService.kt")
        val stop = service.substringAfter("directBroadcastId = null", "")
        assertTrue(stop.contains("directStatsLikes = null"))
        assertTrue(stop.contains("ChatBus.clearMessages()"))
    }
}
