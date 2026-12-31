#!/usr/bin/env python3
"""Static wiring guards for Phase 0 continuity diagnostics and Phase 1 display-refresh ceiling.

Source guards only: no JVM/Android compilation or device performance claim.
"""
import pathlib
import unittest

ROOT = pathlib.Path(__file__).resolve().parent.parent
CAP = ROOT / "app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture"


def src(name: str) -> str:
    return (CAP / name).read_text(encoding="utf-8")


class RefreshAndContinuityWiringTest(unittest.TestCase):
    def test_refresh_policy_is_pure_and_android_read_is_start_only(self):
        policy = src("RefreshRatePolicy.kt")
        self.assertIn("object RefreshRatePolicy", policy)
        self.assertIn("fun displayMaxFps(", policy)
        self.assertIn("fun effectivePreviewCap(", policy)
        self.assertNotIn("android.", policy)
        provider = src("DisplayRefreshProvider.kt")
        self.assertIn("display.supportedModes", provider)
        self.assertIn("display.refreshRate", provider)
        self.assertIn("RefreshRatePolicy.displayMaxFps", provider)

    def test_no_hardcoded_preview_sixty_ceiling_in_arbitration_sites(self):
        self.assertIn("private val maxPreviewFps: Int = RefreshRatePolicy.DEFAULT_DISPLAY_MAX_FPS",
                      src("ThermalWorkloadPolicy.kt"))
        self.assertIn("val cap = fps.coerceIn(1, RefreshRatePolicy.MAX_DISPLAY_FPS)",
                      src("ThermalWorkloadPolicy.kt"))
        self.assertIn("if (limited) 30 else RefreshRatePolicy.MAX_DISPLAY_FPS",
                      src("PreviewCpuPressure.kt"))
        coordinator = src("AsiCoordinator.kt")
        self.assertIn("RefreshRatePolicy.effectivePreviewCap(maxPreviewFps,", coordinator)
        self.assertNotIn("input.previewFps.coerceIn(1, 60)", coordinator)
        monitor = src("ThermalWorkloadMonitor.kt")
        self.assertIn("publishDisplayMaxPreviewFps(DisplayRefreshProvider.read(", monitor)
        self.assertIn("RefreshRatePolicy.effectivePreviewCap(displayMaxPreviewFps, evaluation.plan.previewFps)",
                      monitor)
        self.assertIn("private val defaultPreviewCap: Int = RefreshRatePolicy.DEFAULT_DISPLAY_MAX_FPS",
                      src("ThermalAdaptivePolicy.kt"))

    def test_encoded_profiles_are_never_raised_by_refresh_policy(self):
        policy = src("RefreshRatePolicy.kt")
        self.assertIn("LOCAL MONITOR / preview only", policy)
        self.assertNotIn("setFps(120)", policy)
        self.assertNotIn("KEY_FRAME_RATE", policy)

    def test_phase_zero_probe_reports_audio_thermal_and_continuity_evidence(self):
        service = src("RtmpBroadcastService.kt")
        self.assertIn('if (args?.firstOrNull() == "pipeline-probe")', service)
        self.assertIn('writer.println("audioDiagnostics=$audioLine', service)
        self.assertIn('writer.println("thermalDiagnostics=', service)
        self.assertIn('writer.println("continuityDiagnostics=', service)
        self.assertIn("asi.sustainedMultiStreamHeat(nowProbe)", service)
        self.assertIn("ins.sustainedHeatPressure = asi.sustainedMultiStreamHeat(now)", service)
        self.assertIn("ProcessedMixAudioSource(projection, true, micSource, { activeAudioMode })", service)
        for field in ("playbackCaptureState", "createErrorClass", "startErrorClass", "gamePcmBytes"):
            self.assertIn(field, src("ProcessedMixAudioSource.kt"))
            self.assertIn(field, src("ObservedGameAudioSource.kt"))

    def test_sustained_heat_advisory_and_actionable_audio_refusal_are_wired(self):
        asi = src("AsiCoordinator.kt")
        self.assertIn("val freshHeat = sustainedMultiStreamHeatAtMs?.let", asi)
        self.assertIn("val sustainedHeatNow = multiStreamSustainedExcess || freshHeat", asi)
        self.assertIn("fun sustainedMultiStreamHeat(now: Long): Boolean", asi)
        evidence = src("RuntimePerformanceEvidence.kt")
        self.assertIn("val sustainedHeatNow = !sessionStale && device.sustainedHeatPressure && heatEvidenceFresh",
                      evidence)
        self.assertIn("val sustainedHeatPressure = sustainedHeatNow", evidence)
        thermal = src("ThermalAdaptivePolicy.kt")
        self.assertIn("sustainedHeatEncodedCap: Int = 24", thermal)
        self.assertIn("val sustainedHeat = snapshot.device.sustainedHeatPressure", thermal)
        refusal = src("AudioStartFailure.kt")
        self.assertIn("In the Android consent dialog enable audio ", refusal)
        self.assertIn("sharing (or choose Share Entire Screen)", refusal)
        self.assertIn(".setAudioRequested(boolean)` is API 37+ only", src("CaptureConsent.kt"))

    def test_phase_two_preview_decoupled_and_clock_gated_first(self):
        engine = src("DualOutputEngine.kt")
        self.assertIn("nativePreview.draw(sharedTextureId, producerTextureTransform, sourceWidth, sourceHeight)",
                      engine)
        self.assertNotIn("if (drewAny) {\n                frames++\n                nativePreview.draw", engine)
        preview = src("NativeScenePreview.kt")
        self.assertIn("if (!frameClock.take(android.os.SystemClock.elapsedRealtimeNanos(),", preview)
        self.assertLess(preview.index("if (!frameClock.take("),
                        preview.index("NativeScenePreviewRegistry.publishCapture("))
        # Broadcast submission owns the render owner; optional preview runs after it.
        self.assertLess(engine.index("if (drewAny) frames++"),
                        engine.index("BroadcastPreviewYield.shouldDrawPreview("))
        self.assertLess(engine.index("BroadcastPreviewYield.shouldDrawPreview("),
                        engine.index("nativePreview.draw(sharedTextureId"))

    def test_constant_sixty_fps_is_heat_proxy_gated_and_jitter_buffered(self):
        clock = src("OutputFrameClock.kt")
        self.assertIn("const val MAX_JITTER_SLACK_NS = 6_000_000L", clock)
        self.assertIn("internal fun jitterSlackNs(periodNs: Long): Long = minOf(MAX_JITTER_SLACK_NS, periodNs / 3)", clock)
        governor = src("EncodedWorkloadGovernor.kt")
        self.assertIn("val encoderBelowBand: Boolean = false", governor)
        self.assertIn("val codecPressure = signal.backpressured || signal.encoderBelowBand", governor)
        self.assertIn("val pressure = codecPressure || osThermalPressure", governor)
        self.assertIn("val coolWindowMs = if (h.thermal && os != null) 120_000L else 30_000L", governor)
        coordinator = src("RuntimeAdaptationCoordinator.kt")
        self.assertIn("Action.EMERGENCY -> thermal.encodedCapFps", coordinator)
        self.assertIn("Action.FPS_STEP_DOWN -> advisoryFps(snapshot.streaming.targetFps)", coordinator)
        asi = src("AsiCoordinator.kt")
        # Demand-gated local codec evidence only: pacing handoff deficit is not
        # an encoder overload and must never step down a healthy 60 FPS stream.
        self.assertIn("encoderBelowBand = encoderDeficitEvidence(it.indications, it.localEvidence)", asi)
        self.assertIn("Indication.PRESENTATION_DEFICIT in indications", asi)
        self.assertIn("Indication.ENCODER_OUTPUT_DEFICIT in indications", asi)
        tests = ROOT / "app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture"
        self.assertIn("fun provenCodecDeficitStepsDownAndRecoversInBoundedSteps()",
                      (tests / "EncodedWorkloadGovernorTest.kt").read_text(encoding="utf-8"))

    def test_broadcast_stall_yield_and_dropped_idr_escalation_fix(self):
        yield_src = src("BroadcastPreviewYield.kt")
        self.assertIn("const val MAX_LAG_NS = 16_000_000L", yield_src)
        self.assertIn("allBroadcastSubmitted && maxOutputLagNs <= MAX_LAG_NS", yield_src)
        engine = src("DualOutputEngine.kt")
        self.assertIn("var allBroadcastSubmitted = true", engine)
        self.assertIn("allBroadcastSubmitted = false", engine)
        self.assertIn("previewSkippedForBroadcast++", engine)
        self.assertIn("previewSkippedForBroadcast=$previewSkippedForBroadcast", engine)
        pipeline = src("OutputPipeline.kt")
        self.assertNotIn("if (isKeyframe) keyframeRetry.onKeyframeOrResume()\n        if (!suspended", pipeline)
        self.assertIn("awaitingKeyframe = false\n                            keyframeDeadlineReported = false\n                            if (isKeyframe) keyframeRetry.onKeyframeOrResume()", pipeline)

    def test_phase_three_ideal_deadline_pending_restore_and_capture_age(self):
        clock = src("OutputFrameClock.kt")
        self.assertIn("fun lastPresentedDueNs(): Long = presentedDueNs", clock)
        self.assertIn("fun restorePending()", clock)
        engine = src("DualOutputEngine.kt")
        self.assertIn("val ptsNs = clock?.presentationNs(sessionEpochNs) ?: 0L", engine)
        self.assertIn("fun presentationNs(epochNs: Long): Long", clock)
        self.assertIn("val elapsedPeriods = (periodsSinceOrigin - lastPresentedPeriods).coerceAtLeast(1L)", clock)
        self.assertIn("pipeline.presentation.submit(ptsNs, capturedAtNs)", engine)
        self.assertIn("outputClocks[pipeline.id]?.restorePending()", engine)
        scene = (ROOT / "app/src/main/java/com/jubersaleem/mobilegamingstreamer/scene/ReferenceSceneSource.kt").read_text()
        self.assertIn("SessionMediaClock.videoPresentationNs(clock.lastPresentedDueNs(), epoch, lastPts)",
                      scene)

    def test_phase_four_bounded_keyframe_retry_without_blind_threshold_changes(self):
        retry = src("KeyframeRetryPolicy.kt")
        self.assertIn("class KeyframeRetryPolicy", retry)
        self.assertIn("initialWaitMs: Long = 500L", retry)
        self.assertIn("escalateAfterMs: Long = 2_000L", retry)
        pipeline = src("OutputPipeline.kt")
        self.assertIn("private val keyframeRetry = KeyframeRetryPolicy()", pipeline)
        self.assertIn("fun beginKeyframeWait(", pipeline)
        self.assertIn("if (keyframeRetry.onAwaiting(nowDrainMs)) requestKeyframe()", pipeline)
        self.assertIn("lastKeyframeRequestError = error.javaClass.simpleName", pipeline)
        self.assertIn("keyframeWithheldMs=${pipeline.output.keyframeWithheldMs(", src("DualOutputEngine.kt"))
        # Encoded delta frames must never be shed below the hard watermark:
        # dropping encoded output breaks the decoder reference chain until IDR.
        self.assertIn("const val AUDIO_PACKETS_PER_SECOND = 47", src("VideoBacklogPolicy.kt"))
        self.assertNotIn("cadence % 4", src("VideoBacklogPolicy.kt"))
        self.assertIn("fun encodedDeltaFramesAreNeverShedBelowTheHardMark()",
                      (ROOT / "app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture/VideoBacklogPolicyTest.kt")
                      .read_text(encoding="utf-8"))
        self.assertIn("val downTicks: Int = 3", src("SustainableAbrPolicy.kt"))


if __name__ == "__main__":
    unittest.main()
