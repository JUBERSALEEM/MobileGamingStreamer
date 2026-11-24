package com.jubersaleem.mobilegamingstreamer.capture

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression: RootEncoder setFilter(0, ...) on an empty filter list throws
 * IndexOutOfBoundsException (crash report 0.5.26/33, MainRender.setFilter).
 * The fix must add the first filter and only replace index 0 after install.
 */
class VisualFilterCrashRegressionTest {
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
    fun applyVisualQualityAddsFirstFilterBeforeReplacingIndex0() {
        val service = src("capture/RtmpBroadcastService.kt")
        // The fix: when no filter is installed, addFilter; otherwise setFilter(0,...).
        assertTrue(
            "first visual filter install must use addFilter",
            service.contains("gl.addFilter(filter)")
        )
        assertTrue(
            "existing visual filter must be replaced at index 0",
            service.contains("gl.setFilter(0, filter)")
        )
        assertTrue(
            "must guard on visualFilterInstalled",
            service.contains("if (visualFilterInstalled)") &&
                service.contains("gl.addFilter(filter)")
        )
    }
}
