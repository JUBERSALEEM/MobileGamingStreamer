package com.jubersaleem.mobilegamingstreamer.overlay

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The floating total-message chat window (layer-2b), approved in
 * `docs/mockups/mockup-4-floating.png`.
 *
 * The window is View-system code running on a device, so these pins hold
 * its wiring in place: a separate overlay window owned by the service, the
 * TOTAL message view (session total in the header, full bus history in the
 * list), connection dots, drag persistence, and cards yielding while it is
 * open.
 */
class FloatingChatLogStructureTest {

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
    fun theServiceOwnsTheWindowLifecycle() {
        val service = src("overlay/FloatingControlService.kt")
        assertTrue("the FLOAT toggle exists", service.contains("private fun toggleChatLog()"))
        assertTrue(
            "the window is created lazily on the overlay window type",
            service.contains("OverlayChatLogController(")
        )
        assertTrue(
            "removal and destruction free the window",
            service.contains("chatLog?.destroy()") && service.contains("chatLog = null")
        )
    }

    @Test
    fun theWindowCarriesTheTotalMessageView() {
        val log = src("overlay/OverlayChatLogController.kt")
        assertTrue(
            "the header count is the SESSION total, not the capped ring size",
            log.contains("snap.totalReceived()")
        )
        assertTrue(
            "the list renders every message the bus holds",
            log.contains("for (message in snap.messages)") &&
                !log.contains("takeLast(")
        )
        assertTrue(
            "the position is persisted",
            log.contains("KEY_X") && log.contains("KEY_Y") &&
                log.contains("chat_log_x") && log.contains("chat_log_y")
        )
        assertTrue(
            "the log scrolls under the finger inside the window",
            log.contains("requestDisallowInterceptTouchEvent")
        )
    }

    @Test
    fun theWindowShowsWhetherChatIsConnected() {
        val log = src("overlay/OverlayChatLogController.kt")
        assertTrue(
            "per-provider connection dots are rendered in the header",
            log.contains("statusLine(snap)") && log.contains("ChatConnectionState.LIVE")
        )
    }

    @Test
    fun theGlancingCardsYieldWhileTheLogIsOpen() {
        val service = src("overlay/FloatingControlService.kt")
        assertTrue(
            "isPanelVisible counts the chat log, so cards hide while it is open",
            service.contains("panel?.visibility == View.VISIBLE || chatLog?.isVisible() == true")
        )
        val cards = src("overlay/OverlayChatCardsController.kt")
        assertTrue(cards.contains("!service.isPanelVisible()"))
    }

    @Test
    fun theLogWindowIsReadOndlyAndSecure() {
        val service = src("overlay/FloatingControlService.kt")
        val block = service.substring(
            service.indexOf("private fun toggleChatLog()"),
            service.indexOf("controller.show()")
        )
        assertFalse(
            "chat window must NOT be FLAG_SECURE (screenshots keep working)",
            block.contains("WindowManager.LayoutParams.FLAG_SECURE")
        )
        assertFalse(
            "no send row in the log window (sending stays in the full panel)",
            src("overlay/OverlayChatLogController.kt").contains("EditText")
        )
    }

    @Test
    fun thePanelChatOpensTheWindowAndShowsTheSessionTotal() {
        val controller = src("overlay/OverlayChatController.kt")
        assertTrue(
            "the FLOAT button is wired to the service toggle",
            controller.contains("onFloat") && controller.contains("FLOAT")
        )
        assertTrue(
            "the panel chat header shows the session total",
            controller.contains("LIVE CHAT · ") && controller.contains("totalLine(snap)")
        )
    }
}
