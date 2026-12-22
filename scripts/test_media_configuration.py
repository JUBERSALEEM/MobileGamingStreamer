#!/usr/bin/env python3
"""Run real configuration/routing policies on JVM; does not run Android media."""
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
out = root / 'tools/jvm-harness/out/media-configuration'
out.mkdir(parents=True, exist_ok=True)
classes = Path(tempfile.mkdtemp(prefix='classes-', dir=out))
base = root / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer'
tests = root / 'app/src/test/java/com/jubersaleem/mobilegamingstreamer'
capture = ['BitratePolicy', 'StreamingProfileSelector', 'StartupNetworkEvidence', 'EncoderConfig', 'EncoderInitResultLedger', 'DeviceCapabilityQualification', 'EncoderGroupPlan', 'DualOutputPlan', 'DestinationRouting', 'MediaExecutionConfig', 'VisualQuality']
files = [base / 'capture' / (name + '.kt') for name in capture] + [
    base / 'destinations/DestinationProfile.kt',
    base / 'destinations/CustomDestinations.kt',
    base / 'destinations/DestinationPlanCodec.kt',
    base / 'StreamDestination.kt',
    root / 'rtmp-transport/src/main/java/com/pedro/rtmp/rtmp/RtmpEndpointPolicy.kt',
    base / 'StreamUrlValidator.kt',
    base / 'StartupGuide.kt',
    base / 'BroadcastMetadata.kt'
]
imports = '\n'.join('import org.junit.Assert.' + x for x in ['assertEquals','assertTrue','assertFalse','assertNull','assertNotNull','assertArrayEquals','fail'])
for name in ['destinations/DestinationPlanCodecTest.kt', 'capture/MediaConfigurationIntegrationTest.kt', 'capture/StreamingProfileSelectorTest.kt', 'capture/BitratePolicyTest.kt', 'StartupGuideTest.kt']:
    source = tests / name
    copied = classes.parent / source.name
    copied.write_text(source.read_text().replace('import org.junit.Assert.*', imports))
    files.append(copied)
bridge = root / 'tools/jvm-harness'
files += [bridge / 'stubs/JunitStub.kt', bridge / 'Runner.kt']
subprocess.run([str(java), '-Xmx1g', '-cp', kernel[0], 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
                '-no-stdlib', '-no-reflect', '-cp', stdlib[0], '-d', str(classes)] + list(map(str, files)), check=True, cwd=root)
subprocess.run([str(java), '-cp', str(classes) + ':' + stdlib[0], 'RunnerKt', str(classes)], check=True, cwd=root)
