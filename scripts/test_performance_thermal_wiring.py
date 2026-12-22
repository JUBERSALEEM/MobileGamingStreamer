"""Source integration guards only. Not Android compilation or performance measurements."""
from pathlib import Path
import unittest
ROOT = Path(__file__).resolve().parents[1]
APP = ROOT / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer'

class PerformanceThermalWiring(unittest.TestCase):
    def test_shared_source_coalesces_capture_wakeups_without_unconditional_dirty_frames(self):
        s = (APP / 'scene/ReferenceSceneSource.kt').read_text()
        self.assertIn('if (firstPending) scheduleTick(0)', s)
        self.assertIn('handler.removeCallbacks(tick)', s)
        self.assertIn('clock.take(now, fresh || continuous)', s)
        self.assertNotIn('clock.take(now, true)', s)
        self.assertIn('else 50L', s)  # still checks the original startup bound
        self.assertIn('previous.completion', s)
        self.assertIn('clock.nextWakeDelayMs', s)

    def test_dual_wait_and_actual_codec_use_joint_admission(self):
        s = (APP / 'capture/DualOutputEngine.kt').read_text()
        self.assertIn('frameAvailableLock.wait(waitMs)', s)
        self.assertIn('nextWakeDelayMs(wakeNowNs, pipeline.id in continuousOutputs)', s)
        self.assertLess(s.index('EncoderWorkloadReader.evaluate'), s.index('if (!initEgl())'))
        self.assertIn('encoderName = admittedEncoders.getValue(groupFor(input.id).first().id)' , s)
        self.assertIn('if (!hasLatchedFrame)', s)
        self.assertIn('texture.updateTexImage()', s)

    def test_thermal_does_not_mutate_output_or_create_a_poller(self):
        s = (APP / 'capture/ThermalWorkloadMonitor.kt').read_text()
        for forbidden in ('Thread(', 'postDelayed(', 'scheduleAtFixedRate', 'setVideoBitrate', 'prepareVideo(', 'quality ='):
            self.assertNotIn(forbidden, s)
        service = (APP / 'capture/RtmpBroadcastService.kt').read_text()
        for token in ('ThermalWorkloadMonitor.start(this)', 'ThermalWorkloadMonitor.sample()',
                      'ThermalWorkloadMonitor.stop()', 'ThermalWorkloadMonitor.state.value.message'):
            self.assertIn(token, service)
        monitor = (APP / 'capture/NativeScenePreview.kt').read_text()
        self.assertIn('frameClock.take', monitor)
        self.assertIn('ThermalWorkloadMonitor.previewFps', monitor)

    def test_tunnel_receive_loop_uses_owned_socket_without_a_separate_poller(self):
        s = (ROOT / 'rtmp-transport/src/main/java/com/pedro/rtmp/rtmp/RtmpClient.kt').read_text()
        body = s.split('private suspend fun handleServerPackets(generation: Long)', 1)[1].split('private fun isAlive(generation: Long)', 1)[0]
        self.assertIn('while (scope.isActive && isCurrentAttempt(generation))', body)
        self.assertIn('handleMessages(generation)', body)
        self.assertIn('if (error is RtmpTunnelWriteException)', body)
        self.assertIn('reportReadFailure(', body)
        self.assertNotIn('delay(250.milliseconds)', body)
        self.assertNotIn('requestRead(', body)

    def test_quad_buffers_reused_without_geometry_change_or_feature_removal(self):
        s = (APP / 'capture/DirectSceneGlRenderer.kt').read_text()
        self.assertIn('writeVertices(quadPoints,', s)
        self.assertNotIn('uv.put(floatArrayOf(', s)
        for token in ('transition.outgoing', 'transition.upcoming', 'BackgroundMode.BLUR', 'layer.crop'):
            self.assertIn(token, s)

    def test_detached_preview_has_no_egl_query_fast_path_and_keeps_retirement(self):
        text = (APP / 'capture/NativeScenePreview.kt').read_text()
        draw = text.split('fun draw(texture:', 1)[1].split('private fun closeSurface()', 1)[0]
        fast = 'if (acquired == null && request == null) return'
        self.assertIn(fast, draw)
        self.assertLess(draw.index(fast), draw.index('EGL14.eglGetCurrentDisplay()'))
        self.assertIn('if (acquired !== request)', draw)
        self.assertIn('closeSurface()', draw)
        publish = text.split('fun publishCapture(', 1)[1].split('fun endCapture(', 1)[0]
        self.assertLess(publish.index('if (epoch != captureEpoch) return'), publish.index('val previous'))
        self.assertLess(publish.index('previous.height == height) return'), publish.index('captureSession.value ='))

if __name__ == '__main__':
    unittest.main()
