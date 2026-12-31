#!/usr/bin/env python3
"""Regression contracts, not network/device validation."""
from pathlib import Path
import unittest
ROOT=Path(__file__).resolve().parents[1]/'app/src/main/java/com/jubersaleem/mobilegamingstreamer'
class ReservationWiring(unittest.TestCase):
    def test_selected_keys_reserved_before_provisioning(self):
        text=(ROOT/'MainActivity.kt').read_text()
        self.assertIn('excludedStreamKeys = reservedYouTubeKeys', text)
        self.assertIn('planOutputs(currentLiveSelection()).filterNot { it.isYouTube }', text)
        self.assertLess(text.index('val reservedYouTubeKeys ='),text.index('excludedStreamKeys = reservedYouTubeKeys'))
        provision=(ROOT/'direct/DirectProvisioning.kt').read_text()
        self.assertIn('it.streamKey !in excludedStreamKeys',provision)
    def test_stats_never_renews_live_confirmation_deadline(self):
        text=(ROOT/'capture/RtmpBroadcastService.kt').read_text()
        body=text.split('private fun pollDirectStatsOnce(',1)[1].split('private fun ',1)[0]
        self.assertNotIn('startDirectLiveVerification(',body)
        manual=text.split('private fun requestYouTubeRecheck()',1)[1].split('private fun ',1)[0]
        self.assertIn('directLiveVerifyWorker?.isAlive == true',manual)
        self.assertIn('readyForLiveTransition(',manual)
        self.assertIn('startDirectLiveVerification(id)',manual)
    def test_floating_control_owns_manual_recheck(self):
        text=(ROOT/'overlay/FloatingControlService.kt').read_text()
        self.assertIn('RECHECK YOUTUBE LIVE',text)
        self.assertIn('RtmpBroadcastService.requestYouTubeRecheck(this@FloatingControlService)',text)
    def test_no_synthetic_precapture_video(self):
        engine=(ROOT/'capture/DualOutputEngine.kt').read_text()
        render=engine.split('private fun renderLoop()',1)[1].split('private fun drawPipeline',1)[0]
        self.assertIn('if (!hasLatchedFrame)',render)
        # The persistent deadline replaced the old per-resize timeout call.
        # Check both runtime wiring and the unchanged deadline policy, not a dead API literal.
        self.assertIn('var freshness = CaptureFreshnessDeadline(',render)
        self.assertIn('freshness.resized(',render)
        self.assertIn('freshness.acquired()',render)
        self.assertIn('if (freshness.timedOut(',render)
        self.assertIn('callbacks.onCaptureInterrupted(mediaProjection,',render)
        self.assertIn('markCaptureSuspended(true)',render)
        deadline=(ROOT/'capture/CaptureFreshnessDeadline.kt').read_text()
        self.assertIn('if (!awaitingFrame) waitingSinceMs = nowMs',deadline)
        self.assertIn('CaptureFrameGate.timedOut(nowMs - waitingSinceMs)',deadline)
        gate=(ROOT/'capture/CaptureFrameGate.kt').read_text()
        self.assertIn('FIRST_FRAME_TIMEOUT_MS = 10_000L',gate)
        self.assertNotIn('clearPipeline(',render)
        self.assertLess(render.index('if (!hasLatchedFrame)'),render.index('drawPipeline(pipeline)'))
    def test_producer_transform_reaches_per_output_shader(self):
        engine=(ROOT/'capture/DualOutputEngine.kt').read_text()
        shader=(ROOT/'capture/OutputGlProgram.kt').read_text()
        self.assertIn('texture.getTransformMatrix(producerTextureTransform)',engine)
        self.assertIn('producerTransform = producerTextureTransform',engine)
        self.assertIn('CaptureTextureTransform.compose(',shader)

    def test_dual_status_not_overwritten_with_legacy_status(self):
        service=(ROOT/'capture/RtmpBroadcastService.kt').read_text()
        update=service.split('private fun update(message:',1)[1].split('private fun ',1)[0]
        self.assertIn('if (activeDualEngine == null &&',update)
        self.assertIn('YouTube event: $directBroadcastId',service)
        self.assertIn('receiving event/video not verified by this app',service)
    def test_dual_audio_and_video_share_session_relative_time(self):
        engine=(ROOT/'capture/DualOutputEngine.kt').read_text()
        self.assertIn('sessionEpochNs = com.pedro.common.TimeUtils.getCurrentTimeNano()',engine)
        self.assertIn('val ptsNs = clock?.presentationNs(sessionEpochNs) ?: 0L', engine)
        self.assertIn('encoder.start(sessionEpochNs / 1_000L)',engine)
        # Socket freshness uses the transport's System.nanoTime clock; every
        # output's video media PTS uses the shared RootEncoder session epoch
        # and its OWN jitter-free ideal output-clock deadline, never a
        # cross-output max that mixes heterogeneous/adapted grids.
        presentation=engine.split('// 3. Present into every due pipeline', 1)[1].split('if (drewAny) frames++', 1)[0]
        self.assertNotIn('System.nanoTime()',presentation)
        self.assertIn('val ptsNs = clock?.presentationNs(sessionEpochNs) ?: 0L', presentation)
        clock=(ROOT/'capture/OutputFrameClock.kt').read_text()
        self.assertIn('val elapsedPeriods = (periodsSinceOrigin - lastPresentedPeriods).coerceAtLeast(1L)', clock)
        self.assertIn('FramePacing.nextPresentationNs(lastPtsNs + elapsedPeriods * periodNs, lastPtsNs)', clock)
    def test_orientation_checked_against_real_encoder_not_only_profile(self):
        pipeline=(ROOT/'capture/OutputPipeline.kt').read_text()
        self.assertIn('setInteger(MediaFormat.KEY_ROTATION, 0)',pipeline)
        self.assertIn('OutputOrientationContract.mismatch(width, height, actualWidth, actualHeight, rotation)',pipeline)
        self.assertIn('onVideoFormat?.invoke(activeGeneration, actualWidth, actualHeight, geometryError)',pipeline)
        service=(ROOT/'capture/RtmpBroadcastService.kt').read_text()
        self.assertIn('dualPlan.pipelineEntries.size != dualPlan.entries.size',service)
        self.assertIn('codec output format verified',service)
        activity=(ROOT/'MainActivity.kt').read_text().split('private fun saveDestinationProfile(',1)[1].split('private fun matchSelectedOutputs(',1)[0]
        self.assertIn('broadcastActive || broadcastStarting || provisioning || pendingLive || goLiveTapPending',activity)
        self.assertIn('liveSelectedProfiles = emptyMap()',activity)
        self.assertIn('authGateTick += 1',activity)
        shell=(ROOT/'AppShell.kt').read_text()
        self.assertIn('val assignments = seeded()',shell)
        self.assertNotIn('assignments = moved',shell)
if __name__=='__main__': unittest.main()
