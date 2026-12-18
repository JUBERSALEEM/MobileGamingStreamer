#!/usr/bin/env python3
"""Run Android source-structure contracts on the local JVM; not an Android build."""
from pathlib import Path
import glob
import os
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
tools = Path(os.environ.get('MGS_KOTLIN_TOOLS', root / '.cache/kotlin-tools'))
java = tools / 'jdk4py/java-runtime/bin/java'
kernel = glob.glob(str(tools / 'run_kotlin_kernel/jars/*all.jar'))
stdlib = glob.glob(str(tools / 'run_kotlin_kernel/jars/kotlin-stdlib-*.jar'))
if not java.is_file() or not kernel or not stdlib:
    raise SystemExit('Missing local JVM/Kotlin compiler. No checks executed.')
out = root / 'tools/jvm-harness/out/android-structure'
out.mkdir(parents=True, exist_ok=True)
classes = Path(tempfile.mkdtemp(prefix='classes-', dir=out))
base = root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture'
test = root / 'app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture'
files = [base / (name + '.kt') for name in 'AudioStartFailure VideoCapabilityGate StreamingProfileSelector EncoderConfig BitratePolicy DualOutputPlan EncoderGroupPlan EncoderInitResultLedger DeviceCapabilityQualification MediaExecutionConfig'.split()]
files += [base.parent / 'destinations/DestinationProfile.kt']
files += [test / (name + '.kt') for name in 'PhaseMStructureTest PhaseNStructureTest MultiStreamStructureTest AudioSequencingTest'.split()]
files += [test.parent / 'StreamScreenStructureTest.kt',
          base.parent / 'StudioStatus.kt', root / 'tools/jvm-harness/stubs/OverlayDirectLifecycleStub.kt',
          base.parent / 'overlay/FloatingStatus.kt', base.parent / 'overlay/LiveDashboardModel.kt',
          test.parent / 'overlay/LayoutPreviewStructureTest.kt',
          root / 'tools/jvm-harness/stubs/JunitStub.kt', root / 'tools/jvm-harness/Runner.kt']
subprocess.run([str(java), '-Xmx2g', '-cp', kernel[0], 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
                '-no-stdlib', '-no-reflect', '-cp', stdlib[0], '-d', str(classes)] + list(map(str, files)), check=True, cwd=root)
subprocess.run([str(java), '-cp', str(classes) + ':' + stdlib[0], 'RunnerKt', str(classes)], check=True, cwd=root)
