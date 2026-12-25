#!/usr/bin/env python3
"""Source-contract checks, NOT execution of codecs, EGL, audio or RTMP."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]
CAPTURE = ROOT / "app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture"
ENGINE = (CAPTURE / "DualOutputEngine.kt").read_text()
PIPELINE = (CAPTURE / "OutputPipeline.kt").read_text()
SERVICE = (CAPTURE / "RtmpBroadcastService.kt").read_text()
MAIN_ACTIVITY = (ROOT / "app/src/main/java/com/jubersaleem/mobilegamingstreamer/MainActivity.kt").read_text()


def function(text, signature, next_signature):
    return text.split(signature, 1)[1].split(next_signature, 1)[0]


class MultistreamHardening(unittest.TestCase):
    def test_phase09_output_diagnostics_use_destination_ids_and_safe_string_formatting(self):
        aggregate = function(ENGINE, "val aggregateLine =", "val explanations =")
        explanations = function(ENGINE, "val explanations =", "var pacingSnapshot:")
        self.assertIn('"${encodeGroups.size} group(s), configured=${aggregateConfiguredPixels}', aggregate)
        self.assertIn("groupFor(id).map { member -> member.id to", explanations)
        self.assertNotIn("map { destinationId -> destinationId to", explanations)

    def test_phase07_capability_cache_binds_platform_reader_to_evidence_parameter(self):
        cache = function(MAIN_ACTIVITY, "private val capabilityCache by lazy {", "private var encoderProbeGeneration")
        producer = function(ENGINE, "private fun producerEvidenceCache()", "private fun recoveryCountersFor")
        self.assertIn("ProductionCapabilityCache(readEvidence = {", cache)
        self.assertIn("ProductionCapabilityCache(readEvidence = {", producer)
        self.assertNotIn("capture.ProductionCapabilityCache {", cache)
        self.assertNotIn("?: ProductionCapabilityCache {", producer)

    def test_android_capacity_and_visibility_references_resolve_to_declared_symbols(self):
        bad_capacity_symbol = "CustomDestinations.MAX_DESTINATIONS"
        good_capacity_symbol = "CustomDestinationPolicy.MAX_DESTINATIONS"
        self.assertNotIn(bad_capacity_symbol, ENGINE + SERVICE)
        self.assertIn(good_capacity_symbol, ENGINE + SERVICE)
        self.assertIn("internal class OutputPipeline(", PIPELINE)
        self.assertNotIn("\nclass OutputPipeline(", PIPELINE)

    def test_codec_handoff_and_retirement_use_admission_bounded_coordinator(self):
        switch = function(ENGINE, "override fun switchToCandidate(candidate:", "override fun readbackApplied()")
        rollback = function(ENGINE, "override fun rollbackToPrior(prior:", "override fun readbackRestored()")
        release = function(PIPELINE, "internal fun releaseWith(", "companion object {")
        # Admission BEFORE detach: bounded capacity or the stream defers, never blocks.
        self.assertIn("retirementCoordinator.reserve()", switch)
        self.assertIn("retirementCoordinator.reserve()", rollback)
        self.assertIn("retirementCoordinator.retire(", switch)
        self.assertIn("retirementCoordinator.retire(", rollback)
        self.assertIn("coordinator: RetirementCoordinator", release)
        self.assertNotIn("withCodecReplacement", switch)
        self.assertNotIn("withCodecReplacement", rollback)
        self.assertNotIn("withCodecReplacement", ENGINE)
        self.assertNotIn("releaseCandidateCodec", ENGINE)
        self.assertNotIn("releaseCandidateCodec", PIPELINE)
        self.assertNotIn("withRetirement", PIPELINE)
        self.assertNotIn("codecRetirementBarrier", PIPELINE)
        # Cancelled-restore path retires the unattached codec through the same coordinator.
        self.assertIn("if (!restoreAdopted && !restoreCodecRetired) retireUnstartedCodec(output, restoreCodec)", rollback)

    def test_real_sender_batch_is_used_for_shared_codec_handoff(self):
        prepare = function(PIPELINE, "internal fun prepareVideoPublicationTransition()", "internal fun cancelVideoPublicationTransition()")
        switch = function(PIPELINE, "internal fun switchToCandidateCodec(", "    /** Ask the codec for a keyframe")
        self.assertIn("VideoPublicationBatch.acquire(entries", prepare)
        self.assertIn("paused.commit", switch)
        self.assertLess(switch.index("paused.commit"), switch.index("codec = candidate.codec"))

    def test_audio_fanout_uses_selected_destinations_and_independent_cursor(self):
        callback = function(ENGINE, "override fun getAudioData(", "override fun onAudioFormat")
        self.assertIn("AudioDestinationFanout.deliver(inputs,", callback)
        self.assertIn("state.byId(input.id)?.state?.isTransportUp", callback)
        self.assertIn("outputs[input.id]?.sendAudio(audioBuffer, info)", callback)
        self.assertNotIn("for (pipeline in pipelines)", callback)
        self.assertNotIn("for (pipeline in snapshot())", callback)
        self.assertIn("buffer.duplicate(), frameInfo", PIPELINE)
        self.assertIn("set(info.offset, info.size, info.presentationTimeUs, info.flags)", PIPELINE)

    def test_audio_metadata_precedes_connect_and_uses_engine_rate(self):
        configure = function(PIPELINE, "private fun configure(", "/** Connect the first")
        self.assertIn("client.setAudioInfo(audioSampleRate, audioStereo)", configure)
        self.assertIn("audioSampleRate = audioSampleRate", ENGINE)
        self.assertIn("audioStereo = audioStereo", ENGINE)
        self.assertIn("encoder.prepareAudioEncoder(audioBitrate, audioSampleRate, audioStereo)", ENGINE)
        self.assertNotIn("setAudioInfo(SAMPLE_RATE", PIPELINE)

    def test_reconnect_profile_is_captured_under_encoder_ownership_lock(self):
        configure = function(PIPELINE, "private fun configure(", "/** Connect the first")
        self.assertIn("TransportVideoProfile(owner.activeWidth, owner.activeHeight, owner.activeFps)", configure)
        connect = function(PIPELINE, "fun connect(url:", "/**\n     * Open a NEW transport")
        reconnect = function(PIPELINE, "fun openTransport(", "fun supersedeTransport(")
        self.assertIn("synchronized(owner.codecControlLock)", connect)
        self.assertIn("synchronized(owner.codecControlLock)", reconnect)
        self.assertLess(reconnect.index("configure(client)"), reconnect.index("activeClient = client"))

    def test_first_connection_is_suspended_and_keyframe_gated(self):
        self.assertIn("private var suspended = true", PIPELINE)
        self.assertIn("private var awaitingKeyframe = true", PIPELINE)
        self.assertIn("if (closed || suspended) return", PIPELINE)

    def test_stale_connect_callback_cannot_resume_after_supersession(self):
        resume = function(PIPELINE, 'fun resumeMedia(', '/** Video frames withheld')
        self.assertIn('TransportGenerationGuard.applyIfCurrent(transportLock, gen,', resume)
        self.assertIn('{ generation }, { closed || !suspended }) { suspended = false }', resume)
        self.assertGreater(resume.index('requestKeyframe()'), resume.index('{ suspended = false }'))
        supersede = function(PIPELINE, 'fun supersedeTransport()', '/** Snapshot belongs')
        self.assertIn('synchronized(transportLock)', supersede)
        self.assertIn('generation += 1', supersede)
        self.assertIn('suspended = true', supersede)

    def test_live_promotion_requires_local_written_video_not_audio_bytes(self):
        send = function(PIPELINE, 'private fun acceptEncoded(', 'private fun copyOf(')
        self.assertIn('client.deliveryStats.hasPublishedAvcConfigAndKeyframe()', send)
        self.assertNotIn('client.sentVideoFrames > 0L', send)
        self.assertNotIn('client.bytesSend > 0L', send)
        self.assertGreater(send.index('onMediaSent?.invoke(current)'), send.index('hasPublishedAvcConfigAndKeyframe()'))

    def test_connected_without_media_has_deadline(self):
        connected = function(ENGINE, "private fun transportConnected(", "private fun transportLost(")
        self.assertIn("scheduleLocked(id, OutputReconnectPolicy.ATTEMPT_TIMEOUT_MS)", connected)
        expired = function(ENGINE, "private fun attemptTimedOut(", "private fun scheduleLocked(")
        self.assertNotIn("hasConnected(generation)", expired)
        self.assertIn("onlyIfNoMedia = true", expired)
        lost = function(ENGINE, "private fun transportLost(", "private fun attemptReconnect(")
        self.assertIn("if (onlyIfNoMedia && before == PipelineState.LIVE) return", lost)
        live = function(ENGINE, "private fun promoteToLive(", "private val outputs")
        self.assertIn("if (becameLive) cancelTimerLocked(id)", live)

    def test_stop_never_moves_live_egl_context_to_caller(self):
        stop = function(ENGINE, "fun stopPipeline(", "private fun retireTerminalPipelinesOnRenderThread(")
        self.assertNotIn("eglMakeCurrent", stop)
        self.assertNotIn("eglDestroySurface", stop)
        self.assertIn("retireTerminalPipelinesOnRenderThread()", ENGINE)

    def test_teardown_waits_for_render_owner_before_egl_destruction(self):
        release = ENGINE.split("private fun releaseInternal(", 1)[1]
        self.assertLess(release.index("worker.join()"), release.index("EGL14.eglDestroySurface"))
        self.assertNotIn("join(1_500)", release)
        self.assertIn("EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)", ENGINE)

    def test_render_failures_do_not_silently_keep_live_state(self):
        # Render failures route through the honest category-aware path, not a raw
        # INTERNAL failOutput, and never silently keep LIVE state.
        self.assertIn('outputFaulted(pipeline.id, "render failed (', ENGINE)
        self.assertIn('EncoderFailureCategory.INTERNAL)', ENGINE)
        self.assertIn("val reason = CaptureFrameGate.failureAfterWait(everCaptured)", ENGINE)
        deadline = ENGINE.split('if (freshness.timedOut(', 1)[1].split('// 2b.', 1)[0]
        self.assertIn('markCaptureSuspended(true)', deadline)
        self.assertIn('callbacks.onCaptureInterrupted(mediaProjection,', deadline)
        self.assertNotIn('failOutput(', deadline)
        self.assertNotIn('releaseAsync()', deadline)
        gate = (CAPTURE / "CaptureFrameGate.kt").read_text()
        self.assertIn("FailureReason.CAPTURE_RESIZE_NO_FRAMES", gate)
        self.assertIn("else FailureReason.CAPTURE_NO_FRAMES", gate)
        self.assertIn('callbacks.onCaptureInterrupted(mediaProjection, "latch_failed")', ENGINE)
        self.assertIn('callbacks.onCaptureInterrupted(mediaProjection, "producer_timestamp_stalled")', ENGINE)

    def test_shared_encoder_late_outputs_replay_cached_metadata(self):
        shared = (CAPTURE / "MultiRtmpStream.kt").read_text()
        register = function(shared, "fun addExtraOutput(", "/** Extra-output handles")
        self.assertLess(register.index("latestVideoInfo?.let"), register.index("extraOutputs.add(ExtraOutput(client,"))
        self.assertLess(register.index("latestAudioInfo?.let"), register.index("extraOutputs.add(ExtraOutput(client,"))
        self.assertIn("latestAudioInfo = sampleRate to isStereo", shared)
        self.assertIn("latestVideoInfo = VideoInfo(copy(sps)", shared)
        self.assertIn("@Synchronized\n    fun addExtraOutput", shared)
        self.assertIn("@Synchronized\n    override fun onVideoInfoImp", shared)

    def test_dormant_extra_skips_frames_but_retains_metadata_and_reconnect(self):
        shared = (CAPTURE / "MultiRtmpStream.kt").read_text()
        start = function(shared, "fun startExtraStream(", "/** Detach one extra output")
        self.assertLess(start.index("output.gate.activate()"), start.index("client.connect(endPoint)"))
        for name, end, send in [("override fun getAudioDataImp", "override fun onVideoInfoImp", "extra.sendAudio"),
                                ("override fun getVideoDataImp", None, "extra.sendVideo")]:
            segment = shared.split(name, 1)[1]
            if end: segment = segment.split(end, 1)[0]
            self.assertLess(segment.index("if (!output.gate.active) continue"), segment.index(send))
        self.assertIn("extra.setVideoInfo(sps, pps, vps)", shared)
        self.assertIn("extra.setAudioInfo(sampleRate, isStereo)", shared)

    def test_extra_output_invalid_protocol_reports_to_its_own_checker(self):
        shared = (CAPTURE / "MultiRtmpStream.kt").read_text()
        start = function(shared, "fun startExtraStream(", "/** Detach one extra output")
        self.assertIn("output.checker.onConnectionFailed(", start)
        self.assertIn("Unsupported protocol. Only RTMP endpoints are supported.", start)
        self.assertLess(start.index("output.checker.onConnectionFailed("), start.index("output.gate.activate()"))

    def test_release_is_idempotent_and_never_synchronously_waits(self):
        release = PIPELINE.split("internal fun releaseWith(", 1)[1].split("companion object {", 1)[0]
        self.assertLess(release.index("retirementFuture"), release.index("return future"))
        self.assertNotEqual(0, release.count("retirementFuture"))
        # Cleanup is handed to the coordinator; the caller never joins the drain or presenter.
        self.assertIn("coordinator.retireEmergency(", release)
        self.assertNotIn("awaitWorkerExit(drainThread)", release)
        self.assertNotIn("presentation.awaitCompletion()", release)
        self.assertNotIn("}.join()", release)
        self.assertNotIn("join(1_000)", release)

    def test_shared_encoder_followers_reconnect_and_declare_audio_via_outputs_and_inputs(self):
        connected = function(ENGINE, "private fun transportConnected(", "private fun transportLost(")
        self.assertIn("val output = synchronized(stateLock) { outputs[id] }", connected)
        self.assertIn("sendAudioConfigTo(id, output)", connected)
        self.assertNotIn("pipelines.firstOrNull { it.id == id }", connected)
        reconnect = function(ENGINE, "private fun attemptReconnect(", "private fun attemptTimedOut(")
        self.assertIn("val url = inputs.firstOrNull { it.id == id }?.url ?: return", reconnect)
        self.assertIn("target.openTransport(url)", reconnect)
        self.assertNotIn("pipelines.firstOrNull { it.id == id }", reconnect)
        tx = function(ENGINE, "private fun observeMediaGraphTransactions(", "private var admittedEncoders:")
        self.assertIn("audioLineage(slot, obs, nowSocket)", tx)
        self.assertIn("postSwitchWindow", tx)
        self.assertIn("hasVerifiedVideoFormat(expectedEncoderGen", tx)
        self.assertIn("activeGeneration != encoderGeneration", PIPELINE)
        self.assertIn("actualFormat = null", PIPELINE)
        self.assertIn("EncoderInitConfigurationContext.forEncoder(", PIPELINE)
        self.assertIn("hardware.name, bitrateBps, iframeSeconds", PIPELINE)
        self.assertIn("EncoderCapabilityProbe.beginInitAttempt(", PIPELINE)
        self.assertIn("MediaFormat.KEY_I_FRAME_INTERVAL, iframeSeconds", PIPELINE)


if __name__ == "__main__":
    unittest.main()
