#!/usr/bin/env python3
"""Compile and run real ASI/controller/learning code on the local JVM.
Requires MGS_KOTLIN_TOOLS or .cache/kotlin-tools; not an Android build or device test.
"""
from pathlib import Path
import glob
import os
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
tools = Path(os.environ.get('MGS_KOTLIN_TOOLS', root / '.cache/kotlin-tools'))
java = tools / 'jdk4py/java-runtime/bin/java'
jars = tools / 'run_kotlin_kernel/jars'
kernel = glob.glob(str(jars / '*all.jar'))
stdlib = glob.glob(str(jars / 'kotlin-stdlib-*.jar'))
if not java.is_file() or not kernel or not stdlib:
    raise SystemExit('Missing local JVM/Kotlin compiler. No checks executed.')
out = root / 'tools/jvm-harness/out/asi-adaptive-learning'
out.mkdir(parents=True, exist_ok=True)
classes = Path(tempfile.mkdtemp(prefix='classes-', dir=out))
base = root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture'
test = root / 'app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture'
main = '''PreviewCpuPressure AudioProtectionPolicy AudioCaptureProgress AudioEncodedProgress AdaptiveWorkloadLearning StartupProfileFence RequestedMediaEvidence StreamingProfileSelector EncoderConfig EncoderGroupPlan
DualOutputPlan ProfileOutputQualification ProfileTransactionLineage AsiCoordinator AsiControlFeed AsiControlModel AsiAutoControlGate AsiManualBitrateActuation EncoderGroupMembershipFence MediaGraphTransaction
BitratePolicy EncodedWorkloadGovernor EncoderCadenceTracker CaptureCadenceTracker EncoderOutputEvidence IndependentSmartAuto
RuntimeWorkloadEvidence VideoTimestampEvidence OptionalOutputGate OutputPacingActuation OutputFrameClock OutputFramePacing FramePacing OutputFrameMailbox LocalWorkloadQualification FpsOutputEffect BitrateOutputEffect WorkloadAssessment ForceRenderRetryPolicy PerOutputThermalPolicy StreamHealthState
SharedEncoderSmartAuto SharedNetworkHealth SharedMediaEvidence SharedCodecSocketLineage VideoFrameLineage SharedVideoFrameLineage SessionMediaAssessment DeliveryHealth VideoLineageHealth AudioDeliveryHealth CaptureOutputHealth CaptureSessionPolicy SharedOutputReadiness StreamHealthMonitor SustainableAbrPolicy ThermalWorkloadPolicy
OutputAggregate OutputStatusCodec StreamSessionDiagnostics StreamConnectionPolicy StreamRecoveryDriver StreamSessionGate StreamCallbackRouter ExtraOutputSlot
EncoderInitResultLedger DeviceCapabilityQualification MediaExecutionConfig ActiveWorkloadSummary
RuntimePerformanceEvidence ThermalAdaptivePolicy MemoryPressurePolicy CpuGpuPressurePolicy RuntimeAdaptationCoordinator RuntimeAdaptationBridge SmartAutoLoop'''.split()
tests = '''PreviewCpuPressureTest ProfileTransactionLineageTest ProfileOutputQualificationTest RequestedMediaEvidenceTest StartupProfileFenceTest StageCadenceIntegrationTest CaptureCadenceTrackerTest VideoTimestampEvidenceTest AudioLegDiagnosisTest CodecObservationIntegrationTest OptionalOutputGateTest IntegratedPacingLoopTest ForceRenderRetryPolicyTest AudioFreshRecoveryIntegrationTest CombinedWorkloadActuationTest ManualWorkloadIntegrationTest AudioProtectionIntegrationTest AudioCaptureProgressTest AudioEncodedProgressTest AdaptiveWorkloadLearningTest AsiAutoControlGateTest AsiCommandExecutionTest AsiControlFeedTest
AsiCoordinatorTest AsiManualBitrateActuationTest EncoderGroupMembershipFenceTest AsiMemoryPreviewTest AsiWorkloadIntegrationTest
EncoderOutputEvidenceTest EncoderCadenceTrackerTest IndependentSmartAutoTest RuntimeWorkloadEvidenceTest
LocalWorkloadQualificationTest FpsOutputEffectTest SharedEncoderSmartAutoTest SharedNetworkHealthTest
SharedSocketAdaptationTest SharedOutputReadinessTest SharedVideoFrameLineageTest MediaGraphTransactionTest StreamHealthMonitorTest SustainableAbrPolicyTest ExtraOutputSlotTest'''.split()
files = [base / (name + '.kt') for name in main] + [test / (name + '.kt') for name in tests]
files += [base.parent / 'overlay/FloatingAsiModel.kt', base.parent / 'overlay/OverlayRefreshPolicy.kt',
          root / 'app/src/test/java/com/jubersaleem/mobilegamingstreamer/overlay/FloatingAsiModelTest.kt',
          root / 'app/src/test/java/com/jubersaleem/mobilegamingstreamer/overlay/OverlayRefreshPolicyTest.kt',
          base.parent / 'destinations/DestinationProfile.kt',
          base.parent / 'destinations/RtmpProviderIdentity.kt',
          base.parent / 'destinations/CustomDestinations.kt',
          root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/StreamDestination.kt',
          root / 'rtmp-transport/src/main/java/com/pedro/rtmp/rtmp/RtmpEndpointPolicy.kt',
          root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/StreamUrlValidator.kt',
          root / 'rtmp-transport/src/main/java/com/pedro/rtmp/rtmp/DeliveryStats.kt',
          root / 'rtmp-transport/src/test/java/com/pedro/rtmp/rtmp/DeliveryStatsTest.kt',
          root / 'rootencoder-encoder/src/main/java/com/pedro/encoder/video/VideoCodecLineageObserver.kt',
          root / 'rootencoder-library/src/main/java/com/pedro/library/view/GlFrameLineageObserver.kt',
          root / 'rootencoder-library/src/main/java/com/pedro/library/view/GlTimestamp.kt',
          root / 'tools/jvm-harness/stubs/JunitStub.kt', root / 'tools/jvm-harness/Runner.kt']
subprocess.run([str(java), '-Xmx2g', '-cp', kernel[0], 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
                '-no-stdlib', '-no-reflect', '-cp', stdlib[0], '-d', str(classes)] + list(map(str, files)), check=True, cwd=root)
subprocess.run([str(java), '-cp', str(classes) + ':' + stdlib[0], 'RunnerKt', str(classes)], check=True, cwd=root)
