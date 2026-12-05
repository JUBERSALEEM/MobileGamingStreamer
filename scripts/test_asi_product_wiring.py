#!/usr/bin/env python3
"""Structural cross-path checks supplement (not replace) Android integration tests."""
import pathlib
import unittest

root = pathlib.Path(__file__).resolve().parents[1] / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer'
def read(path):
    return (root / path).read_text()

class ProductWiring(unittest.TestCase):
    def test_network_decision_gets_fresh_per_destination_queue_evidence(self):
        service = read('capture/RtmpBroadcastService.kt')
        self.assertIn('healthMonitor.lastSampleAtMs, healthMonitor.queuePressure', service)
        self.assertIn('secondaryHealthMonitor.lastSampleAtMs, secondaryHealthMonitor.queuePressure', service)
        self.assertIn('sharedHealth.freshQueuePressure', service)
        self.assertIn('sharedHealth.pressuredWriteBps else sharedHealth.slowestWriteBps', service)
        self.assertIn('sharedHealth.pressuredSlot else sharedHealth.slowestSlot', service)
        self.assertIn('health.lastSampleAtMs, health.queuePressure, health.socketWriteBps', read('capture/ExtraOutputSlot.kt'))
        self.assertIn('sample.queuePressure && measuredBps < applied * marginDown', read('capture/SustainableAbrPolicy.kt'))

    def test_runtime_workload_tracks_real_render_handoffs_and_gates_recovery(self):
        engine = read('capture/DualOutputEngine.kt')
        asi = read('capture/AsiCoordinator.kt')
        self.assertIn('workloadOffers[pipeline.id] =', engine)
        self.assertIn('if (pipeline.presentation.submit(ptsNs)', engine)
        self.assertIn('workloadSubmissions[pipeline.id] =', engine)
        self.assertIn('snapshot.frames), producing && captureOk == true', engine)
        self.assertIn('recoveryEvidenceClear = measured.recoveryClear', engine)
        self.assertIn('count > previous || measured.pressured', engine)
        self.assertIn('!input.recoveryEvidenceClear', asi)
        self.assertIn('!it.backpressured && it.recoveryEvidenceClear', asi)
        self.assertIn('workloadDetails.getValue(id)', engine)

    def test_shared_scene_receives_its_stream_counter_for_start_and_reattach(self):
        service = read('capture/RtmpBroadcastService.kt')
        source = read('scene/ReferenceSceneSource.kt')
        stream = read('capture/MultiRtmpStream.kt')
        self.assertIn('encodedFrameCount = { stream.encodedFrameCount() }', service)
        self.assertIn('encodedFrameCount = { active.encodedFrameCount() }', service)
        self.assertIn('encoderOutputCounter.snapshot().frames', stream)
        self.assertIn('offeredFrames++', source)
        self.assertIn('submittedFrames++', source)
        self.assertIn('recoveryEvidenceClear = measured.recoveryClear', source)
        self.assertIn('captureOk == true && encoded != null', source)
        self.assertIn('measured.detail', source)

    def test_projection_diagnostic_receiver_has_explicit_export_policy(self):
        activity = pathlib.Path(__file__).resolve().parents[1] / 'app/src/debug/java/com/jubersaleem/mobilegamingstreamer/scene/ProjectionProbeActivity.kt'
        source = activity.read_text()
        self.assertIn('androidx.core.content.ContextCompat.RECEIVER_EXPORTED', source)
        self.assertNotIn('else registerReceiver(systemEvents, systemFilter)', source)

    def test_stream_page_renders_real_monitor_and_activity_state(self):
        page = read('StreamControlCentre.kt')
        shell = read('AppShell.kt')
        self.assertIn('ThermalWorkloadMonitor.state.collectAsState()', page)
        self.assertIn('ThermalWorkloadMonitor.outputState.collectAsState()', page)
        self.assertIn('qualityUi = state.streamQuality', shell)
        self.assertIn('streamingMode = state.streamingMode', shell)
        self.assertIn('Screen capture interrupted', read('LiveGuidance.kt'))

if __name__ == '__main__':
    unittest.main()
