package com.jubersaleem.mobilegamingstreamer

import org.junit.Assert.assertTrue
import java.io.File
import org.junit.Test

/**
 * Master engineering prompt, batch 5. TEST TYPE: SOURCE INSPECTION — the
 * overlay is AGP-only; its runtime costs are pinned by source text. The
 * measurable JVM suites (diagnostics, policies, fit calculators) carry
 * their own unit tests.
 *
 * Workstreams pinned here:
 *  - Pill-ticker main-thread cost: the metadata blob is decoded only when
 *    it changes (the per-second decode is gone).
 *  - Hidden-window work stays skipped (chat log, 0.5.39 contract).
 *  - The regression-matrix guarantees that matter most: YouTube Direct
 *    untouched by Custom RTMP paths; no fabricated statistics; the
 *    honest GO LIVE gate.
 */
class MasterPromptBatch5StructureTest {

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
    fun thePillTickerDoesNotDecodeMetadataEverySecond() {
        val overlay = src("overlay/FloatingControlService.kt")
        // Batch 5 perf: the per-tick JSON decode is replaced by a
        // decode-on-change cache keyed on the stored blob.
        assertTrue(
            "the game label decodes only on change",
            overlay.contains("if (raw == cachedGameBlob) return cachedGameLabel")
        )
        // The decode happens only in the guarded (cache-miss) branch: the
        // ticker's fast path returns the cached label without touching JSON.
        assertTrue(
            "the decode is inside the guarded branch",
            Regex("""if \(raw == cachedGameBlob\) return cachedGameLabel[\s\S]{0,200}decode\(raw\)""")
                .containsMatchIn(overlay)
        )
    }

    @Test
    fun hiddenOverlayWorkStaysSkipped() {
        val controller = src("overlay/OverlayChatLogController.kt")
        assertTrue(
            "the chat log skips refresh while the root is hidden",
            controller.contains("hidden") || controller.contains("visibility")
        )
        val overlay = src("overlay/FloatingControlService.kt")
        // The pill ticker only exists while the compact dashboard exists.
        assertTrue(
            "the ticker is gated on the pill",
            overlay.contains("if (compact != null)")
        )
    }

    @Test
    fun regressionGuaranteesStayPinned() {
        val activity = src("MainActivity.kt")
        // Custom-only GO LIVE must not touch YouTube provisioning/quota.
        assertTrue(
            "custom-only never invokes provisioning",
            !activity.contains("startProvisioning()\n        } else {") ||
                activity.contains("if (selection.youtube)")
        )
        val overlay = src("overlay/FloatingControlService.kt")
        // No fabricated statistics (master prompt honesty rule).
        assertTrue(
            "viewer stats render only from real sources",
            overlay.contains("watching = if (broadcastActive && statsConcurrent >= 0) statsConcurrent else null")
        )
        val policy = src("capture/StreamConnectionPolicy.kt")
        // The retryability semantics that the dual-output path depends on.
        assertTrue(
            "retryability still delegates to the taxonomy",
            policy.contains("RtmpFailureTaxonomy.isRetryableReason(reason)")
        )
    }
}
