package com.jubersaleem.mobilegamingstreamer.capture

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M8 Phase M structural pins: the service/UI wiring the JVM cannot
 * execute (Android/Compose files) is pinned by source-tree contract
 * instead — prepare args, clamp authority, telemetry plumbing, the
 * gated-ABR rule (N6 supersedes the Phase M no-ABR rule by explicit
 * requirement: automatic moves exist, but ONLY through the
 * margin/hysteresis/cooldown governor and the single shared
 * applier), and the advisory-only gate.
 */
class PhaseMStructureTest {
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
    fun prepareUsesWorkspaceIframeAndDefaultProfileLevel() {
        val service = src("capture/RtmpBroadcastService.kt")
        // I-frame interval is the workspace selection (M4), not a literal.
        assertTrue(
            "prepareVideo must take the workspace I-frame interval",
            service.contains("iframeSeconds, 0")
        )
        assertFalse(
            "hardcoded I-frame interval must be gone",
            service.contains("candidate.fps, 2, 0")
        )
        // Profile/level deliberately stay at the library default (-1):
        // the call passes exactly (w, h, bitrate, fps, iframe, rotation).
        assertFalse(service.contains("EXTRA_PROFILE"))
        assertFalse(service.contains("EXTRA_LEVEL"))
    }

    @Test
    fun hardwareH264StaysMandatory() {
        val service = src("capture/RtmpBroadcastService.kt")
        assertTrue(
            service.contains("CodecUtil.CodecType.HARDWARE, CodecUtil.CodecType.FIRST_COMPATIBLE_FOUND")
        )
    }

    @Test
    fun encoderFailureKeepsRecoveryGuidance() {
        val service = src("capture/RtmpBroadcastService.kt")
        assertTrue(
            "init failure must suggest 720p30",
            service.contains("Try 720p30")
        )
        assertTrue(
            "fallback must be messaged, not silent",
            service.contains("encoderFallbackMessage(")
        )
    }

    @Test
    fun serviceIsTheBitrateClampAuthority() {
        val service = src("capture/RtmpBroadcastService.kt")
        assertTrue(service.contains("EXTRA_STREAM_BITRATE"))
        assertTrue(service.contains("BitratePolicy.manualTargetOrNull(activeProfileQuality, activeProfileFps, raw)"))
        assertTrue(service.contains("BitratePolicy.clampBitrate(candidate.quality, candidate.fps, customBitrateBps)"))
    }

    @Test
    fun automaticBitrateIsGovernorGated() {
        // N6 supersedes the Phase M no-ABR rule by explicit
        // requirement -- but the replacement is narrow: automatic
        // moves exist ONLY through the sustainable-throughput
        // governor (margin + hysteresis + cooldown, measured
        // delivery only) and the single shared applier. Ungated
        // auto-switching stays banned.
        val service = src("capture/RtmpBroadcastService.kt")
        // Public control names are not automatic controllers. Ban the old
        // library/controller construction and ungated update API instead.
        for (banned in listOf("import com.pedro.library.util.BitrateAdapter", "BitrateAdapter(", "adaptiveBitrate(", "autoAdjust(")) {
            assertFalse("no ungated automatic bitrate control may exist: $banned", service.contains(banned))
        }
        assertTrue(
            "governor-gated ABR only",
            src("capture/AsiCoordinator.kt").contains("SustainableAbrPolicy()") && service.contains("tickGovernor(") &&
                service.contains("asi.evaluateNetwork(") && service.contains("asi.executeBitrate(")
        )
        // On-the-fly changes (manual AND governor) flow only through
        // the single shared applier.
        val calls = "setVideoBitrateOnFly\\(".toRegex().findAll(service).count()
        assertTrue("exactly one on-the-fly call site (the shared applier)", calls == 1)
        assertTrue(service.contains("fun applyEncoderBitrate("))
        // The adjust path never re-prepares or restarts the encoder.
        val applier = service.substringAfter("fun applyEncoderBitrate(").substringBefore("\n    }")
        assertFalse("no re-prepare in the adjust path", applier.contains("prepareVideo"))
        assertFalse("no release in the adjust path", applier.contains("release()"))
        // The manual choice stays the clamp authority AND the ceiling.
        assertTrue(service.contains("requestedBitrateBps = requested"))
    }

