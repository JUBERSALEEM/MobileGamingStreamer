#!/usr/bin/env python3
"""Compile actual pure production policies/tests. No Android/device/thermal measurement claims.
Uses an existing local compiler, never installs dependencies or rewrites test bodies.
MGS_KOTLIN_TOOLS points to jdk4py and kotlin-jupyter-kernel (default .cache/kotlin-tools).
"""
from pathlib import Path
import glob
import os
import subprocess

root = Path(__file__).resolve().parents[1]
tools = Path(os.environ.get('MGS_KOTLIN_TOOLS', root / '.cache/kotlin-tools'))
java = tools / 'jdk4py/java-runtime/bin/java'
jars = tools / 'run_kotlin_kernel/jars'
kernel = glob.glob(str(jars / '*all.jar'))
std = glob.glob(str(jars / 'kotlin-stdlib-*.jar'))
if not java.is_file() or not kernel or not std:
    raise SystemExit('Missing local JVM/Kotlin compiler. No checks executed.')
out = root / 'tools/jvm-harness/out/performance-thermal'
out.mkdir(parents=True, exist_ok=True)
# Unique output per execution: never run stale classes from a preceding check.
import tempfile
classes = Path(tempfile.mkdtemp(prefix='classes-', dir=out))
base = root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture'
test = root / 'app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture'
names = ['CaptureResizeReadiness', 'CaptureSizeMailbox', 'OutputTransform', 'CaptureFreshnessDeadline', 'CaptureFrameGate', 'FramePacing', 'OutputFramePacing', 'OutputFrameClock', 'DirectSceneGeometry',
         'ThermalWorkloadPolicy', 'PerOutputThermalPolicy', 'DestinationDeliveryIsolation', 'EncoderWorkloadAdmission', 'OutputFrameMailbox', 'EncoderConfig', 'EncoderGroupPlan', 'ActiveWorkloadSummary', 'WorkloadAggregate', 'DualOutputPlan', 'MediaExecutionConfig', 'EncoderInitResultLedger', 'DeviceCapabilityQualification', 'StreamingProfileSelector', 'BitratePolicy', 'DestinationRouting', 'PipelineLifecycle', 'OutputReconnectPolicy']
tests = ['CaptureResizeReadinessTest', 'CaptureResizeRegressionTest', 'CaptureFreshnessDeadlineTest', 'OutputClockIsolationTest', 'DirectSceneGeometryTest', 'ThermalWorkloadPolicyTest',
         'EncoderWorkloadAdmissionTest', 'PerOutputThermalPolicyTest', 'DestinationDeliveryIsolationTest', 'OutputFrameMailboxTest', 'EncoderGroupPlanTest', 'WorkloadAggregateTest', 'DualOutputPipelineTest', 'DestinationRoutingTest']
# Existing assertion bridge requires explicit imports, not wildcard. Bodies unchanged.
imports = '\n'.join('import org.junit.Assert.' + x for x in
    ['assertEquals', 'assertTrue', 'assertFalse', 'assertNull', 'assertNotNull', 'assertArrayEquals', 'fail'])
copies = []
for name in tests:
    path = classes.parent / (name + '.kt')
    path.write_text((test / (name + '.kt')).read_text().replace('import org.junit.Assert.*', imports))
    copies.append(path)
main = [base / (name + '.kt') for name in names] + [base / 'VideoBacklogPolicy.kt', base.parent / 'destinations/DestinationProfile.kt']
bridge = root / 'tools/jvm-harness'
command = [str(java), '-Xmx1g', '-cp', kernel[0], 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
    '-no-stdlib', '-no-reflect', '-cp', std[0], '-d', str(classes)]
subprocess.run(command + [str(p) for p in main + copies +
    [bridge / 'stubs/JunitStub.kt', bridge / 'Runner.kt']], check=True, cwd=root)
subprocess.run([str(java), '-cp', str(classes) + ':' + std[0], 'RunnerKt', str(classes)], check=True, cwd=root)
