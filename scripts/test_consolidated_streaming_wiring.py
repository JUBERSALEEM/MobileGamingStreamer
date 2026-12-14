"""Source integration guards; native pixel/codec execution is a separate mandatory gate."""
from pathlib import Path
import unittest
ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer'

class ConsolidatedStreamingWiring(unittest.TestCase):
    def test_shared_adaptation_rechecks_current_socket_video_for_every_output(self):
        service = (JAVA / 'capture/RtmpBroadcastService.kt').read_text()
        body = service.split('private fun sharedNetworkDestinations()', 1)[1].split('\n    /**', 1)[0]
        self.assertEqual(3, body.count('SharedOutputReadiness.constrain('))
        self.assertIn('stream?.deliveryReadinessSnapshot(0)', body)
        self.assertIn('stream?.deliveryReadinessSnapshot(1)', body)
        self.assertIn('stream?.deliveryReadinessSnapshot(slot.index + 2)', body)
        self.assertIn('snapshot?.generation, requireGeneration = true', body)

    def test_screen_fast_path_precedes_general_plan_and_keeps_complex_features(self):
        s = (JAVA/'capture/DirectSceneGlRenderer.kt').read_text()
        self.assertLess(s.index('strategy.mode == SceneRenderStrategy.Mode.DIRECT_SCREEN'), s.index('val output = savedBinding[0]'))
        for token in ('sceneengine.nativeScenePlan(scene, width, height, aspect)', 'old.scene === scene',
                      'effective.toBits() == old.aspects[index]', 'transition.outgoing', 'transition.upcoming',
                      'BackgroundMode.BLUR', 'layer.crop'):
            self.assertIn(token, s)
        self.assertIn('resolved.layers.first { it.layer === layer }.contentAspect.toBits()', s)

    def test_consumer_ack_requires_scoped_gpu_completion_and_failure_closes_before_reuse(self):
        s = (JAVA/'capture/IsolatedEncoderSurface.kt').read_text()
        self.assertIn('GpuCompletionWait.await(', s)
        self.assertIn('EGL15.eglClientWaitSync(display, sync', s)
        self.assertIn('check(waitForFence(completion))', s)
        self.assertIn('EGL15.eglDestroySync(display, completion)', s)
        self.assertIn('GPU_FINISH_FALLBACK', s)
        consumer = s.split('val frame = mailbox.take()', 1)[1]
        self.assertLess(consumer.index('awaitConsumerGpu()'), consumer.index('mailbox.complete(frame)'))
        self.assertLess(consumer.index('mailbox.close()'), consumer.index('mailbox.complete(frame)'))

    def test_consumer_rechecks_frame_after_gpu_wait_before_swap(self):
        s = (JAVA/'capture/IsolatedEncoderSurface.kt').read_text()
        consumer = s.split('val frame = mailbox.take()', 1)[1]
        wait = consumer.index('awaitConsumerGpu()')
        swap = consumer.index('eglSwapBuffers(')
        self.assertIn('mailbox.presentable(frame, System.nanoTime())', consumer[wait:swap])

    def test_preview_swap_is_off_the_render_owner_with_bounded_retirement(self):
        s = (JAVA/'capture/NativeScenePreview.kt').read_text()
        draw = s.split('fun draw(texture:', 1)[1].split('private fun closeSurface()', 1)[0]
        self.assertNotIn('eglSwapBuffers(', draw)
        self.assertIn('IsolatedEncoderSurface(', draw)
        self.assertIn('slotCount = 1', draw)
        self.assertIn('retiring.any { !it.isDone }', draw)
        self.assertIn('retiring.forEach { it.join() }', s)

    def test_actual_encoded_admission_is_governed_on_both_routes_and_reported(self):
        independent = (JAVA/'capture/DualOutputEngine.kt').read_text()
        shared = (JAVA/'scene/ReferenceSceneSource.kt').read_text()
        self.assertIn('OutputPacingActuation.applyBatch(changes)', independent)
        self.assertIn('workloadTargets.putAll(submitted)', independent)
        self.assertIn('budgets.getValue(pipeline.id), pipeline.presentation.mailbox', independent)
        self.assertIn('OutputPacingActuation.apply(', shared)
        self.assertIn('clock, plan.groups.getValue("shared")', shared)
        actuator = (JAVA/'capture/OutputPacingActuation.kt').read_text()
        self.assertIn('change.mailbox?.setPacingLimit(change.plan.commandedSlots)', actuator)
        self.assertIn('change.clock.setFps(change.plan.commandedFps)', actuator)
        self.assertIn('entry.change.clock.restore(entry.clock)', actuator)
        self.assertIn('throw Failed(restored, error)', actuator)
        for source in (independent, shared):
            self.assertIn('asi.executeWorkload(evaluation,', source)
        self.assertIn('coordinator.executeSharedForceRender(publishedCaps.sessionId',
                      (JAVA/'capture/RtmpBroadcastService.kt').read_text())
        self.assertIn('asi.evaluateWorkload(', independent)
        self.assertIn('asi.evaluateWorkload(', shared)
        self.assertIn('publishEncodedCaps', independent)
        self.assertIn('publishEncodedCaps', shared)
        service = (JAVA/'capture/RtmpBroadcastService.kt').read_text()
        self.assertIn('OS thermal emergency: broadcast stopped', service)
        self.assertIn('ThermalWorkloadMonitor.outputState.value.values', service)
        self.assertIn('encoderGroupAdmissionFpsCaps', (JAVA/'diagnostics/PipelineRecording.kt').read_text())

    def test_manual_bitrate_uses_asi_and_one_command_per_encoder_group(self):
        engine = (JAVA/'capture/DualOutputEngine.kt').read_text()
        service = (JAVA/'capture/RtmpBroadcastService.kt').read_text()
        applier = (JAVA/'capture/AsiManualBitrateActuation.kt').read_text()
        self.assertIn('AsiManualBitrateActuation.apply(now, asi, requests, clock =', engine)
        self.assertIn('asi.requestManualBitrates(', service)
        self.assertIn('asi.executeBitrate(SystemClock.elapsedRealtime(), "shared", id, clock = { SystemClock.elapsedRealtime() },', service)
        self.assertIn('display === stream && !stopping && requestedBitrateBps == requested && appliedBitrateBps == previous', service)
        self.assertIn('asi.sharedTransportClearForIncrease(', service)
        self.assertIn('asi.requestManualBitrates(', applier)
        self.assertIn('asi.executeBitrate(clock(), id, commandId, clock = clock,', applier)
        self.assertIn('validate = { validate(id, command) }', applier)
        self.assertIn('validate = { id, target ->', engine)
        manual = engine.split('fun setVideoBitrate(requestedBps: Int)', 1)[1].split('private fun bringUp(', 1)[0]
        self.assertIn('outputs[id] === owners[id]', manual)
        self.assertIn('EncoderGroupMembershipFence.current(membership[id], members(group))', manual)
        self.assertIn('owners[id]?.setVideoBitrate(target)', manual)
        self.assertNotIn('outputs[id]?.setVideoBitrate(target)', manual)
        self.assertIn('returned && completedAt >= now && completedAt - now <= 15_000', applier)
        self.assertIn('try { validate(id, target) }', applier)
        self.assertNotIn('LiveBitrateRetune.apply(', engine)
        self.assertIn('output unverified', service)
        governor = service.split('private fun tickGovernor(nowMs: Long)', 1)[1].split('\n    private fun ', 1)[0]
        self.assertIn('asi.evaluateNetwork(', governor)
        self.assertIn('abrEnabled, sharedHealth', governor)
        self.assertNotIn('if (!abrEnabled ||', governor)
        coordinator = (JAVA/'capture/AsiCoordinator.kt').read_text()
        self.assertIn('if (automatic && automaticWorkload && "shared" !in uncertainBitrateGroups && !mixedPressure)', coordinator)
        self.assertIn('bitratePolicy.update(sample, quality, fps)', coordinator)
        self.assertIn('else { bitratePolicy.resetEvidence(); SustainableAbrPolicy.Decision.Hold }', coordinator)

    def test_each_reconnected_shared_destination_rearms_a_video_bound(self):
        service = (JAVA/'capture/RtmpBroadcastService.kt').read_text()
        primary = service.split('override fun onConnectionSuccess()', 2)[2].split('override fun onConnectionFailed', 1)[0]
        self.assertIn('if (!primaryConfirmed)', primary)
        self.assertIn('handler.postDelayed(startupTimeout, STARTUP_TIMEOUT_MS)', primary)
        secondary = service.split('private fun secondaryChecker()', 1)[1].split('override fun onConnectionFailed', 1)[0]
        self.assertIn('secondaryRecoveredAwaitingVideo = true', secondary)
        self.assertIn('secondaryStartupDeadlineMs = SystemClock.elapsedRealtime() + STARTUP_TIMEOUT_MS', secondary)
        bound = service.split('private fun checkSecondaryStartupBound(', 1)[1].split('private fun ', 1)[0]
        self.assertIn('if (secondaryRecoveredAwaitingVideo)', bound)
        self.assertIn('failSecondaryOutput(', bound)
        self.assertIn('stopSecondaryStream()', bound)
        extra = (JAVA/'capture/ExtraOutputSlot.kt').read_text()
        self.assertIn('recoveredAwaitingVideo = true', extra)
        self.assertIn('startupDeadlineMs = clockMs() + STARTUP_TIMEOUT_MS', extra)
        self.assertIn('if (recoveredAwaitingVideo)', extra)

    def test_shared_capture_replaces_old_queue_without_renewing_wait_on_every_resize(self):
        s = (JAVA/'scene/ReferenceSceneSource.kt').read_text()
        resize = s.split('sizes.take()?.let', 1)[1].split('val fresh = notified', 1)[0]
        self.assertIn('if (!waitingForFresh) startedMs', resize)
        self.assertLess(resize.index('vd.setSurface(null)'), resize.index('replaceInputSurface(size.width, size.height)'))
        self.assertLess(resize.index('replaceInputSurface(size.width, size.height)'), resize.index('vd.resize('))
        self.assertLess(resize.index('vd.resize('), resize.index('vd.setSurface(checkNotNull(inputSurface))'))
        replacement = s.split('fun replaceInputSurface(', 1)[1].split('// Called only on', 1)[0]
        self.assertIn('captureConsumerFence.replace(null)', replacement)
        self.assertIn('readiness.resizing(arrivalCount)', replacement)
        self.assertIn('previous?.release()', replacement)
        self.assertIn('CaptureSizeMailbox.Requester.PROJECTION_CONTENT', s)
        self.assertIn('health.acquired(input!!.timestamp', s)

    def test_encoded_pixel_fixture_is_mandatory_not_an_optional_codec_probe(self):
        s = (ROOT/'scripts/verify_candidate_instrumentation.py').read_text()
        self.assertIn("REQUIRED.add((PREFIX + 'EncodedProjectionFreshnessTest'", s)
        fixture = (ROOT/'app/src/androidTest/java/com/jubersaleem/mobilegamingstreamer/capture/EncodedProjectionFreshnessTest.kt').read_text()
        for token in ('createVirtualDisplay(', 'texture.updateTexImage()', 'renderer.draw(', 'IsolatedEncoderSurface(',
                      'createEncoderByType(', 'createDecoderByType(', 'getOutputImage(', 'Decoded PTS not monotonic'):
            self.assertIn(token, fixture)
        self.assertNotIn('assumeTrue', fixture)

if __name__ == '__main__':
    unittest.main()
