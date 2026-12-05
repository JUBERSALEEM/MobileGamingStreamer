"""Active Android wiring guards, not native codec/EGL/device verification."""
from pathlib import Path
import unittest
ROOT = Path(__file__).resolve().parents[1]
CAPTURE = ROOT / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture'

class ResourceCompletionWiring(unittest.TestCase):
    def test_each_dequeued_codec_buffer_has_a_lease_finalizer(self):
        source = (CAPTURE / 'OutputPipeline.kt').read_text()
        acquired = source.split('index >= 0 -> {', 1)[1].split('index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED', 1)[0]
        self.assertIn('withFrameLease(release = { active.releaseOutputBuffer(index, false) })', acquired)
        self.assertEqual(1, acquired.count('releaseOutputBuffer'))
        self.assertIn('val buffer = active.getOutputBuffer(index)', acquired)

    def test_engine_joins_retired_outputs_before_final_resource_completion(self):
        source = (CAPTURE / 'DualOutputEngine.kt').read_text()
        release = source.split('fun releaseAsync()', 1)[1]
        self.assertIn('return releaseCompletion.submitOnce', release)
        self.assertIn('retiredReleases.values.forEach', release)
        self.assertLess(release.index('retirementSteps.finish()'), release.index('Log.i(TAG, "engine released")'))

    def test_capture_claim_waits_for_completion_not_async_request(self):
        service = (CAPTURE / 'RtmpBroadcastService.kt').read_text()
        self.assertIn('pendingDualRelease = CaptureCleanup.combine(pendingDualRelease, engine.releaseAsync())', service)
        method = service.split('private fun releaseCaptureOwnership()', 1)[1].split('private fun releaseProjection()', 1)[0]
        self.assertIn('CaptureOwnership.gate.releaseAfter(ticket, pending)', method)
        self.assertIn('if (failure != null)', method)

    def test_partial_audio_encoder_is_owned_before_preparation(self):
        source = (CAPTURE / 'DualOutputEngine.kt').read_text()
        audio = source.split('private fun startAudio()', 1)[1].split('private fun stopAudio()', 1)[0]
        self.assertLess(audio.index('audioOwned = true'), audio.index('source.init('))
        self.assertLess(audio.index('audioEncoder = encoder'), audio.index('encoder.prepareAudioEncoder('))
        self.assertIn('stopAudio()', audio)

if __name__ == '__main__':
    unittest.main()
