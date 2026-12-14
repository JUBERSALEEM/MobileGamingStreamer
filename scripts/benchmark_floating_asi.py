#!/usr/bin/env python3
"""Run the real Floating ASI formatter on a synthetic JVM visibility schedule."""
from pathlib import Path
import glob, os, subprocess, tempfile
root = Path(__file__).resolve().parents[1]
tools = Path(os.environ.get('MGS_KOTLIN_TOOLS', root / '.cache/kotlin-tools'))
java = tools / 'jdk4py/java-runtime/bin/java'
kernel = glob.glob(str(tools / 'run_kotlin_kernel/jars/*all.jar'))
stdlib = glob.glob(str(tools / 'run_kotlin_kernel/jars/kotlin-stdlib-*.jar'))
if not java.exists() or not kernel or not stdlib: raise SystemExit('Kotlin/JVM tooling unavailable')
base = root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture'
names = '''PreviewCpuPressure AudioProtectionPolicy AudioCaptureProgress AudioEncodedProgress AdaptiveWorkloadLearning StartupProfileFence StreamingProfileSelector EncoderConfig EncoderGroupPlan
DualOutputPlan AsiCoordinator AsiControlFeed AsiControlModel AsiAutoControlGate AsiManualBitrateActuation
BitratePolicy EncodedWorkloadGovernor EncoderCadenceTracker CaptureCadenceTracker EncoderOutputEvidence IndependentSmartAuto
RuntimeWorkloadEvidence VideoTimestampEvidence OptionalOutputGate OutputPacingActuation OutputFrameClock OutputFramePacing FramePacing OutputFrameMailbox LocalWorkloadQualification FpsOutputEffect BitrateOutputEffect WorkloadAssessment ForceRenderRetryPolicy PerOutputThermalPolicy StreamHealthState
SharedEncoderSmartAuto SharedNetworkHealth StreamHealthMonitor SustainableAbrPolicy ThermalWorkloadPolicy'''.split()
files = [base / (n + '.kt') for n in names] + [base.parent / 'destinations/DestinationProfile.kt',
 root / 'rtmp-transport/src/main/java/com/pedro/rtmp/rtmp/DeliveryStats.kt',
 base.parent / 'overlay/FloatingAsiModel.kt', base.parent / 'overlay/OverlayRefreshPolicy.kt',
 root / 'tools/jvm-harness/OverlayRefreshBenchmark.kt']
with tempfile.TemporaryDirectory(prefix='mgs-overlay-bench-') as out:
 subprocess.run([str(java), '-Xmx2g', '-cp', kernel[0], 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
 '-no-stdlib', '-no-reflect', '-cp', stdlib[0], '-d', out] + list(map(str, files)), check=True, cwd=root)
 subprocess.run([str(java), '-Xmx1g', '-cp', out + ':' + stdlib[0],
 'com.jubersaleem.mobilegamingstreamer.overlay.OverlayRefreshBenchmarkKt'], check=True, cwd=root)
