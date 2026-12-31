package com.jubersaleem.mobilegamingstreamer.diagnostics

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * G6 diagnostics-report pins: complete phone-only truth with secrets
 * structurally impossible (plus render-time sanitizing as backstop).
 */
class DiagnosticsReportTest {
    private fun input() = DiagnosticsReport.Input(
        appVersion = "0.5.26 (33)",
        buildFingerprint = "29adf77",
        packageName = "com.jubersaleem.mobilegamingstreamer",
        signingSha1 = "FB:37:00",
        generatedAtIso = "2026-11-23T00:00:00Z",
        destinations = listOf(
            DiagnosticsReport.DestinationRow("YouTube", "platform", "CONNECTED", "LIVE"),
            DiagnosticsReport.DestinationRow("Twitch", "custom-rtmp", "CONFIGURED", "CONNECTING")
        ),
        selectionLine = "YouTube + Twitch",
        sessionId = "startup#7",
        lifecycleLine = "IDLE → PROVISIONING → READY → LIVE",
        incidents = listOf(DiagnosticsReport.Incident(3L, "stream_confirmed", "first frames")),
        stopEvents = listOf("STOP at +12s (overlay)"),
        projectionLine = "granted",
        encoderLine = "1080p30 hw",
        framesLine = "video flowing",
        outputsLine = "YouTube live",
        youTubeErrorsLine = "none",
        chatLine = "YOUTUBE LIVE",
        quotaLine = "direct 152/1000 • chat 40/10000"
    )

    @Test fun renderCarriesEverySection() {
        val report = DiagnosticsReport.render(input())
        for (needle in listOf(
            "0.5.26", "29adf77", "com.jubersaleem.mobilegamingstreamer", "FB:37:00",
            "YouTube", "Twitch", "CONFIGURED", "startup#7", "PROVISIONING",
            "stream_confirmed", "STOP at +12s", "granted", "1080p30",
            "video flowing", "Chat:", "Quota:", "never included"
        )) {
            assertTrue("missing: $needle", report.contains(needle))
        }
    }

    @Test fun renderNeverThrowsOnEmptyInput() {
        val report = DiagnosticsReport.render(DiagnosticsReport.Input("", "", "", "", ""))
        assertTrue(report.contains("none configured"))
        assertTrue(report.contains("none recorded"))
    }

    @Test fun straySecretsAreRedactedAtRender() {
        val dirty = input().copy(
            incidents = listOf(
                DiagnosticsReport.Incident(
                    1L, "connection_failed",
                    "dial rtmp://host/live/SECRETKEY failed key=abc123 token=zzz"
                )
            )
        )
        val report = DiagnosticsReport.render(dirty)
        assertFalse(report.contains("SECRETKEY"))
        assertFalse(report.contains("abc123"))
        assertFalse(report.contains("rtmp://host"))
        assertTrue(report.contains("<url-redacted>"))
        assertTrue(report.contains("<redacted>"))
    }

    private fun evidence() = DiagnosticsReport.Evidence(
        device = DiagnosticsReport.DeviceEvidence(
            versionName = "0.5.83", versionCode = 94L, androidApi = 35,
            deviceModel = "TestDevice", abi = "arm64-v8a",
            encoderIdentity = "c2.qti.avc.encoder", codec = "avc",
            selectedWidth = 1080, selectedHeight = 1920, selectedFps = 30
        ),
        framing = DiagnosticsReport.FramingEvidence(
            sourceWidth = 1920, sourceHeight = 1080,
            canvasWidth = 1080, canvasHeight = 1920,
            scaling = "FIT", rotationDegrees = 0,
            cropRect = "(0,0,1920,1080)", destinationRect = "(0,656,1080,608)",
            encoderWidth = 1080, encoderHeight = 1920, frameSizeMismatch = false
        ),
        rendering = DiagnosticsReport.RenderingEvidence(
            renderedFrames = 420L, localRenderCadenceFps = 29.8,
            gpuTimingMs = null, eglContextLossCount = 0,
            stageEventCounts = listOf("ENCODED_VIDEO lane 0: 150 events (30.0/s, local stage only)")
        ),
        encoder = DiagnosticsReport.EncoderEvidence(
            encodedFrames = 420L, localEncodedFps = 30.0,
            configuredBitrateBps = 6_000_000L, encodedBitrateBps = 5_700_000L
        ),
        transport = listOf(DiagnosticsReport.TransportEvidence(
            slot = 1, state = "LIVE", videoBytesWritten = 1024L,
            confirmedVideoProgress = true, reconnectAttempts = 1,
            deliveredBitrateBps = 5_600_000L
        )),
        audio = DiagnosticsReport.AudioEvidence(source = "shared audio encode", encodingStatus = "active session"),
        health = DiagnosticsReport.HealthEvidence(cpuMs = 900L, pssKb = 300_000, thermalStatus = "NONE")
    )

