package com.jubersaleem.mobilegamingstreamer.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure pins: breadcrumb ring, redaction, report shape. */
class CrashReporterTest {
    @Test fun secretsAreRedactedBeforeBreadcrumbPersistence() {
        val secrets = listOf(
            "RTMPS://live.example/private-publish-key",
            "Bearer private-bearer",
            "{\"access_token\":\"private-access\",\"refresh_token\":\"private-refresh\"}",
            "PASSWORD=private-password",
            "https://example.com/private-path?key=private-query"
        )
        secrets.forEach { raw ->
            val persisted = CrashBreadcrumbs.encode(CrashBreadcrumbs.append(emptyList(), raw))
            assertFalse(persisted.contains("private-"))
            assertFalse(CrashBreadcrumbs.decode(raw).joinToString().contains("private-"))
        }
    }

    @Test fun ringCapsOldestFirst() {
        var ring = emptyList<String>()
        repeat(CrashBreadcrumbs.MAX_EVENTS + 5) { ring = CrashBreadcrumbs.append(ring, "e$it") }
        assertEquals(CrashBreadcrumbs.MAX_EVENTS, ring.size)
        assertEquals("e5", ring.first())
        assertEquals("e${CrashBreadcrumbs.MAX_EVENTS + 4}", ring.last())
    }

    @Test fun ringSkipsBlanksAndCapsEvents() {
        val ring = CrashBreadcrumbs.append(listOf("a"), "   ")
        assertEquals(listOf("a"), ring)
        val long = CrashBreadcrumbs.append(emptyList(), "x".repeat(500))
        assertEquals(CrashBreadcrumbs.MAX_EVENT_CHARS, long.single().length)
    }

    @Test fun codecRoundTripsAndToleratesGarbage() {
        val events = listOf("go-live tapped", "gate passed")
        assertEquals(events, CrashBreadcrumbs.decode(CrashBreadcrumbs.encode(events)))
        assertEquals(emptyList<String>(), CrashBreadcrumbs.decode(null))
        assertEquals(emptyList<String>(), CrashBreadcrumbs.decode("  \n\n "))
        assertEquals(listOf("a", "b"), CrashBreadcrumbs.decode("a\n\nb\n"))
    }

    @Test fun redactStripsPublishUrls() {
        assertEquals(
            "connect rtmp://<redacted> failed",
            CrashReportFormat.redact("connect rtmp://a.rtmp.youtube.com/live2/sekret-key failed")
        )
        assertEquals(
            "x rtmps://<redacted>",
            CrashReportFormat.redact("x rtmps://live.facebook.com:443/rtmp/abc123")
        )
    }

    @Test fun redactStripsTokensAndKeys() {
        assertEquals(
            "auth Bearer <redacted> ok",
            CrashReportFormat.redact("auth Bearer ya29.secret-token ok")
        )
        assertEquals(
            "got streamKey=<redacted> end",
            CrashReportFormat.redact("got streamKey=sekret end")
        )
        assertEquals(
            "{\"streamName\":\"<redacted>\"}",
            CrashReportFormat.redact("{\"streamName\":\"sekret\"}")
        )
    }

    @Test fun redactCoversTunneledUrlsCredentialHeadersAndAdditionalSecrets() {
        assertEquals("connect rtmpt://<redacted> failed",
            CrashReportFormat.redact("connect rtmpt://user:pass@host/app/key failed"))
        assertEquals("connect rtmpts://<redacted> failed",
            CrashReportFormat.redact("connect rtmpts://host/app/key?signature=secret failed"))
        assertEquals("Proxy-Authorization: <redacted>",
            CrashReportFormat.redact("Proxy-Authorization: Basic dXNlcjpwYXNz"))
        assertEquals("x-api-key: <redacted>",
            CrashReportFormat.redact("x-api-key: private-api-key"))
        assertEquals("Cookie: <redacted>",
            CrashReportFormat.redact("Cookie: session=private-cookie; path=/"))
        assertEquals("signature=<redacted> sig=<redacted> session_id=<redacted>",
            CrashReportFormat.redact("signature=abcdef sig=abcdef session_id=abcdef"))
        assertEquals("Authorization: <redacted>",
            CrashReportFormat.redact("Authorization: Bearer private-header"))
        val once = CrashReportFormat.redact("Authorization: <redacted> key=<redacted>")
        assertEquals(once, CrashReportFormat.redact(once))
    }

    @Test fun redactLeavesOrdinaryTextAlone() {
        val line = "at com.jubersaleem.mobilegamingstreamer.MainActivity.startBroadcastFlow(MainActivity.kt:1180)"
        assertEquals(line, CrashReportFormat.redact(line))
        assertEquals(
            "NullPointerException: (no message)",
            CrashReportFormat.redact("NullPointerException: (no message)")
        )
    }

    @Test fun redactCapsLongLines() {
        val capped = CrashReportFormat.redact("y".repeat(500))
        assertTrue(capped.length <= CrashReportFormat.MAX_LINE_CHARS + 1)
        assertTrue(capped.endsWith("…"))
    }

    @Test fun reportCarriesSectionsRedacted() {
        val report = CrashReportFormat.formatCrashReport(
            appVersion = "0.5.26 (1)",
            threadName = "main",
            timeIso = "2026-11-23T12:00:00Z",
            throwableClass = "java.lang.SecurityException",
            throwableMessage = "connect rtmp://host/app/sekret denied",
            stackTrace = listOf("at com.Foo.bar(Foo.kt:1)"),
            causes = listOf("Caused by: x"),
            breadcrumbs = listOf("go-live tapped dest=MANUAL_RTMP", "gate passed")
        )
        assertTrue(report.contains("Mobile Gaming Streamer crash report"))
        assertTrue(report.contains("version: 0.5.26 (1)"))
        assertTrue(report.contains("- go-live tapped dest=MANUAL_RTMP"))
        assertTrue(report.contains("SecurityException"))
        assertTrue(report.contains("at com.Foo.bar(Foo.kt:1)"))
        assertTrue(report.contains("Caused by: x"))
        assertFalse("report must never carry the key", report.contains("sekret"))
        assertTrue(report.contains("rtmp://<redacted>"))
    }

    @Test fun reportToleratesEmpties() {
        val report = CrashReportFormat.formatCrashReport(
            "", "", "", "", null, emptyList(), emptyList(), emptyList()
        )
        assertTrue(report.contains("(no breadcrumbs)"))
        assertTrue(report.contains("(no stack frames)"))
        assertTrue(report.contains("(no message)"))
    }
}
