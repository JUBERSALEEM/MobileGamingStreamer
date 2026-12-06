#!/usr/bin/env python3
"""Source checks complement JVM gate tests; they do not simulate Android delivery."""
from pathlib import Path
import unittest
root = Path(__file__).resolve().parents[1] / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer'
service = (root / 'capture/RtmpBroadcastService.kt').read_text()
activity = (root / 'MainActivity.kt').read_text()
overlay = (root / 'overlay/FloatingControlService.kt').read_text()

class StopSessionWiring(unittest.TestCase):
    def test_both_service_entry_points_admit_only_current_scoped_attempt(self):
        self.assertIn('ACTION_STOP -> handleStopRequest(intent)', service)
        self.assertIn('ACTION_STOP -> intent?.let { handleStopRequest(it) }', service)
        body = service.split('private fun handleStopRequest(', 1)[1].split('private fun setAutoBitrate(', 1)[0]
        self.assertLess(body.index('StopRequestGate.accepts('), body.index('stopBroadcast()'))
        self.assertIn('StartupPipeline.EXTRA_ATTEMPT), startupAttempt', body)
    def test_overlay_confirmation_and_dispatch_share_displayed_identity(self):
        self.assertIn('stopConfirm.onTap(now, attempt)', overlay)
        self.assertIn('stopConfirm.isArmed(android.os.SystemClock.elapsedRealtime(), displayedAttempt)', overlay)
        self.assertIn('requestStopForAttempt(this@FloatingControlService, checkNotNull(displayedAttempt))', overlay)
        self.assertIn('Session identity unavailable. Open the app to stop safely.', overlay)
    def test_ui_receiver_rejects_stale_and_cancels_queued_start(self):
        receiver = activity.split('private val startupStopReceiver', 1)[1].split('private val broadcastStatusReceiver', 1)[0]
        self.assertIn('StopRequestGate.accepts(', receiver)
        self.assertIn('startupAttemptId)', receiver)
        stop = activity.split('private fun onStopLive()', 1)[1].split('override fun onResume()', 1)[0]
        self.assertIn('putString(StartupPipeline.CANCELLED, attemptToStop)', stop)
        self.assertIn('requestStopForAttempt(this, attemptToStop)', stop)
    def test_notification_identity_is_unique_and_scoped(self):
        notification = service.split('private fun notification(', 1)[1].split('val aggregate =', 1)[0]
        self.assertIn('StopCommandIntent.notification(this, startupAttempt)', notification)
        intent = (root / 'capture/StopCommandIntent.kt').read_text()
        self.assertIn('setIdentifier(attempt)', intent)
        self.assertIn('putExtra(StartupPipeline.EXTRA_ATTEMPT, attempt)', intent)
        self.assertNotIn('setData(', intent)

if __name__ == '__main__': unittest.main()
