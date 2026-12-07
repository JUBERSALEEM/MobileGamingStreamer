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
        self.assertIn('SharedMediaEvidence.present(DeliveryHealth.present(base, delivery, socketNow), localMatch)', helper)
        self.assertIn('AudioDeliveryHealth.present(video, true, sharedAudioEvidence.snapshot(), delivery,', helper)
        self.assertIn('CaptureOutputHealth.present(audio, captureState.phase)', helper)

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

    def test_render_asi_and_service_use_fenced_observations(self):
        self.assertEqual(2, SERVICE.count('audioEvidence = { now -> sharedAudioEvidence.sample(this, now,'))
        self.assertIn('val audio = audioEvidence?.invoke(budgetAt)', SCENE)
        self.assertIn('val captureAudio = audio?.capture', SCENE)
        self.assertIn('audio?.encoded', SCENE)
        self.assertNotIn('audioCaptureProgress?.invoke', SCENE)

if __name__ == '__main__': unittest.main()
