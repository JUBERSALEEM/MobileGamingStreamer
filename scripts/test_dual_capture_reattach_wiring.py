#!/usr/bin/env python3
"""Structural integration checks, not Android runtime or receiver validation."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1] / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture'
ENGINE = (ROOT / 'DualOutputEngine.kt').read_text()
SERVICE = (ROOT / 'RtmpBroadcastService.kt').read_text()
SCOPED = (ROOT / 'SessionLifecycle.kt').read_text()

class DualCaptureReattach(unittest.TestCase):
    def test_old_capture_termination_does_not_release_destinations(self):
        interrupt = SERVICE.split('private fun interruptCaptureFrom(', 1)[1].split('private fun attachDualCapture(', 1)[0]
        self.assertIn('it.suspendCapture()', interrupt)
        self.assertNotIn('releaseDualEngine()', interrupt)
        self.assertNotIn('stopBroadcast(', interrupt)
        detach = ENGINE.split('fun suspendCapture()', 1)[1].split('fun attachCapture(', 1)[0]
        self.assertIn('virtualDisplay?.release()', detach)
        for forbidden in ('stopAudio()', 'output.release()', 'releaseAsync()', 'stopPipeline('):
            self.assertNotIn(forbidden, detach)
    def test_fresh_consent_and_identity_fences_reach_real_owner(self):
        attach = SERVICE.split('private fun attachDualCapture(', 1)[1].split('private fun restoreDualAudio(', 1)[0]
        self.assertIn('getMediaProjection(resultCode, resultData)', attach)
        self.assertIn('CaptureConsentWait.await(detach', attach)
        self.assertIn('sequence != dualAttachSequence', attach)
        self.assertIn('pendingDualDetach === detach', attach)
        self.assertIn('engine.attachCapture(projection)', attach)
        self.assertIn('activeProjection !== projection', attach)
        body = ENGINE.split('fun attachCapture(projection:', 1)[1].split('private fun renderLoop()', 1)[0]
        self.assertIn('replaceCaptureSurface(sourceWidth, sourceHeight)', body)
        self.assertIn('registerResizeCallback(projection)', body)
        self.assertIn('createVirtualDisplay()', body)
        self.assertNotIn('beginSession(', body)
        self.assertIn('captureConsumerFence.accepts(texture)', ENGINE)
        self.assertIn('mediaProjection !== projection', ENGINE)
        self.assertIn('captureCommands.close()', ENGINE)
        self.assertIn('target.onCaptureFrame(projection)', SCOPED)
        self.assertIn('target.onCaptureInterrupted(projection, reason)', SCOPED)
    def test_audio_input_replacement_keeps_aac_encoder(self):
        audio = ENGINE.split('fun replaceAudioSource(', 1)[1].split('/** Late-joining transport', 1)[0]
        self.assertIn('mediaProjection !== projection', audio)
        self.assertIn('audioSource = null', audio)
        self.assertIn('replacement.start(microphoneCallback(replacement, inputToken))', audio)
        self.assertLess(audio.index('pcmIngress.invalidate()'), audio.index('previous?.stop()'))
        self.assertLess(audio.index('pcmIngress.bind(replacement'), audio.index('replacement.start('))
        self.assertNotIn('audioEncoder?.stop()', audio)
        self.assertNotIn('AudioEncoder(', audio)
        self.assertIn('pcmIngress.submit(source, token, frame)', ENGINE)
        self.assertIn('val inputToken = pcmIngress.bind(source, encoder)', ENGINE)
        stop_audio = ENGINE.split('private fun stopAudio()', 1)[1].split('/** Current producer', 1)[0]
        self.assertLess(stop_audio.index('pcmIngress.invalidate()'), stop_audio.index('audioSource?.stop()'))
        self.assertIn('engine.replaceAudioSource(replacement, projection)', SERVICE)
        restore = SERVICE.split('private fun restoreDualAudio(', 1)[1].split('private fun attachCapture(', 1)[0]
        self.assertLess(restore.index('setAudioSourceMuted(replacement, streamMuted)'), restore.index('engine.replaceAudioSource(replacement, projection)'))
        self.assertIn('pendingDualAudioSource = replacement', restore)
        self.assertIn('activeDualEngine?.currentAudioInput()', SERVICE)
        self.assertIn('it !== activeAudioSource && it !== pending', SERVICE)
    def test_capture_unavailable_cannot_exhaust_connected_media_watchdog(self):
        timer = ENGINE.split('private fun attemptTimedOut(', 1)[1].split('private fun scheduleLocked(', 1)[0]
        self.assertIn('CaptureMediaDeadline.deferMs(', timer)
        self.assertIn('scheduleLocked(id, defer)', timer)
        self.assertIn('onlyIfNoMedia = true', timer)
        self.assertIn('progressWatchdogs.clear()', ENGINE)

if __name__ == '__main__': unittest.main()
