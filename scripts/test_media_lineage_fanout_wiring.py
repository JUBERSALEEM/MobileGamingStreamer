#!/usr/bin/env python3
"""Production-wiring checks; JVM contracts do not execute Android/GL/RTMP."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]
CAP = ROOT / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture'
RTMP = ROOT / 'rtmp-transport/src/main/java/com/pedro/rtmp/rtmp'

class MediaLineageFanoutWiring(unittest.TestCase):
    def test_audio_uses_selected_destinations_not_video_encoder_leaders(self):
        source = (CAP / 'DualOutputEngine.kt').read_text()
        callback = source.split('override fun getAudioData(', 1)[1].split('override fun onAudioFormat(', 1)[0]
        self.assertIn('AudioDestinationFanout.deliver(inputs,', callback)
        self.assertIn('state.byId(input.id)?.state?.isTransportUp', callback)
        self.assertIn('outputs[input.id]?.sendAudio(audioBuffer, info)', callback)
        self.assertNotIn('for (pipeline in snapshot())', callback)
        pipeline = (CAP / 'OutputPipeline.kt').read_text().split('fun sendAudio(', 1)[1].split('fun sendAudioInfo(', 1)[0]
        self.assertIn('buffer.duplicate()', pipeline)
        self.assertIn('if (closed || suspended) return', pipeline)

    def test_real_capture_render_codec_and_write_sites_feed_correlation(self):
        engine = (CAP / 'DualOutputEngine.kt').read_text()
        self.assertIn('pipeline.output.offerLineage(ptsNs', engine)
        self.assertIn('pipeline.output.renderedLineage(ptsNs', engine)
        self.assertIn('output.presentedLineage(pts)', engine)
        self.assertIn('captureGeneration.incrementAndGet()', engine.split('private fun replaceCaptureSurface(', 1)[1])
        pipeline = (CAP / 'OutputPipeline.kt').read_text()
        self.assertIn('frameLineage.encoded(info.presentationTimeUs)', pipeline)
        self.assertIn('client.deliveryStats.readinessSnapshot()', pipeline)
        sender = (RTMP / 'RtmpSender.kt').read_text()
        self.assertIn('mediaPtsUs = if (avc && packetType == 1) mediaFrame?.info?.timestamp else null', sender)
        self.assertIn('mediaPtsUs = if (aac && raw) mediaFrame?.info?.timestamp else null', sender)
        self.assertIn('stats.writtenIfCurrent(generation, video, bytes, config, keyframe, mediaPtsUs)', (RTMP / 'DeliveryStats.kt').read_text())
        service = (CAP / 'RtmpBroadcastService.kt').read_text().split('private fun dualOutputStatuses()', 1)[1].split('private fun currentOutputAggregate()', 1)[0]
        self.assertIn('VideoLineageHealth.present(', service)
        self.assertIn('engine.videoLineage(slot, now)', service)
        self.assertIn('AudioDeliveryHealth.present(', service)
        self.assertIn('engine.audioRequired, engine.audioEvidence()', service)
        auto = engine.split('private fun autoObservation(', 1)[1].split('private fun sharedAutoMembers(', 1)[0]
        self.assertIn('output.lineageMatch(epoch, nowSocket)', auto)
        self.assertIn('audio.state == OutputAggregate.OutputState.LIVE', auto)

if __name__ == '__main__': unittest.main()
