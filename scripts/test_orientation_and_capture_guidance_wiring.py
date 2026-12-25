"""Static wiring checks for mixed-orientation evidence and honest capture-stop guidance.

Covers the two user-reported failures:
1. Two selected outputs with different orientations must not be evaluated through
   a single producer orientation or a single shared `portrait` boolean.
2. When Android ends MediaProjection, the floating HUD must surface an honest
   explanation (no fabricated OS reason), a reconnect action, and the true
   interrupted status instead of a bare LIVE chip.
"""
import pathlib
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
MAIN = ROOT / "app/src/main/java/com/jubersaleem/mobilegamingstreamer"


def read(rel: str) -> str:
    return (MAIN / rel).read_text(encoding="utf-8")


def src_segment(src: str, marker: str) -> str:
    start = src.index(marker)
    end = src.find("\n    private fun ", start + len(marker))
    return src[start:end if end > 0 else None]


class OrientationEvidenceWiring(unittest.TestCase):
    def test_recovery_evaluates_per_group_orientation(self):
        src = read("capture/DualOutputEngine.kt")
        self.assertIn("private fun portraitFor(groupId: String)", src)
        self.assertIn("cache.evidence(portraitFor(leaderId))", src)
        self.assertIn("EncoderRecoveryController(leader, portraitFor(leader), 3, 10_000L)", src)
        self.assertNotIn("val portrait = inputs.firstOrNull()?.profile?.orientation", src)

    def test_per_output_orientations_published_to_overlay(self):
        svc = read("capture/RtmpBroadcastService.kt")
        self.assertIn("EXTRA_STATUS_OUTPUT_ORIENTATIONS", svc)
        self.assertIn("private fun outputOrientationsLine()", svc)
        self.assertIn("diagnosticVerifiedCanvas(index)", svc)
        self.assertNotIn("dualPlan?.entries", src_segment(svc, "private fun outputOrientationsLine()"))
        self.assertIn("putString(KEY_OUTPUT_ORIENTATIONS, outputOrientationsLine())", svc)
        self.assertIn("putExtra(EXTRA_STATUS_OUTPUT_ORIENTATIONS, outputOrientationsLine())", svc)

    def test_orientation_refusal_is_visible_beside_lanes(self):
        shell = read("AppShell.kt")
        main = read("MainActivity.kt")
        self.assertIn("val orientationSaveError: String? = null", shell)
        self.assertIn("Orientation change not applied: $refusal", shell)
        self.assertIn("orientationSaveError = orientationSaveError", main)
        self.assertIn("orientationSaveError = status", main)


class CaptureInterruptionGuidanceWiring(unittest.TestCase):
    def test_no_fabricated_os_reason(self):
        policy = read("capture/CaptureSessionPolicy.kt")
        self.assertIn("fun captureInterruptionExplanation(", policy)
        self.assertIn("no reason code", policy)
        self.assertIn("Diagnostic source:", policy)
        # The term appears only in the comment explicitly denying such a state.
        self.assertEqual(policy.count("PERMISSION_REVOKED"), 1)
        self.assertIn("There is deliberately no PERMISSION_REVOKED state", policy)

    def test_service_records_bounded_source_and_honest_status(self):
        svc = read("capture/RtmpBroadcastService.kt")
        self.assertIn("private var lastCaptureInterruptionSource: String? = null", svc)
        self.assertIn("lastCaptureInterruptionSource = source.take(48)", svc)
        self.assertIn("putExtra(EXTRA_STATUS_CAPTURE_SOURCE", svc)
        self.assertIn("putString(KEY_CAPTURE_SOURCE", svc)

    def test_floating_hud_shows_explanation_reconnect_and_real_status(self):
        hud = read("overlay/FloatingControlService.kt")
        status = read("overlay/FloatingStatus.kt")
        self.assertIn("⚠ SCREEN CAPTURE ENDED", hud)
        self.assertIn("RECONNECT CAPTURE", hud)
        self.assertIn("EXTRA_AUTO_RECONNECT_CAPTURE", hud)
        self.assertIn("captureInterruptionExplanation(phase, captureSource)", hud)
        self.assertIn("capturePhase", status)
        self.assertIn("FloatingStatus.DEGRADED", status)
        self.assertIn("FloatingStatus.RECONNECTING", status)

    def test_reconnect_action_opens_fresh_consent_prompt(self):
        main = read("MainActivity.kt")
        hud = read("overlay/FloatingControlService.kt")
        self.assertIn("const val EXTRA_AUTO_RECONNECT_CAPTURE", hud)
        self.assertIn("FloatingControlService.EXTRA_AUTO_RECONNECT_CAPTURE", main)
        self.assertIn("window.decorView.post { reconnectCapture() }", main)
        self.assertIn("private fun reconnectCapture()", main)
        self.assertIn("pendingReauth = true", main)


if __name__ == "__main__":
    unittest.main()
