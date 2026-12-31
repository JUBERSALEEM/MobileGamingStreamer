#!/usr/bin/env python3
"""Static wiring checks for bounded STOP recovery and motion bitrate headroom."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]
CAP = ROOT / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture'
OVERLAY = ROOT / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/overlay'


class StopRecoveryWiring(unittest.TestCase):
    def test_pure_stuck_cleanup_policy_requires_expired_grace_and_no_session(self):
        policy = (CAP / 'StuckCleanupRecoveryPolicy.kt').read_text()
        self.assertIn('const val CLEANUP_GRACE_MS = 12_000L', policy)
        self.assertIn('elapsedMs >= CLEANUP_GRACE_MS && captureHeldAfterRelease && !sessionActive', policy)

    def test_service_bounds_hung_native_cleanup_with_process_reset(self):
        service = (CAP / 'RtmpBroadcastService.kt').read_text()
        for token in ('private val stuckCleanupRestart = Runnable {',
                      'StuckCleanupRecoveryPolicy.shouldRestartProcess(',
                      'captureHeldAfterRelease = holder != null',
                      'android.os.Process.killProcess(android.os.Process.myPid())',
                      'cleanupGraceStartedAtMs = android.os.SystemClock.elapsedRealtime()',
                      'handler.postDelayed(stuckCleanupRestart, StuckCleanupRecoveryPolicy.CLEANUP_GRACE_MS)',
                      'CaptureOwnership.gate.releaseAfter(ticket, pending).whenComplete { _, failure ->',
                      'handler.removeCallbacks(stuckCleanupRestart)'):
            self.assertIn(token, service)

    def test_stop_request_escapes_zombie_stopping_latch(self):
        service = (CAP / 'RtmpBroadcastService.kt').read_text()
        for token in ('if (stopping && display == null && activeDualEngine == null &&',
                      'pendingDualRelease == null && pendingSharedRelease == null',
                      'stopping = false',
                      'publishState(false, BroadcastStatusMessages.STOPPED, 0L)'):
            self.assertIn(token, service)

    def test_overlay_stop_button_never_stays_disabled_indefinitely(self):
        overlay = (OVERLAY / 'FloatingControlService.kt').read_text()
        for token in ('const val STOP_COMPLETION_TIMEOUT_MS = 6_000L',
                      'private val stopCompletionTimeout = Runnable {',
                      'RtmpBroadcastService.requestStop(this)',
                      'handler.postDelayed(stopCompletionTimeout, STOP_COMPLETION_TIMEOUT_MS)',
                      'handler.removeCallbacks(stopCompletionTimeout)'):
            self.assertIn(token, overlay)
        self.assertGreaterEqual(overlay.count('handler.removeCallbacks(stopCompletionTimeout)'), 3)

    def test_dual_encoder_allows_bounded_motion_bitrate_peaks(self):
        pipeline = (CAP / 'OutputPipeline.kt').read_text()
        self.assertIn('MediaFormat.KEY_MAX_BIT_RATE', pipeline)
        self.assertIn('minOf(requestedBitrateBps * 3 / 2, 30_000_000)', pipeline)
        # RootEncoder lineage stays pinned (no library edit needed for peak headroom).
        self.assertEqual(1, pipeline.count('MediaFormat.KEY_MAX_BIT_RATE'))


if __name__ == '__main__':
    unittest.main()
