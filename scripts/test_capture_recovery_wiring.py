#!/usr/bin/env python3
"""Production source wiring only; not a substitute for Android projection tests."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer'

class CaptureRecoveryWiring(unittest.TestCase):
    def test_current_projection_identity_is_checked_on_all_stop_routes(self):
        service = (SRC / 'capture/RtmpBroadcastService.kt').read_text()
        self.assertIn('CaptureCallbackGuard.isCurrent(newProjection, activeProjection, stopping)', service)
        self.assertIn('CaptureCallbackGuard.isCurrent(mediaProjection, activeProjection, stopping)', service)
        self.assertIn('CaptureCallbackGuard.isCurrent(projection, activeProjection, stopping)', service)
        initial = service.split('val mediaProjection = projectionManager.getMediaProjection', 1)[1].split('recordStartupCheckpoint("ENCODER"', 1)[0]
        self.assertIn('display != null || activeDualEngine != null', initial)
        self.assertIn('if (activeDualEngine != null)', initial)
        dual = service.split('val captureCallback = object : MediaProjection.Callback()', 1)[1].split('dualLabels =', 1)[0]
        self.assertLess(dual.index('projection.registerCallback(captureCallback'), dual.index('projection.unregisterCallback(previousCaptureCallback)'))

    def test_reattach_waits_for_cleanup_and_starts_stopped_replacement(self):
        service = (SRC / 'capture/RtmpBroadcastService.kt').read_text()
        stop = service.split('private fun stopInterruptedSharedSource()', 1)[1].split('private fun interruptCapture()', 1)[0]
        self.assertIn('source.stop()', stop)
        self.assertIn('pendingSharedRelease = CaptureCleanup.combine(pendingSharedRelease, source.releaseCompletion())', stop)
        attach = service.split('private fun attachCapture(', 1)[1].split('private fun failAttach(', 1)[0]
        self.assertLess(attach.index('!priorCleanup.isDone'), attach.index('getMediaProjection(resultCode, resultData)'))
        self.assertLess(attach.index('active.changeVideoSource(newVideo)'), attach.index('activeVideoSource = newVideo'))
        self.assertLess(attach.index('activeVideoSource = newVideo'), attach.index('newVideo.start(active.getGlInterface().getSurfaceTexture())'))
        self.assertIn('check(!newVideo.isRunning())', attach)
        timeout = service.split('private val reauthTimeout', 1)[1].split('private var streamingConfirmed', 1)[0]
        self.assertIn('releaseProjection()', timeout)
        self.assertIn('stopInterruptedSharedSource()', timeout)
        fail = service.split('private fun failAttach(', 1)[1].split('private fun denyCaptureReauth()', 1)[0]
        self.assertIn('pendingSharedRelease = CaptureCleanup.combine(pendingSharedRelease, newVideo.releaseCompletion())', fail)
        self.assertIn('activeProjection = null', fail)

    def test_shared_consent_wait_and_audio_privacy_reach_production_calls(self):
        service = (SRC / 'capture/RtmpBroadcastService.kt').read_text()
        attach = service.split('private fun attachSharedCapture(', 1)[1].split('private fun failAttach(', 1)[0]
        self.assertIn('CaptureConsentWait.await(priorCleanup', attach)
        self.assertIn('sequence == sharedAttachSequence', attach)
        self.assertIn('pendingSharedRelease === priorCleanup', attach)
        self.assertIn('activeSessionToken == session', attach)
        self.assertLess(attach.index('CaptureConsentWait.await(priorCleanup'), attach.index('getMediaProjection(resultCode, resultData)'))
        audio = attach.split('AudioInputReplacement.replace(newAudio', 1)[1].split('activeAudioSource = newAudio', 1)[0]
        self.assertLess(audio.index('setAudioSourceMuted(replacement, streamMuted)'), audio.index('active.changeAudioSource(replacement)'))
        self.assertLess(audio.index('setAudioSourceMicMuted(replacement, micMuted)'), audio.index('active.changeAudioSource(replacement)'))
        self.assertIn('replacement.stop()', audio)
        self.assertIn('replacement.release()', audio)
        denied = service.split('private fun denyCaptureReauth()', 1)[1].split('private fun promoteForStart', 1)[0]
        for token in ('dualAttachSequence += 1', 'sharedAttachSequence += 1', 'if (wasRecovering)',
                      'it.suspendCapture()', 'releaseProjection()', 'stopInterruptedSharedSource()'):
            self.assertIn(token, denied)

    def test_shared_startup_bound_waits_for_fresh_capture(self):
        service = (SRC / 'capture/RtmpBroadcastService.kt').read_text()
        startup = service.split('private val startupTimeout: Runnable = Runnable', 1)[1].split('private fun maybeFallbackSilentSceneSource', 1)[0]
        self.assertIn('!CaptureSessionPolicy.isVideoFlowing(captureState.phase)', startup)
        self.assertIn('handler.postDelayed(startupTimeout, STARTUP_TIMEOUT_MS)', startup)
        self.assertLess(startup.index('!CaptureSessionPolicy.isVideoFlowing'), startup.index('recoveryDriver.isStartupBoundActive'))
        recovered = service.split('source.onFreshCaptureFrame =', 1)[1].split('return source', 1)[0]
        self.assertIn('handler.removeCallbacks(startupTimeout)', recovered)
        self.assertIn('handler.postDelayed(startupTimeout, STARTUP_TIMEOUT_MS)', recovered)

    def test_reauth_consent_is_bound_before_picker_and_fenced_at_service_delivery(self):
        service = (SRC / 'capture/RtmpBroadcastService.kt').read_text()
        activity = (SRC / 'MainActivity.kt').read_text()
        handler = service.split('private fun handleCaptureReauth(intent:', 1)[1].split('private fun handleStreamAudioMuted(', 1)[0]
        self.assertLess(handler.index('matchesLiveAttempt(intent)'), handler.index('attachCapture('))
        self.assertIn('if (matchesLiveAttempt(intent)) denyCaptureReauth()', handler)
        self.assertIn('pendingReauthAttempt = attempt', activity)
        self.assertIn('requestCaptureReauthForAttempt(this, result.resultCode, data, attempt)', activity)
        self.assertIn('notifyCaptureReauthDeniedForAttempt(this, attempt)', activity)
        self.assertIn('capture_reauth_attempt_ui', activity)
        self.assertIn('capture_reauth_deferred_ui', activity)
        self.assertIn('ProjectionPickerFence.accepts(ticket, currentPickerTicket())', activity)
        self.assertIn('launchedPicker = ticket', activity)
        self.assertIn('projection_picker_attempt_ui', activity)
        self.assertIn('launchedAudioPermission = checkNotNull(currentPickerTicket())', activity)
        self.assertIn('audio_permission_attempt_ui', activity)
        for name in ('requestCaptureReauthForAttempt', 'notifyCaptureReauthDeniedForAttempt'):
            body = service.split('fun ' + name + '(', 1)[1].split('\n        }', 1)[0]
            self.assertIn('StartupPipeline.EXTRA_ATTEMPT, attempt', body)

    def test_terminal_paths_preserve_all_capture_cleanup_barriers(self):
        service = (SRC / 'capture/RtmpBroadcastService.kt').read_text()
        self.assertIn('CaptureCleanup.combine(pendingSharedRelease, sourceToRelease?.releaseCompletion())', service)
        self.assertIn('CaptureCleanup.combine(pendingSharedRelease, disconnectedSource?.releaseCompletion())', service)
        self.assertIn('CaptureCleanup.combine(pendingSharedRelease, destroyedSource?.releaseCompletion())', service)
        self.assertIn('CaptureCleanup.combine(pendingDualRelease, engine.releaseAsync())', service)
        self.assertNotIn('pendingSharedRelease = sourceToRelease?.releaseCompletion()', service)

    def test_recovery_uses_current_source_producer_frame_not_encoder_tick(self):
        service = (SRC / 'capture/RtmpBroadcastService.kt').read_text()
        self.assertEqual(2, service.count('CaptureSessionPolicy.onFramesResumed(captureState)'))
        dual = service.split('override fun onCaptureFrame(projection: Any)', 1)[1].split('override fun onVideoFormat(', 1)[0]
        self.assertIn('activeProjection !== projection', dual)
        self.assertIn('CaptureSessionPolicy.onFramesResumed(captureState)', dual)
        build = service.split('private fun buildVideoSource(', 1)[1].split('private fun interruptCapture()', 1)[0]
        self.assertIn('source.onFreshCaptureFrame =', build)
        self.assertIn('CaptureCallbackGuard.isCurrent(source, activeVideoSource, stopping)', build)
        self.assertIn('CaptureCallbackGuard.isCurrent(projection, activeProjection, stopping)', build)
        self.assertIn('encoder and delivery unverified', build)
        source = (SRC / 'scene/ReferenceSceneSource.kt').read_text()
        acquired = source.split('input!!.updateTexImage()', 1)[1].split('Probe.record(Probe.Stage.CAPTURE_ACQUIRE', 1)[0]
        self.assertIn('health.acquired(', acquired)
        self.assertIn('onFreshCaptureFrame?.invoke()', acquired)
        self.assertIn('if (!reportedFirstFrame)', acquired)

    def test_recovery_qualification_uses_active_codec_and_mediaformat_interval(self):
        engine = (SRC / 'capture/DualOutputEngine.kt').read_text()
        recovery = engine.split('val liveOutput = outputs[leaderId]', 1)[1].split('if (decision == null', 1)[0]
        self.assertIn('currentEncoderName()', recovery)
        self.assertIn('iframeSeconds = liveOutput?.iframeSeconds', recovery)

        qualification = (SRC / 'capture/DeviceCapabilityQualification.kt').read_text()
        self.assertIn('candidateProfile.effectiveVideoBitrateKbps() * 1_000', qualification)
        self.assertIn('EncoderConfig.iframeOrDefault(iframeSeconds)', qualification)
        self.assertIn('scopedEvidence, w, h, fps, encoderName', qualification)

        monitor = (SRC / 'capture/EncoderHealthMonitor.kt').read_text()
        self.assertIn('encoderName, iframeSeconds', monitor)

    def test_capture_health_is_projected_after_transport_without_changing_retry_owners(self):
        service = (SRC / 'capture/RtmpBroadcastService.kt').read_text()
        for method, end in [('extraOutputStatuses', 'primaryOutputStatus'),
                            ('primaryOutputStatus', 'secondaryOutputStatus'),
                            ('secondaryOutputStatus', 'Fail the PRIMARY')]:
            body = service.split('private fun ' + method, 1)[1].split(end, 1)[0]
            self.assertIn('sharedOutputStatus(', body)
        helper = service.split('private fun sharedOutputStatus(', 1)[1].split('private fun extraOutputStatuses', 1)[0]
        self.assertIn('SessionMediaAssessment.shared(base, captureState.phase, acceptedDelivery', helper)
        dual = service.split('private fun dualOutputStatuses', 1)[1].split('currentOutputAggregate', 1)[0]
        self.assertIn('SessionMediaAssessment.direct(base, captureState.phase', dual)
        assessment = (SRC / 'capture/SessionMediaAssessment.kt').read_text()
        self.assertEqual(2, assessment.count('DeliveryHealth.present(base, stats, socketMs)'))
        self.assertIn('SharedMediaEvidence.present(transport, currentVideo, currentLineage)', assessment)
        self.assertEqual(2, assessment.count('AudioDeliveryHealth.present(video, audioRequired'))
        self.assertEqual(2, assessment.count('CaptureOutputHealth.present(audio, phase)'))
        publish = service.split('private fun publishState(', 1)[1].split('private fun notification(', 1)[0]
        self.assertIn('CaptureOutputHealth.message(captureState.phase, aggregate.alive, safeMessage)', publish)
        self.assertIn('captureInterrupted -> "PARTIAL"', publish)
        self.assertIn('currentActive = active', publish)
        self.assertIn('active && !aggregate.live -> "PARTIAL"', publish)
        self.assertIn('outputMediaDegraded || (active && !aggregate.live) -> StreamHealth.UNKNOWN', publish)
        self.assertIn('OutputAggregate.combineAll(projectedOutputs.first(), projectedOutputs.drop(1))', publish)
        compact = service.split('private fun extrasCompactLine()', 1)[1].split('private fun ', 1)[0]
        self.assertIn('extraOutputStatuses()', compact)
        self.assertIn('OutputAggregate.describe(it)', compact)
        self.assertNotIn('slot.compact()', compact)

if __name__ == '__main__': unittest.main()
