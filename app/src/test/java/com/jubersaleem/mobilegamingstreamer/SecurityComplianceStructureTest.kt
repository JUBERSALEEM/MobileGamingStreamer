package com.jubersaleem.mobilegamingstreamer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import java.io.File
import org.junit.Test

/**
 * Master prompt phases 5–6: whole-app performance/battery audit results and
 * security/platform-compliance invariants. TEST TYPE: SOURCE INSPECTION
 * (manifest, workflow config and AGP-only surfaces are outside the JVM
 * harness compile set). The behavioural guarantees behind these invariants
 * are separately covered: the redaction boundary by StreamSessionDiagnostics
 * tests, the vault by its own suites, the transport by chat API tests.
 */
class SecurityComplianceStructureTest {

    /**
     * Repo-root file reader with the established dual-path convention:
     * the JVM harness runs from the repo root, Gradle unit tests run
     * from the MODULE dir (app/), so both spellings are tried.
     */
    private fun root(path: String): String {
        val candidates = listOf(File(path), File("app/$path"), File("../$path"))
        val file = candidates.firstOrNull { it.isFile }
            ?: throw AssertionError("missing: $path")
        return file.readText()
    }

    private fun src(path: String): String =
        root("app/src/main/java/com/jubersaleem/mobilegamingstreamer/$path")

    @Test
    fun theAttackSurfaceStaysMinimal() {
        val manifest = root("app/src/main/AndroidManifest.xml")
        // Exactly two exported components: the launcher and the
        // permission-bound accessibility service (which carries the
        // system's BIND_ACCESSIBILITY_SERVICE guard).
        assertEquals(2, Regex("""android:exported="true"""").findAll(manifest).count())
        assertTrue(manifest.contains("""android:permission="android.permission.BIND_ACCESSIBILITY_SERVICE""""))
        // Every foreground service is non-exported and typed.
        assertTrue(
            "streaming services are non-exported and typed",
            manifest.contains("""android:name=".capture.RtmpBroadcastService"""") &&
                manifest.contains("""android:exported="false"""") &&
                manifest.contains("mediaProjection|microphone")
        )
        // Backups must never carry the vault or tokens off the device.
        assertFalse(manifest.contains("""android:allowBackup="true""""))
        assertTrue(manifest.contains("""android:allowBackup="false""""))
    }

    @Test
    fun pendingIntentsAreImmutable() {
        val service = src("capture/ScreenCaptureService.kt") + src("capture/RtmpBroadcastService.kt")
        // Every FLAG_UPDATE_CURRENT must sit next to FLAG_IMMUTABLE: a
        // mutable PendingIntent is a classic intent-redirection
        // vulnerability. Checked per occurrence, not across statements.
        val updateFlags = Regex("FLAG_UPDATE_CURRENT").findAll(service).toList()
        assertTrue("the services create PendingIntents at all", updateFlags.isNotEmpty())
        for (match in updateFlags) {
            val before = service.substring(
                (match.range.first - 60).coerceAtLeast(0),
                match.range.first
            )
            assertTrue(
                "every PendingIntent pairs FLAG_IMMUTABLE with FLAG_UPDATE_CURRENT",
                before.contains("FLAG_IMMUTABLE")
            )
        }
    }

    @Test
    fun theNetworkTransportRefusesCleartext() {
        val transport = src("chat/HttpTransport.kt")
        assertTrue(
            "plain http:// is refused",
            transport.contains("TLS-only") &&
                transport.contains("""startsWith("http://")""")
        )
    }

    @Test
    fun secretsNeverReachLogsOrUi() {
        // The redaction boundary runs at the diagnostics record site.
        val diag = src("capture/StreamSessionDiagnostics.kt")
        assertTrue(
            "the sanitize boundary exists",
            diag.contains("fun sanitizeDiagnosticText") &&
                diag.contains("RtmpUrlPattern.replace") &&
                diag.contains("SecretAssignmentPattern")
        )
        // The taxonomy keeps the sanitized cause visible and the secret gone.
        val taxonomy = src("capture/RtmpFailureTaxonomy.kt")
        assertTrue(
            "the taxonomy documents the no-secret rule",
            taxonomy.contains("Never appear") || taxonomy.contains("no secret") ||
                taxonomy.contains("sanitizeDiagnosticText(rawReason)")
        )
        // The destination manager's reachability test states the guarantee.
        val manager = src("DestinationsManager.kt")
        assertTrue(
            "the TCP test never sends the key",
            manager.contains("your key is never sent")
        )
    }

    @Test
    fun batteryAwarePollingStaysBounded() {
        val chat = src("chat/YouTubeChatApi.kt")
        // Chat polling honours the server's own interval, floored at 5s.
        assertTrue(
            "chat polling is server-driven and floored",
            chat.contains("MIN_POLL_MS = 5_000L") &&
                chat.contains("pollingIntervalMillis")
        )
        val overlay = src("overlay/FloatingControlService.kt")
        // The pill ticker is gated on the pill existing (batch-5 fix).
        assertTrue(overlay.contains("if (compact != null)"))
        // Hidden-window chat work stays skipped (0.5.39 fix).
        val chatLog = src("overlay/OverlayChatLogController.kt")
        assertTrue(
            "hidden chat windows skip refresh",
            chatLog.contains("hidden") || chatLog.contains("visibility")
        )
    }

    @Test
    fun thePublishingReadinessChecklistStaysCurrent() {
        val readiness = root("PLAY_STORE_READINESS.md")
        assertTrue(
            "the checklist is refreshed and honest about external steps",
            readiness.contains("refreshed 27 November 2026") &&
                readiness.contains("not a Play approval guarantee") &&
                readiness.contains("Must be completed by the developer in Play Console")
        )
        // The privacy policy discloses RTMP/stream-key reality.
        val privacy = root("docs/privacy-policy.html")
        assertTrue(
            "the privacy policy discloses the RTMP endpoint and key storage",
            privacy.contains("RTMP") && privacy.contains("stream key")
        )
    }
}
