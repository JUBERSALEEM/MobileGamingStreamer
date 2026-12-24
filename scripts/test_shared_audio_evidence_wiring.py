#!/usr/bin/env python3
"""Shared service lifecycle wiring checks; not Android runtime verification."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]
CAP = ROOT / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture'
SERVICE = (CAP / 'RtmpBroadcastService.kt').read_text()
SCENE = (CAP.parent / 'scene/ReferenceSceneSource.kt').read_text()

def body(start, end):
    return SERVICE.split(start, 1)[1].split(end, 1)[0]

class SharedAudioWiring(unittest.TestCase):
    def test_shared_per_destination_health_uses_same_socket_snapshot(self):
        helper = body('private fun sharedOutputStatus(', 'private fun extraOutputStatuses(')
        self.assertIn('val stream = display', helper)
        self.assertIn('val delivery = stream?.deliverySnapshot(slot)', helper)
        self.assertIn('stream?.codecSocketMatch(slot, delivery, socketNow)', helper)
        self.assertIn('SessionMediaAssessment.shared(base, captureState.phase, acceptedDelivery', helper)
        self.assertIn('stream?.audioSocketMatch(slot, delivery, socketNow)', helper)
        self.assertIn('display === stream && !stopping', helper)
        self.assertIn('true, sharedAudioEvidence.snapshot()', helper)
        self.assertIn('if (current) audioMatch else null', helper)
        assessment = (CAP / 'SessionMediaAssessment.kt').read_text()
        self.assertIn('SharedMediaEvidence.present(transport, currentVideo, currentLineage)', assessment)
        self.assertIn('AudioDeliveryHealth.present(video, audioRequired, audioEvidence, stats', assessment)
        self.assertIn('CaptureOutputHealth.present(audio, phase)', assessment)


    def test_codec_output_audio_socket_link_wired_before_fanout_and_retired(self):
        stream = (CAP / 'MultiRtmpStream.kt').read_text()
        callback = stream.split('override fun getAudioDataImp(', 1)[1].split('override fun onVideoInfoImp(', 1)[0]
        self.assertIn('info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0', callback)
        self.assertLess(callback.index('audioSocketLineage.encoded('), callback.index('primaryClient.sendAudio('))
        self.assertIn('audioSocketLineage.retire()', stream.split('override fun stopStreamImp()', 1)[1].split('override fun ', 1)[0])
        match = stream.split('internal fun audioSocketMatch(', 1)[1].split('fun getSecondaryStreamClient()', 1)[0]
        self.assertIn('it.generation == snapshot.generation', match)
        self.assertIn('it.lastAudioMediaPtsUs == snapshot.lastAudioMediaPtsUs', match)
        self.assertIn('audioSocketLineage.match(slot, snapshot, nowSocketMs)', match)
        self.assertIn('match.takeIf { current() }', match)
        dual = (CAP / 'DualOutputEngine.kt').read_text()
        callback = dual.split('override fun getAudioData(', 1)[1].split('override fun onAudioFormat(', 1)[0]
        self.assertLess(callback.index('audioSocketLineage.encoded('), callback.index('AudioDestinationFanout.deliver('))
        self.assertIn('audioLineage(slot, media, nowSocket)', dual)
        self.assertIn('engine.audioLineage(slot, observation, now)', SERVICE)
        pipeline = (CAP / 'OutputPipeline.kt').read_text().split('internal fun audioLineageMatch(', 1)[1].split('internal fun encodedOutputSnapshot', 1)[0]
        self.assertIn('observation.owner !== this', pipeline)
        self.assertIn('generation != observation.transportGeneration', pipeline)
        self.assertIn('latest.lastAudioMediaPtsUs == expected.lastAudioMediaPtsUs', pipeline)
        self.assertIn('match.takeIf { current() }', pipeline)

    def test_audio_evidence_is_bound_and_invalidated_on_lifecycle_changes(self):
        bind = body('private fun bindSharedAudioEvidence(', 'private fun sharedOutputStatus(')
        self.assertLess(bind.index('sharedAudioEvidence.invalidate()'), bind.index('stream.resetAudioProgressObservation()'))
        self.assertLess(bind.index('stream.resetAudioProgressObservation()'), bind.index('sharedAudioEvidence.bind(video, audio)'))
        self.assertIn('bindSharedAudioEvidence(stream, videoSource, audioSource)', SERVICE)
        interrupted = body('private fun stopInterruptedSharedSource()', 'private fun interruptCapture()')
        self.assertIn('sharedAudioEvidence.invalidate()', interrupted)
        restore = body('private fun restoreSharedAudio(', 'private fun ')
        self.assertLess(restore.index('sharedAudioEvidence.invalidate()'), restore.index('AudioInputReplacement.replace('))
        self.assertLess(restore.index('activeAudioSource = newAudio'), restore.index('bindSharedAudioEvidence(active, activeVideoSource, newAudio)'))
        self.assertIn('if (activeAudioMode == AUDIO_MODE_MIC) bindSharedAudioEvidence(active, newVideo, activeAudioSource)', SERVICE)
        self.assertIn('sharedAudioEvidence.invalidate()', body('private fun failAttach(', 'private fun denyCaptureReauth()'))
        self.assertIn('sharedAudioEvidence.invalidate()', body('private fun stopBroadcast(', 'private fun '))
        self.assertIn('sharedAudioEvidence.invalidate()', SERVICE.split('override fun onDestroy()', 1)[1])
        self.assertGreaterEqual(SERVICE.count('sharedAudioEvidence.invalidate()'), 7)

    def test_both_paths_require_post_binding_aac_socket_evidence(self):
        evidence = (CAP / 'SharedAudioEvidence.kt').read_text()
        health = (CAP / 'AudioDeliveryHealth.kt').read_text()
        dual = (CAP / 'DualOutputEngine.kt').read_text()
        self.assertIn('android.os.SystemClock.elapsedRealtime()', evidence)
        self.assertIn('start.boundAtSocketMs', evidence)
        self.assertIn('codecMatch.encodedAtMs <= evidence.sourceBoundAtSocketMs', health)
        self.assertIn('sharedAudioEvidence.bind(video, audio)', SERVICE)
        self.assertIn('audioEvidenceFence.bind(this, source)', dual)
        self.assertIn('SessionMediaAssessment.direct(', dual)
        self.assertIn('SessionMediaAssessment.shared(base, captureState.phase, acceptedDelivery', SERVICE)
        self.assertIn('AudioDeliveryHealth.present(video, audioRequired, audioEvidence, stats', (CAP / 'SessionMediaAssessment.kt').read_text())

    def test_render_asi_and_service_use_fenced_observations(self):
        self.assertEqual(2, SERVICE.count('audioEvidence = { now -> sharedAudioEvidence.sample(this, now,'))
        self.assertIn('val audio = audioEvidence?.invoke(budgetAt)', SCENE)
        self.assertIn('val captureAudio = audio?.capture', SCENE)
        self.assertIn('audio?.encoded', SCENE)
        self.assertNotIn('audioCaptureProgress?.invoke', SCENE)

if __name__ == '__main__': unittest.main()
