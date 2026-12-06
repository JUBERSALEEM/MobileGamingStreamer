#!/usr/bin/env python3
"""Structural cross-path checks supplement (not replace) Android integration tests."""
import pathlib
import unittest

root = pathlib.Path(__file__).resolve().parents[1] / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer'
def read(path):
    return (root / path).read_text()

class ProductWiring(unittest.TestCase):
    def test_network_decision_gets_fresh_per_destination_queue_evidence(self):
        service = read('capture/RtmpBroadcastService.kt')
        self.assertIn('healthMonitor.lastSampleAtMs, healthMonitor.queuePressure', service)
        self.assertIn('secondaryHealthMonitor.lastSampleAtMs, secondaryHealthMonitor.queuePressure', service)
        self.assertIn('sharedHealth.freshQueuePressure', service)
        self.assertIn('sharedHealth.pressuredWriteBps else sharedHealth.slowestWriteBps', service)
        self.assertIn('sharedHealth.pressuredSlot else sharedHealth.slowestSlot', service)
        self.assertIn('health.lastSampleAtMs, health.queuePressure, health.socketWriteBps', read('capture/ExtraOutputSlot.kt'))
        self.assertIn('sample.queuePressure && measuredBps < applied * marginDown', read('capture/SustainableAbrPolicy.kt'))

    def test_runtime_workload_tracks_real_render_handoffs_and_gates_recovery(self):
        engine = read('capture/DualOutputEngine.kt')
        asi = read('capture/AsiCoordinator.kt')
        self.assertIn('workloadOffers[pipeline.id] =', engine)
        self.assertIn('if (pipeline.presentation.submit(ptsNs)', engine)
        self.assertIn('workloadSubmissions[pipeline.id] =', engine)
        self.assertIn('snapshot.frames, pipeline.presentation.presentedFrames()', engine)
        worker = read('capture/IsolatedEncoderSurface.kt')
        self.assertGreater(worker.index('presented.incrementAndGet()'), worker.index('check(EGL14.eglSwapBuffers(display, window))'))
        self.assertIn('recoveryEvidenceClear = measured.recoveryClear', engine)
        self.assertIn('count > previous || measured.pressured', engine)
        self.assertIn('!input.recoveryEvidenceClear', asi)
        self.assertIn('!it.backpressured && it.recoveryEvidenceClear', asi)
        self.assertIn('workloadDetails.getValue(id)', engine)

    def test_shared_scene_receives_its_stream_counter_for_start_and_reattach(self):
        service = read('capture/RtmpBroadcastService.kt')
        source = read('scene/ReferenceSceneSource.kt')
        stream = read('capture/MultiRtmpStream.kt')
        self.assertIn('encodedFrameCount = { stream.encodedFrameCount() }', service)
        self.assertIn('encodedFrameCount = { active.encodedFrameCount() }', service)
        self.assertIn('encoderOutputCounter.snapshot().frames', stream)
        self.assertIn('offeredFrames++', source)
        self.assertIn('submittedFrames++', source)
        self.assertIn('recoveryEvidenceClear = measured.recoveryClear', source)
        self.assertIn('captureOk == true && encoded != null, directToCodec = false', source)
        self.assertIn('measured.detail', source)

    def test_shared_live_requires_per_generation_avc_writes_not_audio_bitrate(self):
        service = read('capture/RtmpBroadcastService.kt')
        extra = read('capture/ExtraOutputSlot.kt')
        router = read('capture/StreamCallbackRouter.kt')
        ready = service.split('private fun confirmSharedVideoWrites(', 1)[1].split('private fun confirmSecondaryOutput(', 1)[0]
        self.assertIn('deliveryReadinessSnapshot(0)', ready)
        self.assertIn('deliveryReadinessSnapshot(1)', ready)
        self.assertIn('deliveryReadinessSnapshot(slot.index + 2)', ready)
        self.assertIn('callbackRouter.onVideoConfirmed(', ready)
        self.assertIn('slot.onVideoEvidence(', ready)
        callback = service.split('override fun onNewBitrate(bitrate: Long)', 2)[2].split('val (screenWidth', 1)[0]
        self.assertNotIn('primaryConfirmed = true', callback)
        self.assertNotIn('confirmOutput("bitrate tick")', extra)
        self.assertNotIn('confirmOutput("socket bytes advancing")', extra)
        self.assertNotIn('driver.onVideoProgress()', router.split('fun onNewBitrate(', 1)[1].split('fun onVideoConfirmed(', 1)[0])
        self.assertIn('val token = secondarySessionToken', service.split('private fun secondaryChecker()', 1)[1].split('Secondary recovery effects', 1)[0])
        update = service.split('private fun update(message:', 1)[1].split('private fun publishState(', 1)[0]
        self.assertNotIn('captureInterrupted && primarySettled', update)

    def test_live_console_and_startup_use_shared_sculpted_bays(self):
        page = read('StreamControlCentre.kt')
        startup = read('StartupPipelineDialog.kt')
        material = read('ClayStudioMaterial.kt')
        self.assertIn('StreamConsoleModel.readouts(', page)
        self.assertIn('sessionPresent && qualityUi.encoderOk', page)
        self.assertIn('receiver playback not verified', page)
        self.assertIn('ClayInstrumentBay {', page)
        self.assertIn('ClayInstrumentBay {', startup)
        self.assertIn('Configuration · not yet applied', startup)
        self.assertIn('darkClayPerimeter(shape, ClayEngineSpec.darkExtrusionDp', material)
        self.assertIn('clipPath(boundary)', material)

    def test_rtmp_write_and_callback_evidence_uses_originating_generation(self):
        transport = pathlib.Path(__file__).resolve().parents[1] / 'rtmp-transport/src/main/java/com/pedro/rtmp/rtmp'
        client = (transport / 'RtmpClient.kt').read_text()
        sender = (transport / 'RtmpSender.kt').read_text()
        stats = (transport / 'DeliveryStats.kt').read_text()
        self.assertIn('val generation = deliveryStats.generation()', client)
        self.assertIn('handleMessages(generation)', client)
        self.assertIn('onCurrentMainThread(generation)', client)
        self.assertIn('eventIfCurrent(generation, DeliveryStats.Event.PUBLISH_ACCEPTED)', client)
        self.assertIn('shouldFailOnRead, deliveryStats, generation)', client)
        self.assertIn('generation = generation)', sender)
        self.assertIn('if (!stats.isCurrent(generation)) throw', stats)
        self.assertIn('stats.writtenIfCurrent(generation', stats)

    def test_asi_control_center_is_service_owned_and_accessible_from_stream(self):
        shell = read('AppShell.kt')
        page = read('AsiControlCenterPage.kt')
        stream = read('StreamControlCentre.kt')
        monitor = read('capture/ThermalWorkloadMonitor.kt')
        service = read('capture/RtmpBroadcastService.kt')
        activity = read('MainActivity.kt')
        self.assertIn('onOpenAsi = { actions.onPageChange(SettingsRoutes.ASI_CONTROL) }', shell)
        self.assertIn('SettingsRoutes.ASI_CONTROL -> AsiControlCenterPage(', shell)
        self.assertIn('OPEN ASI CONTROL CENTER', stream)
        self.assertIn('ThermalWorkloadMonitor.asiControl.collectAsState()', page)
        self.assertIn('ThermalWorkloadMonitor.autoBitrate.collectAsState()', page)
        self.assertIn('controlFeed.publish(ticket, plan)', monitor)
        self.assertIn('ThermalWorkloadMonitor.retireSession()', service)
        self.assertIn('AsiAutoControlGate.accepts(', service)
        self.assertIn('resetAutomaticBitrateEvidence', service)
        self.assertIn('RtmpBroadcastService.requestAutoBitrate', activity)
        self.assertIn('receiver playback remain unverified', read('capture/AsiControlFeed.kt'))

    def test_refreshed_codec_evidence_is_generation_fenced_and_reviewed_profiles_are_rechecked(self):
        activity = read('MainActivity.kt')
        probe = read('capture/EncoderCapabilityProbe.kt')
        self.assertIn('private var encoderEvidence by mutableStateOf(DeviceEncoderEvidence(false, emptyList()))', activity)
        self.assertIn('val ticket = ++encoderProbeGeneration', activity)
        self.assertIn('ticket == encoderProbeGeneration && !isFinishing && !isDestroyed', activity)
        self.assertIn('EncoderCapabilityProbe.probeStates(portrait, evidence)', activity)
        self.assertIn('if (snapshot == null) synchronized(cacheLock)', probe)
        self.assertIn('consentedOutputProfiles = review.outputs.mapNotNull', activity)
        self.assertIn('StartupProfileFence.matches(consentedOutputProfiles, liveSelectedProfiles)', activity)
        self.assertIn('Review the stream again before starting', activity)

    def test_reviewed_media_configuration_reaches_both_real_paths(self):
        activity = read('MainActivity.kt')
        review = read('StartupGuide.kt')
        service = read('capture/RtmpBroadcastService.kt')
        engine = read('capture/DualOutputEngine.kt')
        pipeline = read('capture/OutputPipeline.kt')
        self.assertIn('DestinationPlanCodec.encode(v2Plan)', activity)
        self.assertIn('selected.audioBitrateKbps', review)
        self.assertIn('selected.audioSampleRate', review)
        self.assertIn('selected.audioStereo', review)
        self.assertIn('selected.encoderName', review)
        self.assertIn('consentedSessionSettings != currentStartupSessionSettings()', activity)
        self.assertIn('putExtra(RtmpBroadcastService.EXTRA_VISUAL_MODE, visualMode.name)', activity)
        self.assertIn('putExtra(RtmpBroadcastService.EXTRA_VISUAL_CUSTOM, VisualQualityPolicy.encode(visualCustom))', activity)
        self.assertIn('VisualQualityPolicy.usesFilter(mode, VisualQualityPolicy.decode(rawVisual))', service)
        self.assertIn('!dualPlan.completeConfiguration', service)
        start = service.split('private fun startBroadcast(intent: Intent)', 1)[1]
        self.assertLess(start.index('MediaExecutionConfig.problem(dualPlan.entries'), start.index('projectionManager.getMediaProjection(resultCode, resultData)'))
        self.assertIn('selectedEntry?.quality ?: planEntry?.quality', service)
        self.assertIn('if (selectedEntry != null) customBitrateBps', service)
        self.assertIn('stream.prepareAudio(sharedCaptureProfile.audioSampleRate, sharedCaptureProfile.audioStereo,', service)
        self.assertIn('audioBitrate = independent.first().toProfile().audioBitrateKbps * 1000', service)
        self.assertIn('audioSampleRate = independent.first().toProfile().audioSampleRate', service)
        self.assertIn('audioStereo = independent.first().toProfile().audioStereo', service)
        self.assertIn('source.init(audioSampleRate, audioStereo, microphoneEffects, microphoneEffects)', engine)
        self.assertIn('encoder.prepareAudioEncoder(audioBitrate, audioSampleRate, audioStereo)', engine)
        self.assertIn('client.setAudioInfo(audioSampleRate, audioStereo)', pipeline)
        self.assertIn('input.profile.encoderName', engine)

    def test_real_workload_learning_is_used_by_review_handoff_and_both_render_paths(self):
        activity = read('MainActivity.kt')
        coordinator = read('capture/AsiCoordinator.kt')
        service = read('capture/RtmpBroadcastService.kt')
        monitor = read('capture/ThermalWorkloadMonitor.kt')
        store = read('capture/AdaptiveWorkloadStore.kt')
        self.assertGreaterEqual(activity.count('selectStartupProfiles('), 3)
        self.assertIn('ExperienceDrivenStartup.select(', activity)
        self.assertIn('AdaptiveWorkloadStore.key(', activity)
        self.assertIn('AdaptiveWorkloadStore.begin(this, ThermalWorkloadMonitor.currentSessionId()', service)
        self.assertIn('EncoderGroupPlan.groups(dualPlan.pipelineEntries.map', service)
        self.assertIn('reviewed = true', service)
        self.assertIn('onWorkload(AdaptiveWorkloadLearning.Sample(', coordinator)
        self.assertIn('AdaptiveWorkloadStore.observe(next.sessionId, sample)', monitor)
        self.assertIn('writer.execute {', store)
        self.assertIn('AdaptiveWorkloadStore.retire()', service)
        self.assertIn('asi.evaluateWorkload(', read('capture/DualOutputEngine.kt'))
        self.assertIn('asi.evaluateWorkload(', read('scene/ReferenceSceneSource.kt'))

    def test_uncertain_codec_targets_stop_automatic_control_and_are_not_published_as_applied(self):
        coordinator = read('capture/AsiCoordinator.kt')
        engine = read('capture/DualOutputEngine.kt')
        service = read('capture/RtmpBroadcastService.kt')
        shared = read('capture/SharedEncoderSmartAuto.kt')
        self.assertIn('uncertainBitrateGroups.add(group)', coordinator)
        self.assertIn('prior.executedBitrates - group', coordinator)
        self.assertIn('automatic && "shared" !in uncertainBitrateGroups', coordinator)
        self.assertIn('automatic && group !in uncertainBitrateGroups', coordinator)
        self.assertIn('target > previous || asi.isBitrateTargetUncertain(id)', engine)
        self.assertIn('current.bytes >= observation.bytes', engine)
        self.assertIn('current.bytes >= prior.bytes', shared)
        self.assertIn('putInt(KEY_APPLIED_BITRATE, reportedBitrateTargetBps())', service)
        self.assertIn('putExtra(EXTRA_STATUS_APPLIED_BITRATE, reportedBitrateTargetBps())', service)
        self.assertIn('Unknown after failed command', read('capture/AsiControlModel.kt'))

    def test_fps_output_evidence_gates_real_recovery_and_rechecks_before_execution(self):
        coordinator = read('capture/AsiCoordinator.kt')
        independent = read('capture/DualOutputEngine.kt')
        shared = read('scene/ReferenceSceneSource.kt')
        effect = read('capture/FpsOutputEffect.kt')
        self.assertIn('samples.forEach { fpsOutputEffect.observe(it.id, now, it.encodedCadence) }', coordinator)
        self.assertIn('it.recoveryEvidenceClear && fpsOutputEffect.clearForRecovery(it.id, now)', coordinator)
        self.assertIn('!fpsOutputEffect.clearForRecovery(id, now)', coordinator)
        self.assertIn('fpsOutputEffect.clearForRecovery(group, checkedAt)', coordinator)
        self.assertIn('encodedCadence = window?.let', independent)
        self.assertIn('encodedCadence = encoded?.let', shared)
        self.assertIn('OUTPUT_ABOVE_BAND', effect)
        self.assertIn('receiver unverified', read('capture/AsiControlModel.kt'))

    def test_startup_unknown_evidence_reaches_routing_and_joint_admission(self):
        activity = read('MainActivity.kt')
        routing = read('capture/DestinationRouting.kt')
        selector = read('capture/StreamingProfileSelector.kt')
        service = read('capture/RtmpBroadcastService.kt')
        engine = read('capture/DualOutputEngine.kt')
        pipeline = read('capture/OutputPipeline.kt')
        self.assertIn('CapabilityRules.advertisedProfileAnswer(encoderEvidence, profile)', activity)
        self.assertIn('capabilityProbe: (DestinationProfile) -> Boolean?', routing)
        self.assertIn('Refusal.UnverifiedOutput', routing)
        self.assertIn('catch (_: RuntimeException) { null }', selector)
        start = service.index('private fun startDual', 0) if 'private fun startDual' in service else service.index('val iframeSeconds = EncoderConfig.iframeOrDefault', service.index('independent.firstOrNull { it.url.isBlank() }'))
        preceding = service[service.index('independent.firstOrNull { it.url.isBlank() }'):service.index('val iframeSeconds = EncoderConfig.iframeOrDefault', start)]
        self.assertNotIn('isComboSupported', preceding)
        self.assertIn('EncoderWorkloadReader.evaluate(', engine)
        self.assertIn('listSurfaceAvcEncodersDetailed()', pipeline)
        self.assertIn('configuration could not be verified', pipeline)

    def test_projection_diagnostic_receiver_has_explicit_export_policy(self):
        activity = pathlib.Path(__file__).resolve().parents[1] / 'app/src/debug/java/com/jubersaleem/mobilegamingstreamer/scene/ProjectionProbeActivity.kt'
        source = activity.read_text()
        self.assertIn('androidx.core.content.ContextCompat.RECEIVER_EXPORTED', source)
        self.assertNotIn('else registerReceiver(systemEvents, systemFilter)', source)

    def test_stream_page_renders_real_monitor_and_activity_state(self):
        page = read('StreamControlCentre.kt')
        shell = read('AppShell.kt')
        self.assertIn('ThermalWorkloadMonitor.state.collectAsState()', page)
        self.assertIn('ThermalWorkloadMonitor.outputState.collectAsState()', page)
        self.assertIn('qualityUi = state.streamQuality', shell)
        self.assertIn('streamingMode = state.streamingMode', shell)
        self.assertIn('Screen capture interrupted', read('LiveGuidance.kt'))

if __name__ == '__main__':
    unittest.main()
