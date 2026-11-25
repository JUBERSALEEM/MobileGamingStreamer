package com.jubersaleem.mobilegamingstreamer.overlay

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The debug layout preview must stay debug-only, must never claim a live
 * broadcast, and must never weaken the real bar's FLAG_SECURE.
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
    fun theReceiverExistsOnlyInTheDebugSourceSet() {
        assertTrue(file("src/debug/java/$pkgPath/overlay/DebugLayoutPreviewReceiver.kt").exists())
        val releaseCopy = File(file("src/main/java/$pkgPath/overlay").absolutePath, "DebugLayoutPreviewReceiver.kt")
        assertFalse("receiver must not be in main", releaseCopy.exists())
        assertFalse(
            "main manifest must not declare the preview receiver",
            text("src/main/AndroidManifest.xml").contains("DebugLayoutPreviewReceiver")
        )
    }

    @Test
    fun theDebugManifestDeclaresOnlyThePreviewReceiver() {
        val manifest = text("src/debug/AndroidManifest.xml")
        assertTrue(manifest.contains("DebugLayoutPreviewReceiver"))
        assertTrue(manifest.contains("android:exported=\"true\""))
        assertTrue(manifest.contains("com.jubersaleem.mobilegamingstreamer.debug.LAYOUT_PREVIEW"))
        // Only the receiver is added; no service, permission or activity.
        assertFalse(manifest.contains("<service"))
        assertFalse(manifest.contains("<activity"))
        assertFalse(manifest.contains("<uses-permission"))
    }

    @Test
    fun theServiceGatesThePreviewOnADebuggableBuild() {
        val service = text("src/main/java/$pkgPath/overlay/FloatingControlService.kt")
        assertTrue(service.contains("FLAG_DEBUGGABLE"))
        assertTrue(service.contains("if (isDebuggableBuild()) handleLayoutPreview(intent) else stopSelf()"))
    }

    @Test
    fun theRealBarStaysSecureAndOnlyThePreviewDropsTheFlag() {
        val service = text("src/main/java/$pkgPath/overlay/FloatingControlService.kt")
        assertTrue(
            "release bar must keep FLAG_SECURE",
            service.contains("return if (layoutPreview) base else base or WindowManager.LayoutParams.FLAG_SECURE")
        )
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
