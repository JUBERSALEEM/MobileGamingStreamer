#!/usr/bin/env python3
"""Source-wiring checks for classic and dual thermal control chains.

These complement (never replace) the executable JVM integration tests in
ThermalControlIntegrationTest.kt. They only assert structural wiring; they
cannot prove device, encoder, receiver or thermal behavior.
"""
from __future__ import annotations

import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
CAPTURE = ROOT / "app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture"
SCENE = ROOT / "app/src/main/java/com/jubersaleem/mobilegamingstreamer/scene"
DIAG = ROOT / "app/src/main/java/com/jubersaleem/mobilegamingstreamer/diagnostics"


def read(path: Path) -> str:
    return path.read_text()


class ThermalIntegrationWiring(unittest.TestCase):
    def test_classic_chain_publishes_coherent_caps_and_reaches_encoder_limiter(self):
        service = read(CAPTURE / "RtmpBroadcastService.kt")
        self.assertIn("ThermalWorkloadMonitor.beginSession(", service)
        self.assertIn("buildSmartAutoInputs(", service)
        self.assertIn("coordinator.executeSharedForceRender(publishedCaps.sessionId", service)
        self.assertIn("val appliedCap = try {", service)
        self.assertIn("activeDisplay.setRuntimeEncodedFpsCap(admittedCap)", service)
        self.assertIn("appliedForceRenderFps = appliedCap", service)
        self.assertIn("ThermalWorkloadMonitor.publishForceRender(admittedCap, appliedCap, true)", service)
        self.assertIn("stream.setRuntimeEncodedFpsCap(activeProfile.fps)", service)

        source = read(SCENE / "ReferenceSceneSource.kt")
        self.assertIn("val asi = com.jubersaleem.mobilegamingstreamer.capture.ThermalWorkloadMonitor.asi", source)
        self.assertIn("asi.evaluateWorkload(", source)
        self.assertIn("ThermalWorkloadMonitor\n                                .effectiveEncodedCap(commanded.commandedFps)", source)
        self.assertIn("val plan = acceptedPlan.copy(\n                                groups = acceptedPlan.groups + (\"shared\" to effectivePlan))", source)
        self.assertIn("OutputPacingActuation.apply(\n                                clock, plan.groups.getValue(\"shared\"))", source)
        self.assertIn("ThermalWorkloadMonitor.publishEncodedCaps(plan.sessionId, listOf(appliedFps))", source)

        stream_base = read(ROOT / "rootencoder-library/src/main/java/com/pedro/library/base/StreamBase.kt")
        self.assertIn("fun setRuntimeEncodedFpsCap(capFps: Int?): Int", stream_base)
        self.assertIn("videoEncoder.setForceFps(applied)", stream_base)
        self.assertIn("videoEncoderRecord.setForceFps(applied)", stream_base)
        self.assertIn("glInterface.forceFpsLimit(applied)", stream_base)
        self.assertIn("glInterface.setForceRender(true, applied)", stream_base)

        monitor = read(CAPTURE / "ThermalWorkloadMonitor.kt")
        self.assertIn("internal fun effectiveEncodedCap(commandedFps: Int): Int", monitor)
        self.assertIn("encodedCaps = EncodedCaps(sessionId, caps.map { effectiveEncodedCap(it) }.take(8))", monitor)

    def test_dual_chain_arbitrates_per_group_with_rollback_and_measurement_boundary(self):
        engine = read(CAPTURE / "DualOutputEngine.kt")
        self.assertIn("private val asi = ThermalWorkloadMonitor.asi", engine)
        self.assertIn("asi.evaluateWorkload(", engine)
        self.assertIn("OutputPacingActuation.applyBatch(changes)", engine)
        self.assertIn("ThermalWorkloadMonitor.publishEncodedCaps(accepted.plan.sessionId", engine)
        self.assertIn("requested or paced rate\n            // as measured encoded FPS", engine)
        pipeline = read(CAPTURE / "OutputPipeline.kt")
        self.assertIn("fun measuredFps(): Double", pipeline)
        self.assertIn("frameCount++", pipeline)
        self.assertIn("private fun acceptEncoded(", pipeline)

    def test_single_policy_owner_and_no_new_polling_thread(self):
        asi = read(CAPTURE / "AsiCoordinator.kt")
        self.assertIn("val decisions = mailboxPolicy.update(", asi)
        self.assertIn("val fps = encodedPolicy.update(", asi)
        self.assertIn("fun executeWorkload(", asi)
        self.assertIn("@Synchronized fun executeSharedForceRender(", asi)
        coordinator = read(CAPTURE / "RuntimeAdaptationCoordinator.kt")
        self.assertIn("private val thermalPolicy: ThermalAdaptivePolicy", coordinator)
        self.assertIn("Action.EMERGENCY -> thermal.encodedCapFps", coordinator)
        self.assertIn("Action.FPS_STEP_DOWN -> advisoryFps(snapshot.streaming.targetFps)", coordinator)
        self.assertIn("encoderBelowBand = encoderDeficitEvidence(it.indications, it.localEvidence)", asi)
        self.assertIn("Indication.PRESENTATION_DEFICIT in indications", asi)
        self.assertIn("Indication.ENCODER_OUTPUT_DEFICIT in indications", asi)
        for name in ("ThermalAdaptivePolicy.kt", "PerOutputThermalPolicy.kt", "ThermalWorkloadPolicy.kt"):
            text = read(CAPTURE / name)
            self.assertNotIn("Thread(", text)
            self.assertNotIn("Handler(", text)

    def test_bounded_thermal_diagnostics_are_honest_and_redacted(self):
        recording = read(DIAG / "PipelineRecording.kt")
        for key in ("thermalStatus", "thermalHeadroom", "thermalHeadroomSampleAgeMs",
                    "batteryTempProxyDeciC", "batteryTempProxySampleAgeMs", "cpuPercentEstimate",
                    "powerSaveMode", "systemLowMemory", "thermalPolicyLevel", "encodedCapSessionId",
                    "encodedCapActuatorState", "localMonitorBudgetFps", "receiverPlaybackFps"):
            self.assertIn(f'"{key}"', recording)
        self.assertIn("battery temperature proxy, not SoC/CPU temperature", recording)
        self.assertIn('"receiverPlaybackFps", JSONObject.NULL', recording)
        self.assertIn('"appliedFps", JSONObject.NULL', recording)

    def test_executable_integration_coverage_exists(self):
        test = read(ROOT / "app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture/ThermalControlIntegrationTest.kt")
        for name in ("classicSustainedSeverePressureReachesEncoderInputCapAndSourceClockTogether",
                     "classicThirtyFpsRequestLandsOnFifteenNotNoOp",
                     "advisoryCapPreventsWastedGlFramesThatEncoderLimiterWouldDrop",
                     "dualSlowDestinationDoesNotDowngradeHealthyIndependentSibling",
                     "sharedEncoderMembersNeverReceiveConflictingCapsUnderDevicePressure",
                     "criticalThermalAppliesFifteenImmediatelyWithoutWaitingForSustainedWindow",
                     "missingOrStaleEvidenceNeverFabricatesPressureOrRecovery",
                     "provenCodecPressureRecoversInBoundedStepsWhenOutputReturnsToBand",
                     "alternatingWarningAndHealthyEvidenceDoesNotOscillateBetweenSixtyAndThirty",
                     "retiredSessionRejectsStaleClassicAndDualCommands",
                     "actuatorFailureRollsBackPacingAndBlocksOptimisticRecovery",
                     "thermalDecisionsNeverInterruptAudioOrDeviceWorkIndiscriminately",
                     "cappedClockSkipsUnnecessaryDrawsWithoutCatchUpBurst"):
            self.assertIn(f"fun {name}(", test)


if __name__ == "__main__":
    unittest.main()
