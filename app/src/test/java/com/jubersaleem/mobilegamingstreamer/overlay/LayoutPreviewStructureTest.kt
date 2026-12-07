package com.jubersaleem.mobilegamingstreamer.overlay

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The debug layout preview must stay debug-only, must never claim a live
 * broadcast. Both the public metrics and expanded controls allow screenshots.
 */
class LayoutPreviewStructureTest {

    private val pkgPath = "com/jubersaleem/mobilegamingstreamer"

    private fun file(path: String): File {
        val candidates = listOf(File("app/$path"), File(path))
        return candidates.firstOrNull { it.exists() }
            ?: error("missing $path (cwd=${File(".").absolutePath})")
    }

    private fun text(path: String): String = file(path).readText()

    @Test
    fun thereIsNoExportedReceiverInAnyBuild() {
        // The preview is started by `run-as` from the app's own uid, so no
        // component is exported to other apps, debug or release.
        // A debug manifest now hosts non-exported synthetic projection fixtures.
        // Assert the actual security boundary, not the absence of that file.
        val debugManifest = file("src/debug/AndroidManifest.xml")
        val document = javax.xml.parsers.DocumentBuilderFactory.newInstance()
            .newDocumentBuilder().parse(debugManifest)
        assertEquals("no debug receiver may be reintroduced", 0,
            document.getElementsByTagName("receiver").length)
        val allowed = setOf(".scene.ProjectionProbeActivity", ".scene.ProjectionProbeService")
        for (tag in listOf("activity", "activity-alias", "service", "provider")) {
            val components = document.getElementsByTagName(tag)
            for (index in 0 until components.length) {
                val attributes = components.item(index).attributes
                assertEquals("$tag must stay private", "false",
                    attributes.getNamedItem("android:exported")?.nodeValue)
                assertTrue("only synthetic projection fixtures belong in debug manifest",
                    attributes.getNamedItem("android:name")?.nodeValue in allowed)
            }
        }
        assertFalse("synthetic capture components must not ship in release manifest",
            text("src/main/AndroidManifest.xml").contains("ProjectionProbe"))
        val debugReceiver = listOf(
            File("src/debug/java/$pkgPath/overlay/DebugLayoutPreviewReceiver.kt"),
            File("app/src/debug/java/$pkgPath/overlay/DebugLayoutPreviewReceiver.kt")
        )
        assertFalse("exported preview receiver must be removed", debugReceiver.any { it.exists() })
        assertFalse(
            "main manifest must not declare a preview receiver",
            text("src/main/AndroidManifest.xml").contains("DebugLayoutPreviewReceiver")
        )
    }

    @Test
    fun theServiceStaysUnexported() {
        val manifest = text("src/main/AndroidManifest.xml")
        val service = manifest.substringAfter("FloatingControlService", "")
            .substringBefore("/>")
        assertTrue("FloatingControlService must be declared", service.isNotEmpty())
        assertTrue("FloatingControlService must stay exported=false", service.contains("android:exported=\"false\""))
    }

    @Test
    fun theServiceGatesThePreviewOnADebuggableBuild() {
        val service = text("src/main/java/$pkgPath/overlay/FloatingControlService.kt")
        assertTrue(service.contains("FLAG_DEBUGGABLE"))
        assertTrue(service.contains("if (isDebuggableBuild()) handleLayoutPreview(intent) else stopSelf()"))
    }

    @Test
    fun publicMetricsAndExpandedControlsAllowScreenshots() {
        val service = text("src/main/java/$pkgPath/overlay/FloatingControlService.kt")
        val flags = service.substringAfter("private fun dashboardWindowFlags()").substringBefore("private fun handleLayoutPreview")
        assertFalse(flags.contains("FLAG_SECURE"))
        assertTrue(service.contains("createPanel(type, overlayFlags)"))
        assertFalse(service.substringAfter("private fun createBubble()").substringBefore("private fun attachWindowDrag(").contains("FLAG_SECURE"))
        val panel = service.substringAfter("private fun createPanel(").substringBefore("private fun sectionLabel(")
        assertTrue(panel.contains("panelWindowFlags(flags), PixelFormat.TRANSLUCENT"))
        assertTrue(panel.contains("attachOverlay(root, lp)"))
        val dynamic = service.substringAfter("private fun panelWindowFlags(").substringBefore("private fun applyPanelLayout(")
        assertFalse(dynamic.contains("FLAG_SECURE"))
        assertTrue(dynamic.contains("FLAG_NOT_TOUCH_MODAL"))
        val bubble = service.substringAfter("private fun createBubble()").substringBefore("val icon =")
        assertFalse(bubble.contains("FLAG_SECURE"))
    }

    @Test
    fun thePreviewStateNeverClaimsALiveBroadcast() {
        val state = LiveDashboardState.layoutPreview()
        assertFalse(state.live)
        assertFalse(state.streaming)
        assertNull(state.messages)
        assertNull(state.watching)
        assertNull(state.views)
        assertNull(state.liveSinceMs)
        assertEquals(0, state.fps)
        assertEquals("Stopped", state.statusLine())
    }
}
