"""Source wiring guards only; codec/thermal/receiver acceptance needs a real device."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]
APP = ROOT / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer'
ENGINE = ROOT / 'scene-engine/src/main/java'


class MultistreamCadenceWiring(unittest.TestCase):
    def test_shared_and_independent_outputs_observe_keyframes(self):
        for name in ('MultiRtmpStream', 'OutputPipeline'):
            text = (APP / f'capture/{name}.kt').read_text()
            self.assertIn('KeyframeCadence()', text)
            self.assertIn('keyframeCadence.onFrame(info.presentationTimeUs, isKeyframe)', text)
            self.assertIn('KeyframeCadence.WARNING_GAP_US', text)

    def test_capture_rate_is_not_preview_rate_in_disguise(self):
        capture = (ENGINE / 'com/arcstream/studio/capture/ScreenCaptureService.kt').read_text()
        self.assertIn('targetFps: Int = TARGET_FPS', capture)
        self.assertIn('CaptureCadence(targetFps)', capture)
        self.assertNotIn('now - lastEmitNanos < NANOS_PER_FRAME', capture)
        bridge = (ENGINE / 'com/jubersaleem/mobilegamingstreamer/sceneengine/ProgrammeRenderer.kt').read_text()
        self.assertIn('targetFps = targetFps', bridge)
        shared = (APP / 'scene/ReferenceSceneSource.kt').read_text()
        dual = (APP / 'capture/DualOutputEngine.kt').read_text()
        self.assertIn('val clock = OutputFrameClock(fps)', shared)
        self.assertIn('projection.createVirtualDisplay(', shared)
        self.assertIn('texture.updateTexImage()', dual)
        self.assertNotIn('ProgrammeCapture(context, projection', dual)
        self.assertNotIn('ProgrammeCapture(', shared)

    def test_each_output_retains_texture_storage(self):
        text = (APP / 'capture/DirectSceneGlRenderer.kt').read_text()
        self.assertIn('RenderTargetCache<Target>(::dispose)', text)
        self.assertIn('buffers.get(id, width, height)', text)
        self.assertIn('usedByOutput', text)
        self.assertIn('bitmap.generationId', text)
        self.assertNotIn('lockHardwareCanvas', text)
        self.assertNotIn('SurfaceTexture(', text)
        self.assertIn('if (isScreen) screen else texture', text)
        dual = (APP / 'capture/DualOutputEngine.kt').read_text()
        self.assertIn('DirectSceneGlRenderer()', dual)
        self.assertIn('sceneRenderer.releaseOutput(pipeline.id)', dual)

    def test_dual_output_cannot_fall_back_to_software_codec(self):
        text = (APP / 'capture/OutputPipeline.kt').read_text()
        self.assertIn('EncoderCapabilityProbe.listSurfaceAvcEncodersDetailed()', text)
        self.assertIn('EncoderCapabilityProbe.comboAnswer(listOf(it), width, height, fps)', text)
        self.assertIn('Hardware H.264 configuration could not be verified', text)
        self.assertIn('MediaCodec.createByCodecName(hardware.name)', text)
        self.assertNotIn('MediaCodec.createEncoderByType(', text)

    def test_plan_cannot_step_down_again_at_prepare(self):
        text = (APP / 'capture/RtmpBroadcastService.kt').read_text()
        self.assertIn('if (selectedEntry != null || planEntry != null) candidates.take(1) else candidates', text)

    def test_quality_controls_reach_saved_profiles_without_destructive_upgrade(self):
        text = (APP / 'MainActivity.kt').read_text()
        self.assertIn('onQualityChange = { updateSelectedVideo(', text)
        self.assertIn('onFpsChange = { updateSelectedVideo(', text)
        body = text.split('private fun updateSelectedVideo(', 1)[1].split('private fun matchSelectedOutputs', 1)[0]
        self.assertIn('SelectedVideoSettings.apply(', body)
        self.assertIn('CustomDestinationPolicy.YOUTUBE_ID in ids &&', body)
        self.assertIn('StreamingMode.CUSTOM', body)
        self.assertIn('if (!saved)', body)
        self.assertNotIn('profile.copy(quality = "1440p", fps = 30, videoBitrateKbps = 0)', text)


if __name__ == '__main__':
    unittest.main()
