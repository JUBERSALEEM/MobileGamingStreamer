#!/usr/bin/env python3
"""Capture startup source contracts; not Android device execution."""
from pathlib import Path
import unittest
ROOT = Path(__file__).resolve().parents[1] / "app/src/main/java/com/jubersaleem/mobilegamingstreamer"
A = (ROOT / "MainActivity.kt").read_text()
UI = (ROOT / "StreamControlCentre.kt").read_text()
class CaptureStartupHandoff(unittest.TestCase):
    def test_denial_updates_direct_phase(self):
        callback = A.split("private val projectionPermission =", 1)[1].split("if (pendingReauth) {", 2)
        denial = A.split('status = "Screen sharing permission was not granted"', 1)[1].split("return@registerForActivityResult", 1)[0]
        self.assertIn("Event.ConsentDenied", denial)
        self.assertIn("startupGate.cancel()", denial)
    def test_foreground_launch_and_deferred_resume(self):
        request = A.split("private fun requestProjection()", 1)[1].split("private fun reconnectCapture()", 1)[0]
        self.assertIn("Lifecycle.State.RESUMED", request)
        self.assertIn("captureRequestDeferred = true", request)
        self.assertIn("override fun onPostResume()", request)
        self.assertIn("capturePermissionInFlight", request)
    def test_no_unhandled_picker_launch_failure(self):
        request = A.split("private fun requestProjection()", 1)[1].split("private fun reconnectCapture()", 1)[0]
        self.assertIn("catch (_: Exception)", request)
        self.assertIn("Could not open Android screen sharing", request)
        self.assertIn("Stage.CONSENT", request)
    def test_late_cancel_result_cannot_start_capture_test(self):
        self.assertIn("if (!pendingLive && !pendingReauth && !captureTestRequested) return@registerForActivityResult", A)
        stop = A.split("private fun onStopLive()", 1)[1].split("override fun onResume()", 1)[0]
        self.assertIn("captureTestRequested = false", stop)
        self.assertIn("captureRequestDeferred = false", stop)
    def test_mirror_cannot_erase_owned_startup(self):
        self.assertIn("broadcastStarting = !broadcastActive && (provisioning || pendingLive ||", A)
    def test_idle_result_visible(self):
        feedback = UI.split('ClaySurface(shape = RoundedCornerShape(32.dp), depth = ClayDepth.Deep, pigment = ClayPigment.forCard(0))', 1)[1].split('if (broadcastActive) ClayButton', 1)[0]
        self.assertIn("Text(text = status", feedback)
        self.assertIn('goLiveBlockReason != null', feedback)
        self.assertIn('directPhaseLine(directPhase, directPhaseDetail)', feedback)
        self.assertNotIn('if (broadcastActive || broadcastStarting', feedback)
    def test_interrupted_pre_service_phase_is_recoverable(self):
        self.assertIn('!broadcastActive && directPhase == "PROVISIONING"', A)
        self.assertIn("Startup was interrupted before screen sharing", A)
    def test_stale_provisioning_cannot_clear_new_attempt(self):
        finish = A.split("private fun finishProvisioning(", 1)[1]
        stale = finish.split("if (provisionCancelled || !startupGate.isCurrent(generation)) {", 1)[1].split("}", 1)[0]
        self.assertNotIn("provisioning = false", stale)
    def test_return_from_picker_preserves_activity_owned_startup(self):
        start = A.split("override fun onStart()", 1)[1].split("val filter =", 1)[0]
        self.assertIn("if (!provisioning && !pendingLive && !awaitingYouTubeGrant", start)
        self.assertLess(start.index("if (!provisioning"), start.index("restoreBroadcastState()"))
    def test_permission_callback_after_stop_is_ignored(self):
        mic = A.split("private val microphonePermission =", 1)[1].split("private val projectionPermission =", 1)[0]
        self.assertIn("if (!pendingLive && !pendingReauth) return@registerForActivityResult", mic)
if __name__ == "__main__":
    unittest.main()
