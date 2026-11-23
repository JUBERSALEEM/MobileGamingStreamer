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
}
