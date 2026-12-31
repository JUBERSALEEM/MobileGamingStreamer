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
        self.assertIn('output.presentedLineage(pts, newEncoderGeneration)', engine)
        self.assertIn('output.presentedLineage(pts, restoreEncoderGeneration)', engine)
        self.assertIn('output.presentedLineage(pts, presenterEncoderGeneration)', engine)
        self.assertIn('captureGeneration.incrementAndGet()', engine.split('private fun replaceCaptureSurface(', 1)[1])
        acquired = engine.split('if (frameHealth.acquired(', 1)[1].split('} else {', 1)[0]
        self.assertIn('acceptedCaptureAtSocketMs = android.os.SystemClock.elapsedRealtime()', acquired)
        offered = engine.split('pipeline.output.offerLineage(ptsNs', 1)[1].split('pipeline.presentation.submit', 1)[0]
        self.assertIn('if (captureProvenanceKnown) acceptedCaptureAtSocketMs else -1', offered)
        pipeline = (CAP / 'OutputPipeline.kt').read_text()
        self.assertIn('lineage().offer(ptsNs, captureGeneration, captureSequence, producerTimestampNs, captureAcquiredAtMs)', pipeline)
        self.assertIn('frameLineage.encoded(info.presentationTimeUs, activeGeneration)', pipeline)
        self.assertIn('client.deliveryStats.readinessSnapshot()', pipeline)
        lineage_read = pipeline.split('internal fun lineageMatch(', 1)[1].split('internal fun encodedOutputSnapshot', 1)[0]
        self.assertIn('latest.generation == stats.generation', lineage_read)
        self.assertIn('latest.event == stats.event && latest.failure == null', lineage_read)
        self.assertIn('latest.lastVideoMediaPtsUs == stats.lastVideoMediaPtsUs', lineage_read)
        sender = (RTMP / 'RtmpSender.kt').read_text()
        self.assertIn('mediaPtsUs = if (avc && packetType == 1) mediaFrame?.info?.timestamp else null', sender)
        self.assertIn('mediaPtsUs = if (aac && raw) mediaFrame?.info?.timestamp else null', sender)
        self.assertIn('stats.writtenIfCurrent(generation, video, bytes, config, keyframe, mediaPtsUs)', (RTMP / 'DeliveryStats.kt').read_text())
        service = (CAP / 'RtmpBroadcastService.kt').read_text().split('private fun dualOutputStatuses()', 1)[1].split('private fun currentOutputAggregate()', 1)[0]
        self.assertIn('SessionMediaAssessment.direct(', service)
        assessment = (CAP / 'SessionMediaAssessment.kt').read_text()
        self.assertIn('VideoLineageHealth.present(transport, currentVideo)', assessment)
        self.assertIn('engine.deliveryWithLineage(slot, now)', service)
        self.assertIn('delivery, observation?.second, engine.audioRequired, engine.audioEvidence()', service)
        paired = pipeline.split('internal fun deliveryWithLineage(', 1)[1].split('internal fun encodedOutputSnapshot', 1)[0]
        self.assertIn('TransportSnapshotFence.captureCorrelated(', paired)
        self.assertIn('if (includeRates) it.deliveryStats.snapshot() else it.deliveryStats.readinessSnapshot()', paired)
        self.assertIn('lineage().match(captureGeneration, stats, nowMs', paired)
        self.assertIn('activeClient !== client', paired)
        self.assertIn('latest.lastVideoMediaPtsUs != stats.lastVideoMediaPtsUs', paired)
        self.assertIn('CorrelationCheck.MEDIA_CHANGED', paired)
        self.assertIn('CorrelationCheck.INVALID', paired)
        self.assertIn('com.pedro.rtmp.rtmp.DeliveryStats.Snapshot?', pipeline)
        self.assertNotIn('DiveryStats', pipeline)
        self.assertIn('AudioDeliveryHealth.present(video, audioRequired, audioEvidence, stats', assessment)
        self.assertIn('engine.audioRequired, engine.audioEvidence()', service)
        auto = engine.split('private fun autoObservation(', 1)[1].split('private fun sharedAutoMembers(', 1)[0]
        self.assertIn('output.deliveryWithLineage(epoch, nowSocket, includeRates = false)', auto)
        self.assertIn('observation.generation == match.transportGeneration', auto)
        self.assertIn('output.currentGeneration() == match.transportGeneration', auto)
        self.assertIn('latest.generation == match.senderGeneration', auto)
        self.assertIn('latest.failure == null', auto)
        self.assertIn('currentVideo?.captureSequence != null', assessment)
        self.assertIn('audioRequired, audioEvidence(), audioMatch, slot', auto)
        self.assertIn('observation.copy(live = false)', auto)
        self.assertIn('assessment.directMediaReady', auto)
        self.assertIn('audioLeg.state == OutputAggregate.OutputState.LIVE', assessment)
        health = (CAP / 'VideoLineageHealth.kt').read_text()
        self.assertIn('match?.captureSequence != null', health)

if __name__ == '__main__': unittest.main()