    @Test fun evidenceSectionsRenderWithHonestBoundaries() {
        val report = DiagnosticsReport.render(input().copy(evidence = evidence()))
        for (needle in listOf(
            "Build and device:", "0.5.83", "arm64-v8a", "c2.qti.avc.encoder",
            "Video framing (top-left pixels):", "(0,656,1080,608)", "frame-size mismatch false",
            "Rendering (local stage evidence):", "GPU timing NOT AVAILABLE",
            "Encoder (local):", "configured bitrate 6000000 bps", "encoded bitrate 5700000 bps",
            "Transport (per destination, socket-level only):", "delivered bitrate 5600000 bps",
            "Audio:", "Health:", "local render/encoder FPS are NOT receiver playback FPS",
            "receiver FPS NOT AVAILABLE"
        )) assertTrue("missing: $needle", report.contains(needle))
        assertFalse(report.contains("receiver playback FPS 30"))
    }

    @Test fun unavailableMetricsPrintNotAvailableInsteadOfZeros() {
        val report = DiagnosticsReport.render(
            DiagnosticsReport.Input("", "", "", "", "", evidence = DiagnosticsReport.Evidence(
                framing = DiagnosticsReport.FramingEvidence(),
                rendering = DiagnosticsReport.RenderingEvidence(),
                encoder = DiagnosticsReport.EncoderEvidence(),
                transport = listOf(DiagnosticsReport.TransportEvidence(slot = 1)),
                audio = DiagnosticsReport.AudioEvidence(),
                health = DiagnosticsReport.HealthEvidence()
            ))
        )
        assertTrue(report.contains("source NOT AVAILABLE"))
        assertTrue(report.contains("GPU timing NOT AVAILABLE"))
        assertTrue(report.contains("configured bitrate NOT AVAILABLE"))
        assertTrue(report.contains("write failures NOT AVAILABLE"))
        assertTrue(report.contains("A/V sync evidence NOT AVAILABLE"))
        assertTrue(report.contains("thermal NOT AVAILABLE"))
    }

    @Test fun everyNewFreeTextEvidenceFieldIsRedacted() {
        val dirty = "dial rtmp://host/live/SECRETKEY?token=SECRET_TOKEN key=abc123"
        val report = DiagnosticsReport.render(input().copy(evidence = DiagnosticsReport.Evidence(
            device = DiagnosticsReport.DeviceEvidence(
                versionName = dirty, deviceModel = dirty, abi = dirty, encoderIdentity = dirty, codec = dirty),
            framing = DiagnosticsReport.FramingEvidence(scaling = dirty, cropRect = dirty, destinationRect = dirty),
            rendering = DiagnosticsReport.RenderingEvidence(stageEventCounts = listOf(dirty)),
            encoder = DiagnosticsReport.EncoderEvidence(ptsProgression = dirty),
            transport = listOf(DiagnosticsReport.TransportEvidence(slot = 1, state = dirty, recoveryResult = dirty)),
            audio = DiagnosticsReport.AudioEvidence(source = dirty, route = dirty,
                encodingStatus = dirty, avSyncEvidence = dirty),
            health = DiagnosticsReport.HealthEvidence(thermalStatus = dirty)
        )))
        for (secret in listOf("SECRETKEY", "SECRET_TOKEN", "abc123", "rtmp://host")) {
            assertFalse("leaked $secret", report.contains(secret))
        }
        assertTrue(report.contains("<url-redacted>"))
        assertTrue(report.contains("<redacted>"))
    }
}
