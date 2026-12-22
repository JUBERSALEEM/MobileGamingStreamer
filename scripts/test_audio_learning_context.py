#!/usr/bin/env python3
"""Compile production audio/learning stores against in-memory Android stand-ins.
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
coroutines = jars / 'kotlinx-coroutines-core-jvm.jar'
if not java.is_file() or not kernel or not stdlib:
    raise SystemExit('Missing local JVM/Kotlin compiler. No checks executed.')
# Pip kernel bundles may carry coroutines inside the all.jar; standalone
# compiler distributions keep the JVM runtime in a sibling library jar.
extra_runtime = [str(coroutines)] if coroutines.is_file() else []
compile_cp = ':'.join([stdlib[0], kernel[0], *extra_runtime])
out = root / 'tools/jvm-harness/out/audio-learning-context'
out.mkdir(parents=True, exist_ok=True)
classes = Path(tempfile.mkdtemp(prefix='classes-', dir=out))
base = root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture'
test = root / 'app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture'
main = "PreviewCpuPressure AudioProtectionPolicy AudioCaptureProgress AudioEncodedProgress AdaptiveWorkloadLearning AdaptiveWorkloadStore AudioStudioStore AudioStudioEngine StartupProfileFence StreamingProfileSelector EncoderConfig EncoderGroupPlan DualOutputPlan AsiCoordinator BitratePolicy EncodedWorkloadGovernor EncoderCadenceTracker CaptureCadenceTracker EncoderOutputEvidence VideoTimestampEvidence IndependentSmartAuto RuntimeWorkloadEvidence LocalWorkloadQualification FpsOutputEffect BitrateOutputEffect WorkloadAssessment PerOutputThermalPolicy StreamHealthState SharedNetworkHealth StreamHealthMonitor SustainableAbrPolicy ThermalWorkloadPolicy EncoderInitResultLedger DeviceCapabilityQualification MediaExecutionConfig RuntimePerformanceEvidence ThermalAdaptivePolicy MemoryPressurePolicy CpuGpuPressurePolicy RuntimeAdaptationCoordinator RuntimeAdaptationBridge SmartAutoLoop".split()
files = [base / (name + '.kt') for name in main]
files += [base.parent / 'destinations/DestinationProfile.kt',
          base.parent / 'destinations/RtmpProviderIdentity.kt',
          base.parent / 'destinations/CustomDestinations.kt',
          root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/StreamDestination.kt',
          root / 'rtmp-transport/src/main/java/com/pedro/rtmp/rtmp/RtmpEndpointPolicy.kt',
          root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/StreamUrlValidator.kt',
          root / 'rtmp-transport/src/main/java/com/pedro/rtmp/rtmp/DeliveryStats.kt',
          root / 'tools/jvm-harness/stubs/JunitStub.kt', root / 'tools/jvm-harness/Runner.kt']
files += list((root / 'tools/jvm-harness/audio-learning-stubs').glob('*.kt'))
files += list((root / 'tools/jvm-harness/audio-learning-tests').glob('*.kt'))
subprocess.run([str(java), '-Xmx2g', '-cp', kernel[0], 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
                '-no-stdlib', '-no-reflect', '-cp', compile_cp, '-d', str(classes)] + list(map(str, files)), check=True, cwd=root)
subprocess.run([str(java), '-cp', str(classes) + ':' + compile_cp, 'RunnerKt', str(classes)], check=True, cwd=root)
