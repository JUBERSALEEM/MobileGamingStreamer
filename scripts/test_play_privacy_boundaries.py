#!/usr/bin/env python3
"""Source regression checks only: these do NOT compile or certify Android behavior."""
from pathlib import Path
import unittest
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / "app/src/main/java/com/jubersaleem/mobilegamingstreamer"

def source(path):
    return (SRC / path).read_text()

class PlayPrivacyBoundaries(unittest.TestCase):
    def test_accessibility_does_not_claim_accessibility_tool_status(self):
        tree = ET.parse(ROOT / "app/src/main/res/xml/mgs_mic_accessibility_service.xml").getroot()
        android = "{http://schemas.android.com/apk/res/android}"
        self.assertEqual("false", tree.get(android + "isAccessibilityTool"))
        self.assertEqual("false", tree.get(android + "canRetrieveWindowContent"))

    def test_legacy_receivers_authenticate_senders(self):
        manifest = ET.parse(ROOT / "app/src/main/AndroidManifest.xml").getroot()
        android = "{http://schemas.android.com/apk/res/android}"
        permissions = manifest.findall("permission")
        self.assertTrue(any(p.get(android + "name") == "${applicationId}.permission.INTERNAL_CONTROL"
                            and p.get(android + "protectionLevel") == "signature" for p in permissions))
        for path in ("MainActivity.kt", "capture/RtmpBroadcastService.kt", "overlay/FloatingControlService.kt"):
            self.assertIn('packageName + ".permission.INTERNAL_CONTROL", null)', source(path))
            self.assertIn("Context.RECEIVER_NOT_EXPORTED", source(path))

    def test_raw_twitch_tls_checks_endpoint_before_handshake(self):
        text = source("chat/TwitchChatProvider.kt")
        self.assertLess(text.index('endpointIdentificationAlgorithm = "HTTPS"'), text.index("raw.startHandshake()"))

    def test_loopback_http_requires_explicit_test_opt_in(self):
        text = source("chat/HttpTransport.kt")
        self.assertIn("allowLoopbackForTests: Boolean = false", text)
        self.assertIn('!allowLoopbackForTests || !url.startsWith("http://")', text)
        self.assertNotIn("allowLoopbackForTests = true", "\n".join(p.read_text() for p in SRC.rglob("*.kt")))

    def test_crash_history_scrubs_before_storage(self):
        text = source("diagnostics/CrashReporter.kt")
        self.assertIn("CrashReportFormat.redact(event.trim()).take(MAX_EVENT_CHARS)", text)
        self.assertIn("events.map { CrashReportFormat.redact", text)
        self.assertIn("raw.lines().map { CrashReportFormat.redact", text)

    def test_deletion_is_scoped_and_disclosed(self):
        text = source("diagnostics/CrashCapture.kt")
        body = text.split("fun clearLocalHistory", 1)[1].split("private fun persistReport", 1)[0]
        self.assertIn("remove(KEY_REPORT).remove(KEY_STREAM).remove(KEY_CRUMBS).commit()", body)
        self.assertNotIn("StreamKeyVault", body)
        ui = source("ProductPages.kt")
        self.assertIn('Text("Clear local crash history?")', ui)
        self.assertIn("onClearLocalCrashHistory()", ui)
        self.assertIn("if (cleared) pendingCrashReport = null", source("MainActivity.kt"))
        self.assertIn("Clear local crash history", (ROOT / "docs/privacy-policy.html").read_text())

    def test_diagnostic_promotes_before_cleanup_and_projection(self):
        text = source("capture/ScreenCaptureService.kt").split("private fun startCapture", 1)[1]
        self.assertLess(text.index("startForeground("), text.index("releaseCaptureResources()"))
        self.assertLess(text.index("startForeground("), text.index("manager.getMediaProjection"))
        self.assertIn("if (projection !== activeProjection) return", text)

    def test_local_media_gates_at_loader_boundaries(self):
        for path in ("scene/SceneImageLoader.kt", "scene/SceneVideoProbe.kt", "scene/SceneVideoPlayer.kt"):
            self.assertIn("isValidImageUri(uriString)", source(path))

    def test_unlink_fences_callbacks_before_clearing_cache(self):
        text = source("chat/ChatSessionManager.kt").split("fun unlink(id:", 1)[1]
        self.assertLess(text.index("invalidateCallbacks(id)"), text.index("ChatBus.clearProvider(id)"))
        self.assertIn("generation != authGeneration", source("chat/YouTubeChatProvider.kt"))
        self.assertIn("generation != authGeneration", source("chat/TwitchChatProvider.kt"))

if __name__ == "__main__":
    unittest.main()
