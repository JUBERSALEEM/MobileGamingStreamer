#!/usr/bin/env python3
"""Source wiring guard; does not compile or execute Android service code."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]
SERVICE = (ROOT / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/RtmpBroadcastService.kt').read_text()

class SharedMediaWiring(unittest.TestCase):
    def function(self, name, next_name):
        return SERVICE.split('private fun ' + name, 1)[1].split('private fun ' + next_name, 1)[0]

    def test_each_shared_output_reports_missing_lineage(self):
        helper = self.function('sharedOutputStatus(', 'sharedOutputAssessment(')
        self.assertIn('SessionMediaAssessment.shared(base, captureState.phase, acceptedDelivery', helper)
        self.assertIn('true, sharedAudioEvidence.snapshot()', helper)
        self.assertIn('stream?.videoLineageMatch(slot, delivery, socketNow)', helper)
        assessment = (ROOT / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/SessionMediaAssessment.kt').read_text()
        self.assertIn('DeliveryHealth.present(base, stats, socketMs)', assessment)
        self.assertIn('SharedMediaEvidence.present(transport, currentVideo, currentLineage)', assessment)
        self.assertIn('AudioDeliveryHealth.present(video, audioRequired, audioEvidence, stats', assessment)
        for name, end, slot in [('extraOutputStatuses()', 'shortReason(', 'it.index + 2'),
                                ('primaryOutputStatus()', 'secondaryOutputStatus()', '), 0)'),
                                ('secondaryOutputStatus()', 'failPrimaryOutput(', '), 1)')]:
            body = self.function(name, end)
            self.assertIn('sharedOutputStatus(', body)
            self.assertIn(slot, body)

    def test_codec_callback_and_each_current_socket_feed_the_local_match(self):
        stream = (ROOT / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/MultiRtmpStream.kt').read_text()
        callback = stream.split('override fun getVideoDataImp(', 1)[1]
        self.assertIn('info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0', callback)
        self.assertLess(callback.index('codecSocketLineage.encoded(info.presentationTimeUs'), callback.index('primaryClient.sendVideo('))
        stop_body = stream.split('override fun stopStreamImp()', 1)[1].split('override fun ', 1)[0]
        self.assertIn('sharedVideoLineage.retire()', stop_body)
        self.assertIn('codecSocketLineage.retire()', stop_body)
        match = stream.split('internal fun codecSocketMatch(', 1)[1].split('internal fun videoLineageMatch(', 1)[0]
        self.assertIn('it.generation == snapshot.generation', match)
        self.assertIn('it.lastVideoMediaPtsUs == snapshot.lastVideoMediaPtsUs', match)
        self.assertIn('codecSocketLineage.match(slot, snapshot, nowSocketMs)', match)
        self.assertIn('return match.takeIf { current() }', match)
        v_match = stream.split('internal fun videoLineageMatch(', 1)[1].split('/** AAC codec callback', 1)[0]
        self.assertIn('sharedVideoLineage.match(slot, "slot-$slot", snapshot, nowSocketMs)', v_match)
        self.assertIn('return match.takeIf { current() }', v_match)
        helper = self.function('sharedOutputStatus(', 'sharedOutputAssessment(')
        self.assertIn('stream?.codecSocketMatch(slot, delivery, socketNow)', helper)
        self.assertIn('stream?.videoLineageMatch(slot, delivery, socketNow)', helper)
        self.assertIn('if (current) localMatch else null, true', helper)

    def test_rootencoder_gl_and_codec_boundaries_feed_shared_video_lineage(self):
        gl = (ROOT / 'rootencoder-library/src/main/java/com/pedro/library/view/GlStreamInterface.kt').read_text()
        self.assertIn('frameLineageObserver?.onGlFrameOffered(glGen, surfGen, sourcePtsNs, timestamp, forced)', gl)
        self.assertIn('frameLineageObserver?.onGlFramePresented(glGen, surfGen, timestamp)', gl)
        self.assertIn('frameLineageObserver?.onGlFrameCancelled(glGen, surfGen, timestamp)', gl)
        self.assertIn('frameLineageObserver?.onGlFrameMuted(glGen, surfGen, timestamp)', gl)
        self.assertIn('frameLineageObserver?.onGlFrameDropped(glGen, surfGen, sourcePtsNs, timestamp)', gl)
        encoder = (ROOT / 'rootencoder-encoder/src/main/java/com/pedro/encoder/video/VideoEncoder.java').read_text()
        self.assertIn('long rawInputPtsUs = bufferInfo.presentationTimeUs;', encoder)
        self.assertIn('observer.onCodecFrameEncoded(gen, rawInputPtsUs, bufferInfo.presentationTimeUs, bufferInfo.flags, bufferInfo.size);', encoder)
        self.assertIn('observer.onCodecFrameRejected(gen, rawInputPtsUs, bufferInfo.presentationTimeUs);', encoder)
        self.assertIn('observer.onCodecFrameUnlinked(gen, bufferInfo.presentationTimeUs);', encoder)

    def test_automatic_and_manual_increases_are_constrained_at_execution(self):
        self.assertEqual(3, SERVICE.count('SharedMediaEvidence.constrainIncrease('))
        governor = self.function('tickGovernor(', 'updateScene(')
        self.assertIn('if (command < previous) latest.allFreshQueuePressure', governor)
        self.assertIn('else latest.healthy', governor)
        self.assertIn('SharedMediaEvidence.constrainIncrease', governor)
        self.assertIn('sharedDestinationsMediaReady(stream, activeVideoSource', governor)
        self.assertIn('asi.sharedTransportClearForIncrease(checkedAt,\n                                    SharedMediaEvidence.constrainIncrease', SERVICE)

    def test_shared_render_owner_blocks_unverified_pacing_recovery(self):
        source = (ROOT / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/scene/ReferenceSceneSource.kt').read_text()
        self.assertIn('SharedMediaEvidence.recoveryClear(', source)
        self.assertIn('destinationMediaReady?.invoke(', source)
        self.assertIn('recoveryEvidenceClear = measured.recoveryClear', source)
        self.assertIn('videoLineage?.offerSceneFrame(', source)
        self.assertIn('videoLineage?.onScenePresented(', source)

if __name__ == '__main__':
    unittest.main()