    @Test
    fun telemetryPlumbingEndToEnd() {
        val service = src("capture/RtmpBroadcastService.kt")
        for (extra in listOf(
            "EXTRA_STATUS_DROPPED_VIDEO",
            "EXTRA_STATUS_DROPPED_AUDIO",
            "EXTRA_STATUS_ENCODER_OK",
            "EXTRA_STATUS_SENDER_OK",
            "EXTRA_STATUS_NETWORK_OK",
            "EXTRA_STATUS_SURFACE_HINT"
        )) {
            assertTrue("service must publish $extra", service.contains("putExtra($extra,"))
        }
        val activity = src("MainActivity.kt")
        for (extra in listOf("EXTRA_STATUS_DROPPED_VIDEO", "EXTRA_STATUS_SURFACE_HINT", "EXTRA_STATUS_HEALTH")) {
            assertTrue("activity must read $extra", activity.contains(extra))
        }
        val pages = src("StudioPages.kt")
        assertTrue(pages.contains("StreamTelemetry("))
        assertTrue(pages.contains("summaryLines()"))
    }

    @Test
    fun probeIsSharedAndFailOpen() {
        val probe = src("capture/EncoderCapabilityProbe.kt")
        assertTrue(probe.contains("areSizeAndRateSupported"))
        assertTrue("probe failure reports UNKNOWN", probe.contains("VideoCapabilityGate.unknownStates()"))
        assertTrue("probe must not claim SUPPORTED on failure", !probe.contains("VideoCapabilityGate.allSupported()"))
        assertTrue("1440p stays the ceiling", VideoCapabilityGate.QUALITIES == listOf("720p", "1080p", "1440p"))
        val legacy = src("capture/H264SurfaceEncoder.kt")
        assertTrue(
            "legacy selector must share the probe listing",
            legacy.contains("EncoderCapabilityProbe.listSurfaceAvcEncoders()")
        )
    }

    @Test
    fun workspaceWiresGateBitrateAndIframe() {
        val pages = src("StudioPages.kt")
        assertTrue(pages.contains("VideoCapabilityGate.enabledResolutions("))
        assertTrue(pages.contains("VideoCapabilityGate.enabledFps("))
        assertTrue(pages.contains("BitratePolicy.guidance("))
        assertTrue(pages.contains("BitratePolicy.stepDownSuggestion("))
        assertTrue(pages.contains("enabledOptions ="))
        val shell = src("AppShell.kt")
        assertTrue(shell.contains("qualityUi = state.streamQuality"))
        assertTrue("global bitrate control removed", !shell.contains("onBitrate = actions.onBitrateChange"))
        assertTrue(shell.contains("onIframe = actions.onIframeChange"))
        val activity = src("MainActivity.kt")
        assertTrue(activity.contains("EncoderCapabilityProbe.probeStates("))
        assertTrue(activity.contains("EXTRA_IFRAME_SECONDS"))
    }

    @Test
    fun sdrStaysTheOnlyAdvertisedMode() {
        // M5: nothing anywhere may advertise HDR.
        val roots = listOf(
            File("app/src/main/java/com/jubersaleem/mobilegamingstreamer"),
            File("src/main/java/com/jubersaleem/mobilegamingstreamer")
        )
        val root = roots.firstOrNull { it.isDirectory }
            ?: throw AssertionError("source root not found")
        val hits = root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filter { file ->
                file.readText().contains("HDR", ignoreCase = false)
            }
            .map { it.name }
            .toList()
        assertTrue(
            "no source file may advertise HDR (found: $hits)",
            hits.isEmpty()
        )
    }
}
