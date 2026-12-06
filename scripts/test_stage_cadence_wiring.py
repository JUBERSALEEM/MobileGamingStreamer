#!/usr/bin/env python3
"""Source guards for Android glue, not a substitute for device/runtime tests."""
from pathlib import Path
import unittest

root = Path(__file__).resolve().parents[1] / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer'
def read(path): return (root / path).read_text()

class StageCadenceWiring(unittest.TestCase):
    def test_capture_counts_only_after_accepted_producer_acquisition(self):
        for file, acceptance in [('scene/ReferenceSceneSource.kt', 'if (health.acquired('),
                                 ('capture/DualOutputEngine.kt', 'if (frameHealth.acquired(')]:
            source = read(file)
            accepted = source.index(acceptance)
            increment = source.index('captureCadence.acquired()', accepted)
            self.assertLess(increment - accepted, 300)
            self.assertIn('captureCadence.reset()', source)
            self.assertIn('captureCadence.sample(', source)
            self.assertIn('captureCadence = ', source)
        coordinator = read('capture/AsiCoordinator.kt')
        self.assertIn('it.videoTimestamp, it.captureCadence)', coordinator)
        self.assertIn('Capture acquired · ${group.id}', read('capture/AsiControlModel.kt'))

    def test_fps_callback_has_sample_time_session_and_age_fences(self):
        service = read('capture/RtmpBroadcastService.kt')
        callback = service[service.index('stream.setFpsListener'):service.index('handler.removeCallbacks(sessionHeartbeat)', service.index('stream.setFpsListener'))]
        self.assertLess(callback.index('val sampledAt = SystemClock.elapsedRealtime()'), callback.index('handler.post {'))
        self.assertIn('activeSessionToken != sessionToken', callback)
        self.assertIn('recentEncoderFps.record(sessionToken, outputFps, sampledAt, now)', callback)
        self.assertIn('recentEncoderFps.begin(sessionToken)', service)
        self.assertIn('KEY_OUTPUT_FPS_AT', service)
        self.assertIn('EXTRA_STATUS_FPS_AT', service)
        overlay = read('overlay/FloatingControlService.kt')
        self.assertIn('fpsSnapshot.value(android.os.SystemClock.elapsedRealtime(),', overlay)
        self.assertIn('StatusObservationFence.current(', overlay)
        self.assertIn('KEY_STATUS_OWNER', overlay)
        self.assertIn('EXTRA_STATUS_OWNER', overlay)
        self.assertIn('statusOwnerId = java.util.UUID.randomUUID()', read('capture/ThermalWorkloadMonitor.kt'))
        self.assertIn('FloatingMetrics.fps(active, freshCodecFps())', overlay)
        self.assertIn('"CODEC FPS"', overlay)
        self.assertIn('"PREPARED"', overlay)
        self.assertIn('.putString(KEY_OUTPUT_RESOLUTION, reportedPreparedQuality)', service)
        self.assertIn('reportedPreparedQuality = ""', service)

    def test_report_does_not_relabel_selection_or_packet_events_as_receiver_fps(self):
        report = read('diagnostics/PipelineRecording.kt')
        self.assertIn('put("schema", 3)', report)
        self.assertIn('putNullable("selectedFps", value.selectedFps)', report)
        self.assertIn('put("originalRequest", value.originalRequest?.let', report)
        self.assertIn('?: JSONObject.NULL)', report)
        activity = read('MainActivity.kt')
        self.assertIn('StartupProfileFence.matchesBoth(', activity)
        self.assertIn('RequestedMediaEvidence.encode(reviewedRequests)', activity)
        self.assertIn('RequestedMediaEvidence.decode(', read('capture/RtmpBroadcastService.kt'))
        self.assertIn('"captureAcquiredCadence"', report)
        self.assertIn('"freshAtRecording"', report)
        self.assertIn('"videoPacketsPerSecond5"', report)
        self.assertNotIn('"senderVideoFps"', report)
        self.assertNotIn('"videoPacketFps5"', report)
        service = read('capture/RtmpBroadcastService.kt')
        self.assertIn('diagnosticSelectedProfiles = emptyList()', service)
        self.assertIn('diagnosticSelectedProfiles.getOrNull(index)', service)

if __name__ == '__main__': unittest.main()
