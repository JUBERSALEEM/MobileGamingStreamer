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
        self.assertIn('if (attempt != null) RtmpBroadcastService.requestStopForAttempt(this@FloatingControlService, attempt)\n                        else RtmpBroadcastService.requestStop(this@FloatingControlService)', overlay)
        self.assertIn('Session identity unavailable. Open the app to stop safely.', overlay)
    def test_ui_receiver_rejects_stale_and_cancels_queued_start(self):
        receiver = activity.split('private val startupStopReceiver', 1)[1].split('private val broadcastStatusReceiver', 1)[0]
        self.assertIn('StopRequestGate.accepts(', receiver)
        self.assertIn('startupAttemptId)', receiver)
        stop = activity.split('private fun onStopLive()', 1)[1].split('override fun onResume()', 1)[0]
        self.assertIn('putString(StartupPipeline.CANCELLED, attemptToStop)', stop)
        self.assertIn('requestStopForAttempt(this, attemptToStop)', stop)
    def test_recreated_activity_never_mutates_service_truth_on_delayed_heartbeat(self):
        restore = activity.split('private fun restoreBroadcastState()', 1)[1].split('override fun onStop()', 1)[0]
        self.assertIn('ServiceHeartbeatObservation.assess(', restore)
        self.assertNotIn('putBoolean(RtmpBroadcastService.KEY_ACTIVE', restore)
        self.assertNotIn('putLong(RtmpBroadcastService.KEY_BITRATE', restore)
        self.assertIn('ServiceHeartbeatObservation.assess(', overlay)
        start = activity.split('private fun acknowledgeGoLiveTap(', 1)[1].split('val referenceSharing', 1)[0]
        self.assertIn('CaptureOwnership.gate.holder()', start)
        self.assertIn('CaptureOwner.BROADCAST', start)
        receiver = activity.split('private val broadcastStatusReceiver', 1)[1].split('pendingCrashReport =', 1)[0]
        self.assertIn('EXTRA_STATUS_SESSION_WALL_START', receiver)
        self.assertIn('CaptureOwner.BROADCAST', receiver)
        patch = overlay.split('if (!intent.hasExtra(RtmpBroadcastService.EXTRA_STATUS_SESSION_WALL_START))', 1)[1].split('return', 1)[0]
        self.assertIn('CaptureOwner.BROADCAST', patch)

    def test_overlay_and_activity_mutations_are_bound_to_displayed_session(self):
        guard = service.split('private fun acceptsSessionControl(', 1)[1].split('private fun setBitrate(', 1)[0]
        self.assertIn('LiveSessionControlGate.accepts(', service)
        self.assertIn('matchesLiveAttempt(intent)', guard)
        self.assertIn('intent.hasExtra(value)', guard)
        self.assertIn('acceptsSessionControl(intent, EXTRA_STREAM_AUDIO_MUTED)', guard)
        self.assertIn('acceptsSessionControl(intent, EXTRA_MIC_MUTED)', guard)
        self.assertIn('if (!acceptsSessionControl(intent, EXTRA_BITRATE)) return', service)
        for name in ('requestBitrateForAttempt', 'requestStreamAudioMutedForAttempt', 'requestMicMutedForAttempt'):
            self.assertIn('RtmpBroadcastService.' + name, overlay)
            body = service.split('fun ' + name + '(', 1)[1].split('\n        }', 1)[0]
            self.assertIn('StartupPipeline.EXTRA_ATTEMPT, attempt', body)
        self.assertIn('RtmpBroadcastService.requestMicMutedForAttempt(this@MainActivity, it, attempt)', activity)
        self.assertIn('RtmpBroadcastService.requestAutoBitrateForSession(this@MainActivity, it, session)', activity)
        self.assertIn('if (acceptsSessionControl(intent, EXTRA_VISUAL_MODE)) setVisualQuality(intent)', service)
        self.assertIn('if (matchesLiveAttempt(intent)) updateScene(', service)
        self.assertIn('.putExtra(StartupPipeline.EXTRA_ATTEMPT, displayedControlAttempt)', activity)
        self.assertIn('sceneTransition.encode(), attempt)', activity)
        self.assertIn('EXTRA_STATUS_STREAM_MUTED', overlay)
        self.assertNotIn('streamAudioMuted = !on', overlay)
        self.assertNotIn('micMuted = !on', overlay)

    def test_notification_identity_is_unique_and_scoped(self):
        notification = service.split('private fun notification(', 1)[1].split('val aggregate =', 1)[0]
        self.assertIn('StopCommandIntent.notification(this, startupAttempt)', notification)
        intent = (root / 'capture/StopCommandIntent.kt').read_text()
        self.assertIn('setIdentifier(attempt)', intent)
        self.assertIn('putExtra(StartupPipeline.EXTRA_ATTEMPT, attempt)', intent)
        self.assertNotIn('setData(', intent)

if __name__ == '__main__': unittest.main()
